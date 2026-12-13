package com.ct.report;

import com.ct.common.Dates;
import com.ct.config.ConfigService;
import com.ct.dailylog.DailyLogService;
import com.ct.order.Delivery;
import com.ct.order.OrderLine;
import com.ct.order.OrderService;
import com.ct.order.PurchaseOrder;
import com.ct.order.dto.StockResponse;
import com.ct.order.Buyer;
import com.ct.payment.MoneyAccess;
import com.ct.payment.Payment;
import com.ct.payment.PaymentAck;
import com.ct.payment.PaymentService;
import com.ct.payment.PaymentState;
import com.ct.payment.ReceiptStatus;
import com.ct.payment.dto.ReceiptResponse;
import com.ct.payment.PaymentRepository;
import com.ct.payment.dto.PaymentResponse;
import com.ct.report.dto.AlertResponse;
import com.ct.report.dto.SummaryResponse;
import com.ct.stage.ProjectStage;
import com.ct.stage.ProjectStageRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Owner-facing reports built from data already stored, so nothing new is saved: mismatch alerts (F23)
 * and the daily summary (F24). Both are worked out on each request; WhatsApp delivery comes later.
 *
 * <p>Alerts: an item used more than delivered (from stock), a disputed truck, a truck not checked by the
 * site within {@code alerts.unconfirmed-days}, and a bill asking for more than the delivered value
 * (delivered x rate, GST included in the rate). Rejected and cancelled orders don't count.
 */
@Service
public class ReportService {

    private final OrderService orderService;
    private final DailyLogService dailyLogService;
    private final ProjectStageRepository stages;
    private final PaymentRepository payments;
    private final ConfigService configService;
    private final MoneyAccess money;
    private final PaymentService paymentService;

    public ReportService(OrderService orderService, DailyLogService dailyLogService, ProjectStageRepository stages,
                         PaymentRepository payments, ConfigService configService, MoneyAccess money,
                         PaymentService paymentService) {
        this.paymentService = paymentService;
        this.orderService = orderService;
        this.dailyLogService = dailyLogService;
        this.stages = stages;
        this.payments = payments;
        this.configService = configService;
        this.money = money;
    }

    /**
     * Open mismatches: overused items first (by item), then truck alerts (oldest first), then bills above
     * the delivered value.
     */
    @Transactional(readOnly = true)
    public List<AlertResponse> alerts(Long projectId) {
        List<AlertResponse> alerts = new ArrayList<>();
        for (StockResponse s : orderService.stock(projectId)) {
            if (s.inStock().signum() < 0) {
                alerts.add(new AlertResponse(AlertType.OVERUSED, s.item(), s.unit(), s.inStock().negate(),
                        null, null, null, null, null, null));
            }
        }
        LocalDate overdue = Dates.today().minusDays(configService.alertsUnconfirmedDays());
        List<AlertResponse> deliveries = new ArrayList<>();
        List<AlertResponse> bills = new ArrayList<>();
        for (PurchaseOrder order : orderService.liveOrders(projectId)) {
            String supplier = order.getSupplier().getName();
            for (OrderLine line : order.getLines()) {
                for (Delivery truck : line.getDeliveries()) {
                    AlertType type = switch (truck.getStatus()) {
                        case DISPUTED -> AlertType.DELIVERY_DISPUTED;
                        case RECORDED -> truck.getDeliveredOn().isAfter(overdue) ? null : AlertType.DELIVERY_UNCONFIRMED;
                        default -> null;
                    };
                    if (type != null) {
                        deliveries.add(new AlertResponse(type, line.getItem(), line.getUnit(), truck.getQuantity(),
                                order.getId(), line.getId(), truck.getId(), supplier, truck.getDeliveredOn(), null));
                    }
                }
                if (line.isBillAboveDelivered() && money.seesRates(projectId, order)) {
                    bills.add(new AlertResponse(AlertType.BILL_ABOVE_DELIVERED, line.getItem(), line.getUnit(),
                            line.getDeliveredQty(), order.getId(), line.getId(), null, supplier, line.getBillDate(),
                            line.getBillAmount().subtract(line.deliveredAmount())));
                }
            }
        }
        deliveries.sort((a, b) -> a.since() == null ? 1 : b.since() == null ? -1 : a.since().compareTo(b.since()));
        alerts.addAll(deliveries);
        alerts.addAll(bills);
        alerts.addAll(moneyAlerts(projectId));
        return alerts;
    }

