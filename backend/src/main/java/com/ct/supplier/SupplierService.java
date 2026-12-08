package com.ct.supplier;

import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import com.ct.common.PhoneNumbers;
import com.ct.config.ConfigService;
import com.ct.project.Project;
import com.ct.project.ProjectRepository;
import com.ct.supplier.dto.AddSupplierRequest;
import com.ct.supplier.dto.MySupplierResponse;
import com.ct.supplier.dto.ProjectSupplierResponse;
import com.ct.user.AppUser;
import com.ct.user.AppUserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * Suppliers and their link to projects. Permission checks happen in the controller.
 */
@Service
public class SupplierService {

    private final SupplierRepository suppliers;
    private final ProjectSupplierRepository links;
    private final ProjectRepository projects;
    private final AppUserRepository users;
    private final ConfigService configService;

    public SupplierService(SupplierRepository suppliers, ProjectSupplierRepository links,
                           ProjectRepository projects, AppUserRepository users, ConfigService configService) {
        this.suppliers = suppliers;
        this.links = links;
        this.projects = projects;
        this.users = users;
        this.configService = configService;
    }

    /**
     * Adds a supplier to a project, or updates them if already there.
     * <ul>
     *   <li>Phone already known: the same supplier is reused (they're shared across projects).</li>
     *   <li>Already on this project: the new items are merged into this project's list.</li>
     *   <li>Removed earlier: brought back, items merged.</li>
     * </ul>
     */
    @Transactional
    public ProjectSupplierResponse addToProject(Long projectId, AddSupplierRequest request) {
        String phone = PhoneNumbers.normalize(request.phone());
        Set<String> items = validItems(request.items());
        Project project = projects.findById(projectId)
                .orElseThrow(() -> new ApiException(ErrorCode.PROJECT_NOT_FOUND));

        Supplier supplier = suppliers.findByPhone(phone)
                .orElseGet(() -> suppliers.save(new Supplier(phone, null)));
        supplier.nameIfMissing(trimToNull(request.name()));
        // If this phone already has an account, link it now rather than waiting for their next login.
        if (!supplier.isRegistered()) {
            users.findByPhone(phone).ifPresent(supplier::linkUser);
        }

        ProjectSupplier link = links.findByProjectIdAndSupplierId(projectId, supplier.getId())
                .orElseGet(() -> links.save(new ProjectSupplier(project, supplier)));
        link.reactivate();
        link.mergeItems(items);

        // Write now so createdAt is filled in the response.
        links.flush();
        return ProjectSupplierResponse.from(link);
    }

    /** Active suppliers of a project, oldest first, with this project's items. */
    @Transactional(readOnly = true)
    public List<ProjectSupplierResponse> listForProject(Long projectId) {
        return links.findByProjectIdAndRemovedAtIsNullOrderByIdAsc(projectId).stream()
                .map(ProjectSupplierResponse::from)
                .toList();
    }

    /** Unlinks a supplier from a project. The supplier and their history stay. */
    @Transactional
    public void removeFromProject(Long projectId, Long supplierId) {
        ProjectSupplier link = links.findByProjectIdAndSupplierId(projectId, supplierId)
                .filter(ProjectSupplier::isActive)
                .orElseThrow(() -> new ApiException(ErrorCode.SUPPLIER_NOT_FOUND));
        link.remove();
    }

    /** The logged-in user's supplier profile: their projects and all items merged. 404 if not a supplier. */
    @Transactional(readOnly = true)
    public MySupplierResponse mySupplierProfile(Long userId) {
        Supplier supplier = suppliers.findByUserId(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.SUPPLIER_NOT_FOUND));
        List<ProjectSupplier> active = links.findBySupplierIdAndRemovedAtIsNullOrderByIdAsc(supplier.getId());

        Set<String> allItems = new TreeSet<>();
        active.forEach(link -> allItems.addAll(link.getItems()));
        List<MySupplierResponse.SuppliedProject> projectList = active.stream()
                .map(link -> new MySupplierResponse.SuppliedProject(
                        link.getProject().getId(), link.getProject().getName()))
                .toList();

        return new MySupplierResponse(supplier.getId(), supplier.getPhone(), supplier.getName(),
                List.copyOf(allItems), projectList);
    }

    /** Called on login: links a supplier contact with this phone to the user, if not linked yet. */
    @Transactional
    public void linkOnLogin(AppUser user) {
        suppliers.findByPhone(user.getPhone())
                .filter(supplier -> !supplier.isRegistered())
                .ifPresent(supplier -> supplier.linkUser(user));
    }

    /** Upper-cases and de-duplicates items; every one must be in config key supply.items. */
    private Set<String> validItems(List<String> requested) {
        Set<String> allowed = configService.supplyItems();
        Set<String> items = new TreeSet<>();
        for (String item : requested) {
            String code = item.trim().toUpperCase(Locale.ROOT);
            if (!allowed.contains(code)) {
                throw new ApiException(ErrorCode.INVALID_SUPPLY_ITEM);
            }
            items.add(code);
        }
        return items;
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
