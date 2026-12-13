package com.ct.supplier;

import com.ct.security.CurrentUser;
import com.ct.supplier.dto.CatalogItemRequest;
import com.ct.supplier.dto.CatalogItemResponse;
import com.ct.supplier.dto.SupplierProfileRequest;
import com.ct.supplier.dto.SupplierProfileResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** The supplier's own page, catalog and publishing. Any logged-in user may sign up as a supplier. */
@RestController
public class SupplierPageController {

    private final SupplierPageService pages;

    public SupplierPageController(SupplierPageService pages) {
        this.pages = pages;
    }

    /** Signs the caller up as a supplier (or returns their page if already one). */
    @PostMapping("/me/supplier")
    public SupplierProfileResponse signUp() {
        return pages.signUp(CurrentUser.id());
    }

    @GetMapping("/me/supplier/profile")
    public SupplierProfileResponse profile() {
        return pages.profile(CurrentUser.id());
    }

    @PutMapping("/me/supplier/profile")
    public SupplierProfileResponse update(@Valid @RequestBody SupplierProfileRequest request) {
        return pages.updateProfile(CurrentUser.id(), request);
    }

    @GetMapping("/me/supplier/listings")
    public List<CatalogItemResponse> listings() {
        return pages.profile(CurrentUser.id()).items();
    }

    @PostMapping("/me/supplier/listings")
    @ResponseStatus(HttpStatus.CREATED)
    public CatalogItemResponse addListing(@Valid @RequestBody CatalogItemRequest request) {
        return pages.addItem(CurrentUser.id(), request);
    }

    @PutMapping("/me/supplier/listings/{itemId}")
    public CatalogItemResponse updateListing(@PathVariable @Positive Long itemId,
                                             @Valid @RequestBody CatalogItemRequest request) {
        return pages.updateItem(CurrentUser.id(), itemId, request);
    }

    @DeleteMapping("/me/supplier/listings/{itemId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeListing(@PathVariable @Positive Long itemId) {
        pages.removeItem(CurrentUser.id(), itemId);
    }

    @PostMapping("/me/supplier/publish")
    public SupplierProfileResponse publish() {
        return pages.publish(CurrentUser.id());
    }

    @PostMapping("/me/supplier/unpublish")
    public SupplierProfileResponse unpublish() {
        return pages.unpublish(CurrentUser.id());
    }
}