    /** Late orders, payments the supplier says they didn't get, and supplier entries to confirm. */
    private List<AlertResponse> moneyAlerts(Long projectId) {
        List<AlertResponse> out = new ArrayList<>();
        LocalDate today = Dates.today();
        for (PurchaseOrder order : orderService.liveOrders(projectId)) {
            if (order.isLate(today)) {
                out.add(new AlertResponse(AlertType.ORDER_LATE, null, null, null, order.getId(), null, null,
                        order.getSupplier().displayName(), order.getExpectedOn(), null));
            }
        }
        Buyer side = money.side(projectId);
        if (side == null) {
            return out;
        }
        List<Payment> all = payments.findByProjectIdOrderByPaidOnDescIdDesc(projectId).stream()
                .filter(p -> p.getOrder() != null && p.getOrder().getBoughtBy() == side).toList();
        Map<Long, PaymentAck> answers = paymentService.acksFor(all);
        for (Payment p : all) {
            if (PaymentResponse.state(p, answers.get(p.getId())) == PaymentState.NOT_RECEIVED) {
                out.add(new AlertResponse(AlertType.PAYMENT_NOT_RECEIVED, null, null, null, p.getOrder().getId(),
                        null, null, p.getOrder().getSupplier().displayName(), p.getPaidOn(), p.getAmount()));
            }
        }
        for (ReceiptResponse r : paymentService.receipts(projectId, ReceiptStatus.PENDING, null)) {
            out.add(new AlertResponse(AlertType.RECEIPT_WAITING, null, null, null, r.orderId(), null, null,
                    r.supplierName(), r.receivedOn(), r.amount()));
        }
        return out;
    }

    /**
     * The day's log, deliveries, stage changes, payments (only the caller's own money side, see
     * {@link MoneyAccess}) and the open alerts.
     * A day with nothing on it returns empty lists, not an error.
     */
    @Transactional(readOnly = true)
    public SummaryResponse summary(Long projectId, LocalDate date) {
        List<SummaryResponse.Delivery> deliveries = new ArrayList<>();
        for (PurchaseOrder order : orderService.liveOrders(projectId)) {
            for (OrderLine line : order.getLines()) {
                for (Delivery truck : line.getDeliveries()) {
                    if (date.equals(truck.getDeliveredOn())) {
                        deliveries.add(new SummaryResponse.Delivery(order.getId(), line.getId(), truck.getId(),
                                order.getSupplier().getName(), line.getItem(), line.getUnit(), truck.getQuantity(),
                                truck.getStatus()));
                    }
                }
            }
        }
        List<SummaryResponse.StageChange> changed = new ArrayList<>();
        for (ProjectStage s : stages.findByProjectIdOrderBySeqAsc(projectId)) {
            boolean started = date.equals(s.getStartedOn());
            boolean finished = date.equals(s.getCompletedOn());
            if (started || finished) {
                changed.add(new SummaryResponse.StageChange(s.getId(), s.getStageCode(), s.getName(), s.getFloor(),
                        s.getStatus(), started, finished));
            }
        }
        List<PaymentResponse> paid = null;
        BigDecimal paidTotal = null;
        if (money.side(projectId) != null) {
            List<Payment> day = payments.findByProjectIdAndPaidOnOrderByIdAsc(projectId, date).stream()
                    .filter(p -> money.sees(projectId, p)).toList();
            Map<Long, PaymentAck> answers = paymentService.acksFor(day);
            paid = day.stream().map(p -> PaymentResponse.from(p, answers.get(p.getId()))).toList();
            paidTotal = paid.stream().map(PaymentResponse::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        }
        return new SummaryResponse(date, dailyLogService.find(projectId, date).orElse(null), deliveries, changed,
                paid, paidTotal, alerts(projectId));
    }
}
