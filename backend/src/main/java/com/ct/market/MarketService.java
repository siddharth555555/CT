package com.ct.market;

import com.ct.audit.AuditAction;
import com.ct.audit.AuditLog;
import com.ct.audit.AuditTarget;
import com.ct.common.ApiException;
import com.ct.common.Codes;
import com.ct.common.ErrorCode;
import com.ct.config.ConfigService;
import com.ct.market.dto.MarketCard;
import com.ct.market.dto.MarketSupplierResponse;
import com.ct.project.Project;
import com.ct.project.ProjectMember;
import com.ct.project.ProjectMemberRepository;
import com.ct.rbac.Permission;
import com.ct.rbac.ProjectAccess;
import com.ct.rbac.Role;
import com.ct.review.Ratings;
import com.ct.review.SupplierReview;
import com.ct.review.SupplierReviewRepository;
import com.ct.supplier.CatalogItem;
import com.ct.supplier.CatalogItemRepository;
import com.ct.supplier.ProjectSupplier;
import com.ct.supplier.ProjectSupplierRepository;
import com.ct.supplier.Supplier;
import com.ct.supplier.SupplierRepository;
import com.ct.supplier.SupplierService;
import com.ct.supplier.dto.AddSupplierRequest;
import com.ct.supplier.dto.CatalogItemResponse;
import com.ct.supplier.dto.ProjectSupplierResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Finding suppliers. Only logged-in owners and contractors use it (an owner with no site yet too);
 * a supplier never sees other suppliers, unless they are also a contractor on some site. Search runs in
 * memory over published pages, which is fine for a few thousand suppliers.
 */
@Service
public class MarketService {

    /** Site detail keys (config project.attributes) used to match delivery areas. */
    public static final String PINCODE = "PINCODE";
    public static final String CITY = "CITY";

    private final SupplierRepository suppliers;
    private final CatalogItemRepository catalog;
    private final SupplierReviewRepository reviews;
    private final ProjectMemberRepository members;
    private final ProjectSupplierRepository links;
    private final SupplierService supplierService;
    private final ProjectAccess access;
    private final ConfigService configService;
    private final AuditLog audit;

    public MarketService(SupplierRepository suppliers, CatalogItemRepository catalog, SupplierReviewRepository reviews,
                         ProjectMemberRepository members, ProjectSupplierRepository links,
                         SupplierService supplierService, ProjectAccess access, ConfigService configService,
                         AuditLog audit) {
        this.suppliers = suppliers;
        this.catalog = catalog;
        this.reviews = reviews;
        this.members = members;
        this.links = links;
        this.supplierService = supplierService;
        this.access = access;
        this.configService = configService;
        this.audit = audit;
    }

    /**
     * Whether the user may browse: an OWNER or CONTRACTOR on some site, or someone with no site and no
     * supplier page (a new owner). Site team members and pure suppliers may not.
     */
    @Transactional(readOnly = true)
    public boolean canBrowse(Long userId) {
        List<ProjectMember> mine = members.findByUserIdAndRemovedAtIsNullOrderByIdAsc(userId);
        if (mine.isEmpty()) {
            return suppliers.findByUserId(userId).isEmpty();
        }
        return mine.stream().anyMatch(m -> m.getRole() == Role.OWNER || m.getRole() == Role.CONTRACTOR);
    }

