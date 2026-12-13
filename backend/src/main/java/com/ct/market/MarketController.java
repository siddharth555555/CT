package com.ct.market;

import com.ct.market.dto.MarketCard;
import com.ct.market.dto.MarketSupplierResponse;
import com.ct.market.dto.ReportRequest;
import com.ct.security.CurrentUser;
import com.ct.supplier.dto.ProjectSupplierResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Find suppliers: search, a supplier's page, add to a site, report a page. */
@RestController
public class MarketController {

    private final MarketService market;

    public MarketController(MarketService market) {
        this.market = market;
    }

    @GetMapping("/market/suppliers")
    public List<MarketCard> search(@RequestParam(required = false) @Size(max = 40) String category,
                                   @RequestParam(required = false) @Size(max = 100) String q,
                                   @RequestParam(required = false) @Positive Long projectId,
                                   @RequestParam(required = false) @Pattern(regexp = "[1-9]\\d{5}") String pincode,
                                   @RequestParam(required = false) @Pattern(regexp = "rating|rate|fresh") String sort) {
        return market.search(CurrentUser.id(), category, q, projectId, pincode, sort);
    }

    @GetMapping("/market/suppliers/{supplierId}")
    public MarketSupplierResponse supplier(@PathVariable @Positive Long supplierId) {
        return market.supplier(CurrentUser.id(), supplierId);
    }

    @PostMapping("/projects/{projectId}/market/suppliers/{supplierId}/add")
    @PreAuthorize("@access.can(#projectId, 'MANAGE_SUPPLIERS')")
    public ProjectSupplierResponse add(@PathVariable @Positive Long projectId,
                                       @PathVariable @Positive Long supplierId) {
        return market.addToSite(projectId, supplierId);
    }

    @PostMapping("/market/suppliers/{supplierId}/report")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void report(@PathVariable @Positive Long supplierId, @Valid @RequestBody ReportRequest request) {
        market.report(CurrentUser.id(), supplierId, request.reason());
    }
}
