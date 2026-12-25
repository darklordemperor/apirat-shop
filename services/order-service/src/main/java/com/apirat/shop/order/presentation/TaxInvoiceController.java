package com.apirat.shop.order.presentation;

import com.apirat.shop.order.application.usecase.IssueTaxInvoiceUseCase;
import com.apirat.shop.order.domain.model.TaxInvoice;
import com.apirat.shop.order.domain.model.TaxInvoice.Buyer;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/orders/{id}/tax-invoice")
@PreAuthorize("hasRole('CUSTOMER')")
public class TaxInvoiceController {

    private final IssueTaxInvoiceUseCase invoices;

    public TaxInvoiceController(IssueTaxInvoiceUseCase invoices) {
        this.invoices = invoices;
    }

    /** 204 when the customer has not asked for one. */
    @GetMapping
    public ResponseEntity<TaxInvoiceResponse> find(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return invoices.find(jwt.getSubject(), id)
                .map(TaxInvoiceResponse::from)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping
    public TaxInvoiceResponse issue(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody TaxInvoiceRequest request) {
        return TaxInvoiceResponse.from(invoices.issue(
                jwt.getSubject(),
                id,
                new Buyer(
                        request.name().strip(),
                        request.taxId(),
                        request.address().strip())));
    }

    public record TaxInvoiceRequest(
            @NotBlank @Size(max = 200) String name,
            String taxId,
            @NotBlank @Size(max = 500) String address) {

        @AssertTrue(message = "must be a Thai tax ID")
        boolean isTaxIdValid() {
            return TaxInvoice.isTaxId(taxId);
        }
    }

    public record TaxInvoiceResponse(
            String number,
            String name,
            String taxId,
            String address,
            BigDecimal net,
            BigDecimal vat,
            BigDecimal total,
            Instant issuedAt) {
        static TaxInvoiceResponse from(TaxInvoice invoice) {
            return new TaxInvoiceResponse(
                    invoice.number(),
                    invoice.buyer().name(),
                    invoice.buyer().taxId(),
                    invoice.buyer().address(),
                    invoice.net(),
                    invoice.vat(),
                    invoice.total(),
                    invoice.issuedAt());
        }
    }
}
