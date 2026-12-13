package com.ct.supplier;

import com.ct.audit.AuditAction;
import com.ct.audit.AuditLog;
import com.ct.audit.AuditTarget;
import com.ct.common.ApiException;
import com.ct.common.Codes;
import com.ct.common.ErrorCode;
import com.ct.common.Text;
import com.ct.config.ConfigService;
import com.ct.review.Ratings;
import com.ct.review.SupplierReviewRepository;
import com.ct.supplier.dto.CatalogItemRequest;
import com.ct.supplier.dto.CatalogItemResponse;
import com.ct.supplier.dto.SupplierProfileRequest;
import com.ct.supplier.dto.SupplierProfileResponse;
import com.ct.user.AppUser;
import com.ct.user.AppUserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * A supplier's own page: they sign up themselves, fill in their details, catalog and delivery area, and
 * publish. CT admin never sets suppliers up; it can only hide a fake page. Page changes are audited with
 * no project (they belong to no site).
 */
@Service
public class SupplierPageService {

    private final SupplierRepository suppliers;
    private final CatalogItemRepository catalog;
    private final SupplierReviewRepository reviews;
    private final AppUserRepository users;
    private final ConfigService configService;
    private final AuditLog audit;

    public SupplierPageService(SupplierRepository suppliers, CatalogItemRepository catalog,
                               SupplierReviewRepository reviews, AppUserRepository users,
                               ConfigService configService, AuditLog audit) {
        this.suppliers = suppliers;
        this.catalog = catalog;
        this.reviews = reviews;
        this.users = users;
        this.configService = configService;
        this.audit = audit;
    }

    /**
     * Makes the caller a supplier: reuses the supplier row a site already made for their phone, else
     * creates one. Calling it again is harmless.
     */
    @Transactional
    public SupplierProfileResponse signUp(Long userId) {
        AppUser user = users.findById(userId).orElseThrow(() -> new ApiException(ErrorCode.UNAUTHENTICATED));
        Supplier supplier = suppliers.findByUserId(userId)
                .or(() -> suppliers.findByPhone(user.getPhone()))
                .orElseGet(() -> suppliers.save(new Supplier(user.getPhone(), user.getName())));
        if (!supplier.isRegistered()) {
            supplier.linkUser(user);
        }
        return view(supplier);
    }

    @Transactional(readOnly = true)
    public SupplierProfileResponse profile(Long userId) {
        return view(mine(userId));
    }

    @Transactional
    public SupplierProfileResponse updateProfile(Long userId, SupplierProfileRequest request) {
        Supplier supplier = mine(userId);
        supplier.updateProfile(request.businessName().trim(), Text.trimToNull(request.city()),
                Text.trimToNull(request.about()), Text.trimToNull(request.gstNo()), request.leadTimeDays(),
                Text.trimToNull(request.minOrderText()), Text.trimToNull(request.deliveryChargeText()),
                request.citywide(), request.pincodes() == null ? List.of() : new TreeSet<>(request.pincodes()));
        audit.record(null, AuditTarget.SUPPLIER_PAGE, supplier.getId(), AuditAction.UPDATED,
                supplier.getBusinessName());
        if (supplier.getListedAt() != null && !missing(supplier).isEmpty()) {
            supplier.unpublish();
            audit.record(null, AuditTarget.SUPPLIER_PAGE, supplier.getId(), AuditAction.UNPUBLISHED,
                    "No longer complete");
        }
        return view(supplier);
    }

    @Transactional
    public CatalogItemResponse addItem(Long userId, CatalogItemRequest request) {
        Supplier supplier = mine(userId);
        CatalogItem item = new CatalogItem(supplier);
        apply(item, request);
        catalog.saveAndFlush(item);
        audit.record(null, AuditTarget.CATALOG_ITEM, item.getId(), AuditAction.ADDED, describe(item));
        return CatalogItemResponse.from(item, configService.supplyItemLabels());
    }

