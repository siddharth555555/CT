package com.ct.admin;

import com.ct.admin.dto.AdminSupplierResponse;
import com.ct.admin.dto.CategoryRequest;
import com.ct.admin.dto.CategoryResponse;
import com.ct.admin.dto.HideRequest;
import com.ct.audit.AuditAction;
import com.ct.audit.AuditLog;
import com.ct.audit.AuditTarget;
import com.ct.audit.dto.AuditEventResponse;
import com.ct.common.ListParams;
import com.ct.common.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Categories for everyone ({@code GET /categories}) and CT admin's screens ({@code /admin/**}, only for
 * phones in config platform.admins).
 */
@RestController
public class AdminController {

    private final AdminService adminService;
    private final AuditLog audit;

    public AdminController(AdminService adminService, AuditLog audit) {
        this.adminService = adminService;
        this.audit = audit;
    }

    /** Category codes and names, for every logged-in user. */
    @GetMapping("/categories")
    public List<CategoryResponse> categories() {
        return adminService.categories();
    }

    @PostMapping("/admin/categories")
    @PreAuthorize("@admin.isAdmin()")
    public List<CategoryResponse> saveCategory(@Valid @RequestBody CategoryRequest request) {
        return adminService.saveCategory(request);
    }

    @GetMapping("/admin/suppliers")
    @PreAuthorize("@admin.isAdmin()")
    public List<AdminSupplierResponse> suppliers() {
        return adminService.suppliers();
    }

    @PostMapping("/admin/suppliers/{supplierId}/hide")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("@admin.isAdmin()")
    public void hide(@PathVariable @Positive Long supplierId, @Valid @RequestBody HideRequest request) {
        adminService.hide(supplierId, request.reason());
    }

    @PostMapping("/admin/suppliers/{supplierId}/unhide")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("@admin.isAdmin()")
    public void unhide(@PathVariable @Positive Long supplierId) {
        adminService.unhide(supplierId);
    }

    /** "Report this page" taps, newest first. */
    @GetMapping("/admin/reports")
    @PreAuthorize("@admin.isAdmin()")
    public PageResponse<AuditEventResponse> reports(@Valid @ModelAttribute ListParams params) {
        return audit.list(null, params, List.of(AuditTarget.SUPPLIER_PAGE), null, List.of(AuditAction.REPORTED));
    }

    /** Platform history: supplier pages, catalog items, categories, reports and hides. */
    @GetMapping("/admin/audit")
    @PreAuthorize("@admin.isAdmin()")
    public PageResponse<AuditEventResponse> audit(@Valid @ModelAttribute ListParams params,
                                                  @RequestParam(required = false) List<AuditTarget> target) {
        return audit.list(null, params, target, null);
    }
}
