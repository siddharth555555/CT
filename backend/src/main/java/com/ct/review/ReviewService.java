package com.ct.review;

import com.ct.audit.AuditAction;
import com.ct.audit.AuditLog;
import com.ct.audit.AuditTarget;
import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import com.ct.common.Text;
import com.ct.notify.NotificationService;
import com.ct.notify.NotificationType;
import com.ct.order.Buyer;
import com.ct.order.OrderService;
import com.ct.order.PurchaseOrder;
import com.ct.order.PurchaseOrderRepository;
import com.ct.payment.MoneyAccess;
import com.ct.review.dto.ReviewRequest;
import com.ct.review.dto.ReviewResponse;
import com.ct.supplier.Supplier;
import com.ct.supplier.SupplierPageService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Star ratings. Only the owner or contractor who handles an order's money may rate its supplier, once
 * something on it was delivered; one rating per order and person, which they may change. The supplier
 * may reply once.
 */
@Service
public class ReviewService {

    private final SupplierReviewRepository reviews;
    private final PurchaseOrderRepository orders;
    private final SupplierPageService supplierPages;
    private final MoneyAccess money;
    private final NotificationService notifications;
    private final AuditLog audit;

    public ReviewService(SupplierReviewRepository reviews, PurchaseOrderRepository orders,
                         SupplierPageService supplierPages, MoneyAccess money, NotificationService notifications,
                         AuditLog audit) {
        this.reviews = reviews;
        this.orders = orders;
        this.supplierPages = supplierPages;
        this.money = money;
        this.notifications = notifications;
        this.audit = audit;
    }

    /** The caller's rating on this order, or null. */
    @Transactional(readOnly = true)
    public ReviewResponse mine(Long userId, Long projectId, Long orderId) {
        orders.getOrThrow(orderId, projectId);
        return reviews.findByOrderIdAndCreatedBy(orderId, userId).map(ReviewResponse::from).orElse(null);
    }

    @Transactional
    public ReviewResponse rate(Long userId, Long projectId, Long orderId, ReviewRequest request) {
        PurchaseOrder order = orders.getOrThrow(orderId, projectId);
        Buyer side = money.side(projectId);
        if (side == null || order.isOpeningBalance() || !order.hasDeliveries()) {
            throw new ApiException(ErrorCode.REVIEW_NOT_ALLOWED);
        }
        String comment = Text.trimToNull(request.comment());
        SupplierReview review = reviews.findByOrderIdAndCreatedBy(orderId, userId).orElse(null);
        boolean isNew = review == null;
        if (isNew) {
            review = reviews.save(new SupplierReview(order, request.rating(), comment));
        } else {
            review.change(request.rating(), comment);
        }
        reviews.flush();
        audit.record(projectId, AuditTarget.REVIEW, review.getId(), isNew ? AuditAction.ADDED : AuditAction.UPDATED,
                order.getSupplier().displayName() + ": " + request.rating() + " stars"
                        + (comment != null ? ", " + comment : ""));
        Supplier s = order.getSupplier();
        if (isNew && s.getUser() != null) {
            notifications.notify(s.getUser().getId(), NotificationType.REVIEW_ADDED,
                    order.getProject().getName() + " rated you " + request.rating() + " stars", "#/supplier/reviews");
        }
        return ReviewResponse.from(review);
    }

    /** For the logged-in supplier: their reviews, newest first. */
    @Transactional(readOnly = true)
    public List<ReviewResponse> forSupplier(Long userId) {
        Supplier me = supplierPages.mine(userId);
        return reviews.findBySupplierIdOrderByIdDesc(me.getId()).stream().map(ReviewResponse::from).toList();
    }

    @Transactional
    public ReviewResponse reply(Long userId, Long reviewId, String text) {
        Supplier me = supplierPages.mine(userId);
        SupplierReview review = reviews.findByIdAndSupplierId(reviewId, me.getId())
                .orElseThrow(() -> new ApiException(ErrorCode.REVIEW_NOT_FOUND));
        if (review.getReply() != null) {
            throw new ApiException(ErrorCode.REVIEW_ALREADY_REPLIED);
        }
        review.reply(text.trim());
        reviews.flush();
        audit.record(review.getOrder().getProject().getId(), AuditTarget.REVIEW, reviewId, AuditAction.REPLIED,
                text.trim());
        notifications.notify(review.getCreatedBy(), NotificationType.REVIEW_ADDED,
                me.displayName() + " replied to your rating", OrderService.link(review.getOrder()));
        return ReviewResponse.from(review);
    }
}