    /**
     * Published suppliers, those who deliver to the chosen site first.
     *
     * @param projectId optional site; its pincode and city (site details) decide "delivers here"
     * @param pincode   optional pincode when no site is chosen
     * @param sort      rating (default), rate (cheapest first) or fresh (newest rates first)
     */
    @Transactional(readOnly = true)
    public List<MarketCard> search(Long userId, String category, String text, Long projectId, String pincode,
                                   String sort) {
        requireBrowse(userId);
        String cat = category == null || category.isBlank() ? null
                : Codes.require(category, configService.supplyItems(), ErrorCode.INVALID_SUPPLY_ITEM);
        String q = text == null || text.isBlank() ? null : text.trim().toLowerCase(Locale.ROOT);
        String sitePin = pincode;
        String siteCity = null;
        if (projectId != null) {
            access.roleOf(projectId);
            Project project = members.findByProjectIdAndUserIdAndRemovedAtIsNull(projectId, userId)
                    .map(ProjectMember::getProject)
                    .orElseThrow(() -> new ApiException(ErrorCode.PROJECT_NOT_FOUND));
            sitePin = project.getAttributes().get(PINCODE);
            siteCity = project.getAttributes().get(CITY);
        }
        boolean placeChosen = sitePin != null || siteCity != null;

        List<Supplier> live = suppliers.findByListedAtIsNotNullAndHiddenAtIsNull();
        List<Long> ids = live.stream().map(Supplier::getId).toList();
        Map<Long, List<CatalogItem>> items = catalog.findBySupplierIdInAndActiveTrue(ids).stream()
                .collect(Collectors.groupingBy(i -> i.getSupplier().getId()));
        Map<Long, Ratings> ratings = Ratings.bySupplier(reviews.findBySupplierIdIn(ids));
        Set<Long> onMine = mySupplierIds(userId);
        Map<String, String> labels = configService.supplyItemLabels();

        List<MarketCard> cards = new ArrayList<>();
        for (Supplier s : live) {
            List<CatalogItem> own = items.getOrDefault(s.getId(), List.of());
            List<CatalogItem> matching = own.stream()
                    .filter(i -> cat == null || i.getCategory().equals(cat))
                    .filter(i -> q == null || matches(s, i, q, labels))
                    .toList();
            if (matching.isEmpty()) {
                continue;
            }
            CatalogItem cheapest = matching.stream().filter(i -> i.getRate() != null)
                    .min(Comparator.comparing(CatalogItem::getRate)).orElse(null);
            Instant fresh = matching.stream().map(CatalogItem::getUpdatedAt).filter(Objects::nonNull)
                    .max(Comparator.naturalOrder()).orElse(null);
            Ratings r = ratings.getOrDefault(s.getId(), Ratings.NONE);
            cards.add(new MarketCard(s.getId(), s.getBusinessName(), s.getCity(),
                    own.stream().map(CatalogItem::getCategory).distinct().sorted()
                            .map(c -> labels.getOrDefault(c, c)).toList(),
                    cheapest == null ? null : cheapest.getRate(), cheapest == null ? null : cheapest.getUnit(),
                    cheapest == null ? null : cheapest.getName(), r.average(), r.count(), s.getLeadTimeDays(),
                    placeChosen ? s.deliversTo(sitePin, siteCity) : null, fresh, onMine.contains(s.getId())));
        }
        Comparator<MarketCard> order = switch (sort == null ? "rating" : sort) {
            case "rate" -> Comparator.comparing(MarketCard::priceFrom, Comparator.nullsLast(Comparator.naturalOrder()));
            case "fresh" -> Comparator.comparing(MarketCard::rateUpdatedAt,
                    Comparator.nullsLast(Comparator.reverseOrder()));
            default -> Comparator.comparing(MarketCard::rating, Comparator.nullsLast(Comparator.reverseOrder()))
                    .thenComparing(MarketCard::reviewCount, Comparator.reverseOrder());
        };
        Comparator<MarketCard> deliversFirst = Comparator.comparing(c -> !Boolean.TRUE.equals(c.deliversHere()));
        cards.sort(deliversFirst.thenComparing(order).thenComparing(MarketCard::businessName));
        return cards;
    }

