package com.ct.account;

import com.ct.account.dto.DealerAccountResponse;
import com.ct.account.dto.DealerOrderRow;
import com.ct.account.dto.DealerSummary;
import com.ct.account.dto.LumpSumRequest;
import com.ct.account.dto.LumpSumResponse;
import com.ct.account.dto.SalesResponse;
import com.ct.account.dto.StatementLinkResponse;
import com.ct.account.dto.StatementResponse;
import com.ct.account.dto.SupplierTally;
import com.ct.payment.PaymentState;
import com.ct.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * Dealer accounts across sites for owners and contractors ({@code /me/dealers}), the supplier's own tally,
 * payments and sales ({@code /me/supplier/...}), and the public statement link ({@code /statements/...}).
 */
@RestController
public class DealerAccountController {

    private final DealerAccountService accounts;

    public DealerAccountController(DealerAccountService accounts) {
        this.accounts = accounts;
    }

    @GetMapping("/me/dealers")
    public List<DealerSummary> dealers() {
        return accounts.dealers(CurrentUser.id());
    }

    @GetMapping("/me/dealers/{supplierId}")
    public DealerAccountResponse dealer(@PathVariable @Positive Long supplierId) {
        return accounts.dealer(CurrentUser.id(), supplierId);
    }

    @PostMapping("/me/dealers/{supplierId}/lump-sum")
    @ResponseStatus(HttpStatus.CREATED)
    public LumpSumResponse lumpSum(@PathVariable @Positive Long supplierId,
                                   @Valid @RequestBody LumpSumRequest request) {
        return accounts.lumpSum(CurrentUser.id(), supplierId, request);
    }

    @PostMapping("/me/dealers/{supplierId}/statement")
    @ResponseStatus(HttpStatus.CREATED)
    public StatementLinkResponse share(@PathVariable @Positive Long supplierId) {
        return accounts.shareStatement(CurrentUser.id(), supplierId);
    }

    /** Public: anyone with the link may read it until it expires. */
    @GetMapping("/statements/{token}")
    public StatementResponse statement(@PathVariable @Pattern(regexp = "[A-Za-z0-9_-]{20,64}") String token) {
        return accounts.statement(token);
    }

    @GetMapping("/me/supplier/tally")
    public SupplierTally tally() {
        return accounts.tally(CurrentUser.id());
    }

    @GetMapping("/me/supplier/payments")
    public List<DealerOrderRow> supplierPayments(@RequestParam(required = false) PaymentState state) {
        return accounts.supplierPayments(CurrentUser.id(), state);
    }

    @GetMapping("/me/supplier/sales")
    public SalesResponse sales(@RequestParam(defaultValue = "category") @Pattern(regexp = "category|item|site|month")
                               String groupBy,
                               @RequestParam(required = false) LocalDate from,
                               @RequestParam(required = false) LocalDate to) {
        return accounts.sales(CurrentUser.id(), groupBy, from, to);
    }
}
