package com.ct.supplier;

import com.ct.security.CurrentUser;
import com.ct.supplier.dto.AddSupplierRequest;
import com.ct.supplier.dto.MySupplierResponse;
import com.ct.supplier.dto.ProjectSupplierResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Suppliers on a project (for members) and the supplier's own view ({@code /me/supplier}).
 */
@RestController
public class SupplierController {

    private final SupplierService supplierService;

    public SupplierController(SupplierService supplierService) {
        this.supplierService = supplierService;
    }

    /** Adds a supplier, or merges new items if they're already on the project. */
    @PostMapping("/projects/{projectId}/suppliers")
    @PreAuthorize("@access.can(#projectId, 'MANAGE_SUPPLIERS')")
    public ProjectSupplierResponse add(@PathVariable @Positive Long projectId,
                                       @Valid @RequestBody AddSupplierRequest request) {
        return supplierService.addToProject(projectId, request);
    }

    @GetMapping("/projects/{projectId}/suppliers")
    @PreAuthorize("@access.can(#projectId, 'VIEW_PROJECT')")
    public List<ProjectSupplierResponse> list(@PathVariable @Positive Long projectId) {
        return supplierService.listForProject(projectId);
    }

    @DeleteMapping("/projects/{projectId}/suppliers/{supplierId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("@access.can(#projectId, 'MANAGE_SUPPLIERS')")
    public void remove(@PathVariable @Positive Long projectId, @PathVariable @Positive Long supplierId) {
        supplierService.removeFromProject(projectId, supplierId);
    }

    /** For a logged-in supplier: their projects (name only) and all items merged. */
    @GetMapping("/me/supplier")
    public MySupplierResponse me() {
        return supplierService.mySupplierProfile(CurrentUser.id());
    }
}