    /** A published page. The phone shows only once the supplier is on one of the caller's sites. */
    @Transactional(readOnly = true)
    public MarketSupplierResponse supplier(Long userId, Long supplierId) {
        requireBrowse(userId);
        Supplier s = suppliers.findById(supplierId).filter(Supplier::isLive)
                .orElseThrow(() -> new ApiException(ErrorCode.SUPPLIER_NOT_FOUND));
        Map<String, String> labels = configService.supplyItemLabels();
        List<CatalogItemResponse> items = catalog.findBySupplierIdAndActiveTrueOrderByCategoryAscNameAsc(s.getId())
                .stream().map(i -> CatalogItemResponse.from(i, labels)).toList();
        List<SupplierReview> list = reviews.findBySupplierIdOrderByIdDesc(s.getId());
        Ratings r = Ratings.of(list);
        Set<Long> onMine = mySupplierIds(userId);
        Set<Long> addedOn = links.findBySupplierIdAndRemovedAtIsNullOrderByIdAsc(s.getId()).stream()
                .map(link -> link.getProject().getId()).collect(Collectors.toSet());
        List<MarketSupplierResponse.Site> sites = members.findByUserIdAndRemovedAtIsNullOrderByIdAsc(userId).stream()
                .filter(m -> access.has(m.getProject().getId(), Permission.MANAGE_SUPPLIERS))
                .map(m -> {
                    Map<String, String> attrs = m.getProject().getAttributes();
                    String pin = attrs.get(PINCODE);
                    String city = attrs.get(CITY);
                    return new MarketSupplierResponse.Site(m.getProject().getId(), m.getProject().getName(),
                            addedOn.contains(m.getProject().getId()),
                            pin == null && city == null ? null : s.deliversTo(pin, city));
                })
                .toList();
        return new MarketSupplierResponse(s.getId(), s.getBusinessName(), s.getCity(), s.getAbout(), s.getGstNo(),
                s.getLeadTimeDays(), s.getMinOrderText(), s.getDeliveryChargeText(), s.isCitywide(),
                List.copyOf(s.getPincodes()), onMine.contains(s.getId()) ? s.getPhone() : null, items, r.average(),
                r.count(), list.stream().limit(20)
                        .map(v -> new MarketSupplierResponse.Review(v.getRating(), v.getComment(), v.getReply(),
                                v.getCreatedAt())).toList(), sites);
    }

    /** Adds a published supplier to a site with the categories they list. */
    @Transactional
    public ProjectSupplierResponse addToSite(Long projectId, Long supplierId) {
        Supplier s = suppliers.findById(supplierId).filter(Supplier::isLive)
                .orElseThrow(() -> new ApiException(ErrorCode.SUPPLIER_NOT_FOUND));
        Set<String> categories = new TreeSet<>();
        catalog.findBySupplierIdAndActiveTrueOrderByCategoryAscNameAsc(s.getId())
                .forEach(i -> categories.add(i.getCategory()));
        return supplierService.addToProject(projectId,
                new AddSupplierRequest(s.getPhone(), s.displayName(), List.copyOf(categories)));
    }

    /** "Report this page": goes to CT admin's list. */
    @Transactional
    public void report(Long userId, Long supplierId, String reason) {
        requireBrowse(userId);
        Supplier s = suppliers.findById(supplierId).filter(Supplier::isLive)
                .orElseThrow(() -> new ApiException(ErrorCode.SUPPLIER_NOT_FOUND));
        audit.record(null, AuditTarget.SUPPLIER_PAGE, s.getId(), AuditAction.REPORTED,
                s.displayName() + ": " + reason.trim());
    }

    private void requireBrowse(Long userId) {
        if (!canBrowse(userId)) {
            throw new ApiException(ErrorCode.MARKET_NOT_AVAILABLE);
        }
    }

    /** Suppliers on any site the user is a member of. */
    private Set<Long> mySupplierIds(Long userId) {
        Set<Long> out = new java.util.HashSet<>();
        for (ProjectMember m : members.findByUserIdAndRemovedAtIsNullOrderByIdAsc(userId)) {
            links.findByProjectIdAndRemovedAtIsNullOrderByIdAsc(m.getProject().getId())
                    .forEach((ProjectSupplier link) -> out.add(link.getSupplier().getId()));
        }
        return out;
    }

    private static boolean matches(Supplier s, CatalogItem i, String q, Map<String, String> labels) {
        return contains(s.getBusinessName(), q) || contains(s.getCity(), q) || contains(i.getName(), q)
                || contains(labels.get(i.getCategory()), q);
    }

    private static boolean contains(String value, String q) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(q);
    }

}
