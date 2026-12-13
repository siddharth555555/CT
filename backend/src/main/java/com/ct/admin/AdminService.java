package com.ct.admin;

import com.ct.admin.dto.AdminSupplierResponse;
import com.ct.admin.dto.CategoryRequest;
import com.ct.admin.dto.CategoryResponse;
import com.ct.audit.AuditAction;
import com.ct.audit.AuditLog;
import com.ct.audit.AuditTarget;
import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import com.ct.config.ConfigService;
import com.ct.notify.NotificationService;
import com.ct.notify.NotificationType;
import com.ct.review.Ratings;
import com.ct.review.SupplierReviewRepository;
import com.ct.supplier.CatalogItemRepository;
import com.ct.supplier.Supplier;
import com.ct.supplier.SupplierRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * CT admin's few jobs: the category list, hiding fake supplier pages, and reading reports. Admin never
 * creates or edits a supplier's page; suppliers make their own.
 */
@Service
public class AdminService {

    private final ConfigService configService;
    private final SupplierRepository suppliers;
    private final CatalogItemRepository catalog;
    private final SupplierReviewRepository reviews;
    private final AuditLog audit;
    private final NotificationService notifications;

    public AdminService(ConfigService configService, SupplierRepository suppliers, CatalogItemRepository catalog,
                        SupplierReviewRepository reviews, AuditLog audit, NotificationService notifications) {
        this.configService = configService;
        this.suppliers = suppliers;
        this.catalog = catalog;
        this.reviews = reviews;
        this.audit = audit;
        this.notifications = notifications;
    }

    public List<CategoryResponse> categories() {
        return configService.supplyItemLabels().entrySet().stream()
                .map(e -> new CategoryResponse(e.getKey(), e.getValue()))
                .toList();
    }

    /** Adds a category, or renames one (the code stays, so old orders and items keep working). */
    @Transactional
    public List<CategoryResponse> saveCategory(CategoryRequest request) {
        boolean exists = configService.supplyItems().contains(request.code());
        try {
            configService.saveCategory(request.code(), request.label().trim());
        } catch (IllegalArgumentException e) {
            throw new ApiException(ErrorCode.INVALID_CATEGORY);
        }
        audit.record(null, AuditTarget.CATEGORY, 0L, exists ? AuditAction.UPDATED : AuditAction.ADDED,
                request.code() + " = " + request.label().trim());
        return categories();
    }

    /** Every supplier page that has a name, most reported first. */
    @Transactional(readOnly = true)
    public List<AdminSupplierResponse> suppliers() {
        List<Supplier> list = suppliers.findByBusinessNameIsNotNullOrderByIdDesc();
        List<Long> ids = list.stream().map(Supplier::getId).toList();
        Map<Long, Long> itemCounts = catalog.findBySupplierIdInAndActiveTrue(ids).stream()
                .collect(Collectors.groupingBy(i -> i.getSupplier().getId(), Collectors.counting()));
        Map<Long, Ratings> ratings = Ratings.bySupplier(reviews.findBySupplierIdIn(ids));
        Map<Long, Long> reports = audit.platformCounts(AuditTarget.SUPPLIER_PAGE, AuditAction.REPORTED);
        return list.stream()
                .map(s -> {
                    Ratings r = ratings.getOrDefault(s.getId(), Ratings.NONE);
                    return new AdminSupplierResponse(s.getId(), s.getBusinessName(), s.getPhone(), s.getCity(),
                            s.getListedAt() != null, s.getHiddenAt() != null, s.getHiddenReason(),
                            itemCounts.getOrDefault(s.getId(), 0L).intValue(), r.average(), r.count(),
                            reports.getOrDefault(s.getId(), 0L), s.getListedAt());
                })
                .sorted(Comparator.comparingLong(AdminSupplierResponse::reports).reversed())
                .toList();
    }

    /** Takes a page out of search; the supplier is told why and keeps their orders. */
    @Transactional
    public void hide(Long supplierId, String reason) {
        Supplier supplier = suppliers.findById(supplierId)
                .orElseThrow(() -> new ApiException(ErrorCode.SUPPLIER_NOT_FOUND));
        supplier.hide(reason.trim());
        audit.record(null, AuditTarget.SUPPLIER_PAGE, supplierId, AuditAction.HIDDEN,
                supplier.displayName() + ": " + reason.trim());
        notifications.notify(supplier.getUser() == null ? null : supplier.getUser().getId(),
                NotificationType.PAGE_HIDDEN, "CT hid your page from search: " + reason.trim(), "#/supplier/page");
    }

    @Transactional
    public void unhide(Long supplierId) {
        Supplier supplier = suppliers.findById(supplierId)
                .orElseThrow(() -> new ApiException(ErrorCode.SUPPLIER_NOT_FOUND));
        supplier.unhide();
        audit.record(null, AuditTarget.SUPPLIER_PAGE, supplierId, AuditAction.UNHIDDEN, supplier.displayName());
    }

}
