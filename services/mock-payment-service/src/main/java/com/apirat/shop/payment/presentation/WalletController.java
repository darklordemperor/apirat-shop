package com.apirat.shop.payment.presentation;

import com.apirat.shop.contracts.http.HttpHeaderNames;
import com.apirat.shop.payment.application.port.WalletRepository.EntryPage;
import com.apirat.shop.payment.application.usecase.ManageWalletUseCase;
import com.apirat.shop.payment.domain.model.SimulatedOutcome;
import com.apirat.shop.payment.domain.model.WalletEntry;
import com.apirat.shop.payment.domain.model.WalletKind;
import com.apirat.shop.payment.domain.model.WalletTransfer;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The wallet that a customer shops with, and the earnings of a seller. Only ever those of the caller. */
@RestController
public class WalletController {

    private final ManageWalletUseCase wallets;

    public WalletController(ManageWalletUseCase wallets) {
        this.wallets = wallets;
    }

    @GetMapping("/api/v1/wallet")
    @PreAuthorize("hasRole('CUSTOMER')")
    public BalanceResponse getWallet(@AuthenticationPrincipal Jwt jwt) {
        return new BalanceResponse(wallets.getBalance(jwt.getSubject(), WalletKind.CUSTOMER));
    }

    @GetMapping("/api/v1/wallet/entries")
    @PreAuthorize("hasRole('CUSTOMER')")
    public EntryPageResponse listEntries(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return EntryPageResponse.from(wallets.listEntries(jwt.getSubject(), WalletKind.CUSTOMER, page, size));
    }

    @PostMapping("/api/v1/wallet/top-ups")
    @PreAuthorize("hasRole('CUSTOMER')")
    public TransferResponse topUp(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(HttpHeaderNames.IDEMPOTENCY_KEY) @Size(min = 8, max = 128) String idempotencyKey,
            @Valid @RequestBody TopUpRequest request
    ) {
        return TransferResponse.from(
                wallets.topUp(jwt.getSubject(), idempotencyKey, request.amount(), request.outcome()));
    }

    @GetMapping("/api/v1/seller/wallet")
    @PreAuthorize("hasRole('SELLER')")
    public BalanceResponse getEarnings(@AuthenticationPrincipal Jwt jwt) {
        return new BalanceResponse(wallets.getBalance(jwt.getSubject(), WalletKind.SELLER));
    }

    @GetMapping("/api/v1/seller/wallet/entries")
    @PreAuthorize("hasRole('SELLER')")
    public EntryPageResponse listEarnings(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return EntryPageResponse.from(wallets.listEntries(jwt.getSubject(), WalletKind.SELLER, page, size));
    }

    @GetMapping("/api/v1/seller/wallet/report")
    @PreAuthorize("hasRole('SELLER')")
    public List<WalletEntry> getEarningsReport(
            @AuthenticationPrincipal Jwt jwt, @RequestParam LocalDate from, @RequestParam LocalDate to) {
        return wallets.listEntries(jwt.getSubject(), WalletKind.SELLER, from, to);
    }

    @PostMapping("/api/v1/seller/wallet/withdrawals")
    @PreAuthorize("hasRole('SELLER')")
    public TransferResponse withdraw(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(HttpHeaderNames.IDEMPOTENCY_KEY) @Size(min = 8, max = 128) String idempotencyKey,
            @Valid @RequestBody WithdrawalRequest request
    ) {
        return TransferResponse.from(
                wallets.withdraw(jwt.getSubject(), idempotencyKey, request.amount(), request.outcome()));
    }

    /** {@code outcome} is what the simulated bank should answer. */
    public record TopUpRequest(
            @NotNull @DecimalMin("1") @DecimalMax("50000") @Digits(integer = 5, fraction = 2) BigDecimal amount,
            @NotNull SimulatedOutcome outcome
    ) {
    }

    public record WithdrawalRequest(
            @NotNull @DecimalMin("1") @Digits(integer = 12, fraction = 2) BigDecimal amount,
            @NotNull SimulatedOutcome outcome
    ) {
    }

    public record TransferResponse(UUID id, BigDecimal amount, SimulatedOutcome outcome) {
        static TransferResponse from(WalletTransfer transfer) {
            return new TransferResponse(transfer.id(), transfer.amount(), transfer.outcome());
        }
    }

    public record BalanceResponse(BigDecimal balance) {
    }

    public record EntryPageResponse(List<WalletEntry> items, int page, int size, long totalItems, int totalPages) {
        static EntryPageResponse from(EntryPage page) {
            return new EntryPageResponse(page.items(), page.page(), page.size(), page.totalItems(),
                    (int) Math.ceilDiv(page.totalItems(), page.size()));
        }
    }
}
