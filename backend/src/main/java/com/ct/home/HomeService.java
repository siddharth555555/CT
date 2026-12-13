package com.ct.home;

import com.ct.account.DealerAccountService;
import com.ct.account.dto.SupplierTally;
import com.ct.admin.AdminAccess;
import com.ct.market.MarketService;
import com.ct.notify.NotificationService;
import com.ct.order.Buyer;
import com.ct.order.OrderService;
import com.ct.order.OrderStatus;
import com.ct.order.PurchaseOrder;
import com.ct.order.PurchaseOrderRepository;
import com.ct.payment.MoneyAccess;
import com.ct.payment.Payment;
import com.ct.payment.PaymentAck;
import com.ct.payment.PaymentRepository;
import com.ct.payment.PaymentService;
import com.ct.payment.PaymentState;
import com.ct.payment.ReceiptStatus;
import com.ct.payment.dto.PaymentResponse;
import com.ct.project.Project;
import com.ct.project.ProjectMember;
import com.ct.project.ProjectMemberRepository;
import com.ct.common.Dates;
import com.ct.supplier.Supplier;
import com.ct.supplier.SupplierRepository;
import com.ct.user.AppUserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Builds the per-role home screen in one call. */
@Service
public class HomeService {

    private final ProjectMemberRepository members;
    private final PurchaseOrderRepository orders;
    private final PaymentRepository payments;
    private final PaymentService paymentService;
    private final OrderService orderService;
    private final MoneyAccess money;
    private final SupplierRepository suppliers;
    private final DealerAccountService accounts;
    private final MarketService market;
    private final AdminAccess adminAccess;
    private final NotificationService notifications;
    private final AppUserRepository users;

    public HomeService(ProjectMemberRepository members, PurchaseOrderRepository orders, PaymentRepository payments,
                       PaymentService paymentService, OrderService orderService, MoneyAccess money,
                       SupplierRepository suppliers, DealerAccountService accounts, MarketService market,
                       AdminAccess adminAccess, NotificationService notifications, AppUserRepository users) {
        this.members = members;
        this.orders = orders;
        this.payments = payments;
        this.paymentService = paymentService;
        this.orderService = orderService;
        this.money = money;
        this.suppliers = suppliers;
        this.accounts = accounts;
        this.market = market;
        this.adminAccess = adminAccess;
        this.notifications = notifications;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public HomeResponse home(Long userId) {
        LocalDate today = Dates.today();
        List<HomeResponse.SiteCard> sites = new ArrayList<>();
        for (ProjectMember m : members.findByUserIdAndRemovedAtIsNullOrderByIdAsc(userId)) {
            Project p = m.getProject();
            Buyer side = money.side(p.getId());
            List<PurchaseOrder> live = orderService.liveOrders(p.getId());
            int open = (int) live.stream().filter(o -> EnumSet.of(OrderStatus.PLACED, OrderStatus.ACCEPTED,
                    OrderStatus.PARTLY_DELIVERED).contains(o.getStatus())).count();
            int late = (int) live.stream().filter(o -> o.isLate(today)).count();
            BigDecimal paid = null;
            BigDecimal pending = null;
            BigDecimal due = null;
            int receipts = 0;
            int notReceived = 0;
            if (side != null) {
                paid = BigDecimal.ZERO;
                pending = BigDecimal.ZERO;
                List<Payment> list = payments.findByProjectIdOrderByPaidOnDescIdDesc(p.getId()).stream()
                        .filter(pay -> money.sees(p.getId(), pay)).toList();
                Map<Long, PaymentAck> acks = paymentService.acksFor(list);
                BigDecimal paidOnOrders = BigDecimal.ZERO;
                for (Payment pay : list) {
                    PaymentState state = PaymentResponse.state(pay, acks.get(pay.getId()));
                    if (state == PaymentState.CONFIRMED) {
                        paid = paid.add(pay.getAmount());
                        if (pay.getOrder() != null) {
                            paidOnOrders = paidOnOrders.add(pay.getAmount());
                        }
                    } else {
                        pending = pending.add(pay.getAmount());
                        if (state == PaymentState.NOT_RECEIVED) {
                            notReceived++;
                        }
                    }
                }
                BigDecimal delivered = orders.findByProjectIdAndStatusNotIn(p.getId(),
                                EnumSet.of(OrderStatus.REJECTED, OrderStatus.CANCELLED)).stream()
                        .filter(o -> o.getBoughtBy() == side)
                        .map(PurchaseOrder::deliveredValue).reduce(BigDecimal.ZERO, BigDecimal::add);
                due = delivered.subtract(paidOnOrders);
                receipts = paymentService.receipts(p.getId(), ReceiptStatus.PENDING, null).size();
            }
            sites.add(new HomeResponse.SiteCard(p.getId(), p.getName(), m.getRole(), side, p.getStatus().name(),
                    open, late, paid, pending, due, receipts, notReceived));
        }

        HomeResponse.SupplierPart supplierPart = null;
        Optional<Supplier> mine = suppliers.findByUserId(userId);
        if (mine.isPresent()) {
            Supplier s = mine.get();
            List<PurchaseOrder> list = orders.findBySupplierIdAndStatusNotInOrderByIdAsc(s.getId(),
                    EnumSet.of(OrderStatus.REJECTED, OrderStatus.CANCELLED));
            SupplierTally tally = accounts.tally(userId);
            supplierPart = new HomeResponse.SupplierPart(s.getId(), s.getBusinessName(), s.isLive(),
                    s.getHiddenReason(),
                    (int) list.stream().filter(o -> o.getStatus() == OrderStatus.PLACED).count(),
                    (int) list.stream().filter(o -> o.getStatus() == OrderStatus.ACCEPTED
                            || o.getStatus() == OrderStatus.PARTLY_DELIVERED).count(),
                    tally.waiting(), tally.totals().due());
        }
        String name = users.findById(userId).map(u -> u.getName()).orElse(null);
        return new HomeResponse(name, adminAccess.isAdmin(), market.canBrowse(userId), notifications.unread(userId),
                sites, supplierPart);
    }
}
