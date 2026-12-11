package com.ct.report;

import com.ct.common.Dates;
import com.ct.config.ConfigService;
import com.ct.dailylog.DailyLogService;
import com.ct.order.DeliveryStatus;
import com.ct.order.OrderLine;
import com.ct.order.OrderService;
import com.ct.order.PurchaseOrder;
import com.ct.order.dto.StockResponse;
import com.ct.payment.PaymentRepository;
import com.ct.payment.dto.PaymentResponse;
import com.ct.rbac.Permission;
import com.ct.rbac.ProjectAccess;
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

/**
 * Owner-facing reports built from data already stored, so nothing new is saved: mismatch alerts (F23)
 * and the daily summary (F24). Both are worked out on each request; WhatsApp delivery comes later.
 *
 * <p>Alerts: an item used more than delivered (from stock), a disputed delivery, and a delivery not
 * checked by the site within {@code alerts.unconfirmed-days}. Rejected and cancelled orders don't count.
 */
@Service
public class ReportService {

    private final OrderService orderService;
    private final DailyLogService dailyLogService;
    private final ProjectStageRepository stages;
    private final PaymentRepository payments;
    private final ConfigService configService;
    private final ProjectAccess access;

    public ReportService(OrderService orderService, DailyLogService dailyLogService, ProjectStageRepository stages,
                         PaymentRepository payments, ConfigService configService, ProjectAccess access) {
        this.orderService = orderService;
        this.dailyLogService = dailyLogService;
        this.stages = stages;
        this.payments = payments;
        this.configService = configService;
        this.access = access;
    }

    /** Open mismatches: overused items first (by item), then delivery alerts (oldest delivery first). */
    @Transactional(readOnly = true)
    public List<AlertResponse> alerts(Long projectId) {
        List<AlertResponse> alerts = new ArrayList<>();
        for (StockResponse s : orderService.stock(projectId)) {
            if (s.inStock().signum() < 0) {
                alerts.add(new AlertResponse(AlertType.OVERUSED, s.item(), s.unit(), s.inStock().negate(),
                        null, null, null, null));
            }
        }
        LocalDate overdue = Dates.today().minusDays(configService.alertsUnconfirmedDays());
        List<AlertResponse> deliveries = new ArrayList<>();
        for (PurchaseOrder order : orderService.liveOrders(projectId)) {
            for (OrderLine line : order.getLines()) {
                AlertType type = switch (line.getDeliveryStatus()) {
                    case DISPUTED -> AlertType.DELIVERY_DISPUTED;
                    case RECORDED -> line.getDeliveredOn() != null && !line.getDeliveredOn().isAfter(overdue)
                            ? AlertType.DELIVERY_UNCONFIRMED : null;
                    default -> null;
                };
                if (type != null) {
                    deliveries.add(new AlertResponse(type, line.getItem(), line.getUnit(), line.getDeliveredQty(),
                            order.getId(), line.getId(), order.getSupplier().getName(), line.getDeliveredOn()));
                }
            }
        }
        deliveries.sort((a, b) -> a.since() == null ? 1 : b.since() == null ? -1 : a.since().compareTo(b.since()));
        alerts.addAll(deliveries);
        return alerts;
    }

    /**
     * The day's log, deliveries, stage changes, payments (only with VIEW_PAYMENTS) and the open alerts.
     * A day with nothing on it returns empty lists, not an error.
     */
    @Transactional(readOnly = true)
    public SummaryResponse summary(Long projectId, LocalDate date) {
        List<SummaryResponse.Delivery> deliveries = new ArrayList<>();
        for (PurchaseOrder order : orderService.liveOrders(projectId)) {
            for (OrderLine line : order.getLines()) {
                if (date.equals(line.getDeliveredOn()) && line.getDeliveryStatus() != DeliveryStatus.PENDING) {
                    deliveries.add(new SummaryResponse.Delivery(order.getId(), line.getId(),
                            order.getSupplier().getName(), line.getItem(), line.getUnit(), line.getDeliveredQty(),
                            line.getDeliveryStatus()));
                }
            }
        }
        List<SummaryResponse.StageChange> changed = new ArrayList<>();
        for (ProjectStage s : stages.findByProjectIdOrderBySeqAsc(projectId)) {
            boolean started = date.equals(s.getStartedOn());
            boolean finished = date.equals(s.getCompletedOn());
            if (started || finished) {
                changed.add(new SummaryResponse.StageChange(s.getId(), s.getStageCode(), s.getFloor(), s.getStatus(),
                        started, finished));
            }
        }
        List<PaymentResponse> paid = null;
        BigDecimal paidTotal = null;
        if (access.has(projectId, Permission.VIEW_PAYMENTS)) {
            paid = payments.findByProjectIdAndPaidOnOrderByIdAsc(projectId, date).stream()
                    .map(PaymentResponse::from).toList();
            paidTotal = paid.stream().map(PaymentResponse::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        }
        return new SummaryResponse(date, dailyLogService.find(projectId, date).orElse(null), deliveries, changed,
                paid, paidTotal, alerts(projectId));
    }
}
