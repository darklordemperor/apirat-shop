package com.apirat.shop.order.presentation;

import com.apirat.shop.order.application.usecase.IssueTaxInvoiceUseCase;
import com.apirat.shop.order.domain.model.TaxInvoice;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Only for the owner of the shop, because it names customers with their tax IDs. */
@RestController
@PreAuthorize("hasRole('SELLER')")
public class SellerTaxInvoiceController {

    private final IssueTaxInvoiceUseCase invoices;

    public SellerTaxInvoiceController(IssueTaxInvoiceUseCase invoices) {
        this.invoices = invoices;
    }

    @GetMapping("/api/v1/seller/orders/tax-invoices")
    public List<IssuedInvoice> list(
            @AuthenticationPrincipal Jwt jwt, @RequestParam LocalDate from, @RequestParam LocalDate to) {
        return invoices.listForSeller(jwt.getSubject(), from, to).stream()
                .map(IssuedInvoice::from)
                .toList();
    }

    /** Without the address, which a list of sales does not need. The name is empty when the account was deleted. */
    public record IssuedInvoice(
            UUID orderId,
            String number,
            String name,
            String taxId,
            BigDecimal net,
            BigDecimal vat,
            BigDecimal total,
            Instant issuedAt) {

        static IssuedInvoice from(TaxInvoice invoice) {
            return new IssuedInvoice(
                    invoice.orderId(),
                    invoice.number(),
                    invoice.buyer().name(),
                    invoice.buyer().taxId(),
                    invoice.net(),
                    invoice.vat(),
                    invoice.total(),
                    invoice.issuedAt());
        }
    }
}