    @Transactional
    public CatalogItemResponse updateItem(Long userId, Long itemId, CatalogItemRequest request) {
        Supplier supplier = mine(userId);
        CatalogItem item = catalog.findByIdAndSupplierIdAndActiveTrue(itemId, supplier.getId())
                .orElseThrow(() -> new ApiException(ErrorCode.CATALOG_ITEM_NOT_FOUND));
        apply(item, request);
        catalog.flush();
        audit.record(null, AuditTarget.CATALOG_ITEM, item.getId(), AuditAction.UPDATED, describe(item));
        return CatalogItemResponse.from(item, configService.supplyItemLabels());
    }

    /** Takes an item off the page; past orders keep their lines. Unpublishes if it was the last item. */
    @Transactional
    public void removeItem(Long userId, Long itemId) {
        Supplier supplier = mine(userId);
        CatalogItem item = catalog.findByIdAndSupplierIdAndActiveTrue(itemId, supplier.getId())
                .orElseThrow(() -> new ApiException(ErrorCode.CATALOG_ITEM_NOT_FOUND));
        item.remove();
        catalog.flush();
        audit.record(null, AuditTarget.CATALOG_ITEM, item.getId(), AuditAction.REMOVED, describe(item));
        if (supplier.getListedAt() != null && !missing(supplier).isEmpty()) {
            supplier.unpublish();
            audit.record(null, AuditTarget.SUPPLIER_PAGE, supplier.getId(), AuditAction.UNPUBLISHED,
                    "Last item removed");
        }
    }

    /** Puts the page live at once (no approval). Needs a name, an item and a delivery area. */
    @Transactional
    public SupplierProfileResponse publish(Long userId) {
        Supplier supplier = mine(userId);
        if (!missing(supplier).isEmpty()) {
            throw new ApiException(ErrorCode.PROFILE_INCOMPLETE);
        }
        supplier.publish();
        audit.record(null, AuditTarget.SUPPLIER_PAGE, supplier.getId(), AuditAction.PUBLISHED,
                supplier.getBusinessName());
        return view(supplier);
    }

    @Transactional
    public SupplierProfileResponse unpublish(Long userId) {
        Supplier supplier = mine(userId);
        supplier.unpublish();
        audit.record(null, AuditTarget.SUPPLIER_PAGE, supplier.getId(), AuditAction.UNPUBLISHED,
                supplier.getBusinessName());
        return view(supplier);
    }

    /** The caller's supplier row; 404 if they never signed up as a supplier and no site added them. */
    public Supplier mine(Long userId) {
        return suppliers.findByUserId(userId).orElseThrow(() -> new ApiException(ErrorCode.SUPPLIER_NOT_FOUND));
    }

    private SupplierProfileResponse view(Supplier supplier) {
        Map<String, String> labels = configService.supplyItemLabels();
        List<CatalogItemResponse> items = catalog.findBySupplierIdAndActiveTrueOrderByCategoryAscNameAsc(
                supplier.getId()).stream().map(i -> CatalogItemResponse.from(i, labels)).toList();
        return SupplierProfileResponse.from(supplier, items,
                Ratings.of(reviews.findBySupplierIdOrderByIdDesc(supplier.getId())), missing(supplier));
    }

    /** What the page still needs before it can be published, in plain words. */
    private List<String> missing(Supplier supplier) {
        List<String> missing = new ArrayList<>();
        if (supplier.getBusinessName() == null) {
            missing.add("Business name");
        }
        if (catalog.countBySupplierIdAndActiveTrue(supplier.getId()) == 0) {
            missing.add("At least one item");
        }
        if (supplier.getPincodes().isEmpty() && !(supplier.isCitywide() && supplier.getCity() != null)) {
            missing.add("Where you deliver (pincodes, or your whole city)");
        }
        return missing;
    }

    private void apply(CatalogItem item, CatalogItemRequest request) {
        String category = Codes.require(request.category(), configService.supplyItems(),
                ErrorCode.INVALID_SUPPLY_ITEM);
        String unit = Codes.require(request.unit(), configService.supplyUnits(), ErrorCode.INVALID_UNIT);
        item.update(category, request.name().trim(), unit, request.rate(), request.minQty(),
                Text.trimToNull(request.deliveryNote()), request.leadTimeDays());
    }

    private static String describe(CatalogItem item) {
        return item.getCategory() + " " + item.getName() + " " + item.getUnit()
                + (item.getRate() != null ? " @ " + item.getRate().stripTrailingZeros().toPlainString() : "");
    }
}
