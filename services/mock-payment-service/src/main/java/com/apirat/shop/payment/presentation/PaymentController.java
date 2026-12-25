package com.apirat.shop.payment.presentation;

import com.apirat.shop.contracts.http.HttpHeaderNames;
import com.apirat.shop.payment.application.usecase.ProcessPaymentUseCase;
import com.apirat.shop.payment.application.usecase.RefundOrderUseCase;
import com.apirat.shop.payment.domain.model.Payment;
import com.apirat.shop.payment.domain.model.PaymentStatus;
import com.apirat.shop.payment.domain.model.Refund;
import com.apirat.shop.payment.domain.model.RefundStatus;
import com.apirat.shop.payment.domain.model.SimulatedOutcome;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Simulated payments: no real money, card or bank data is involved.
 */
@RestController
@RequestMapping("/api/v1/payments")
@PreAuthorize("hasRole('CUSTOMER')")
public class PaymentController {

    private final ProcessPaymentUseCase processPayment;
    private final RefundOrderUseCase refundOrder;

    public PaymentController(ProcessPaymentUseCase processPayment, RefundOrderUseCase refundOrder) {
        this.processPayment = processPayment;
        this.refundOrder = refundOrder;
    }

    @GetMapping("/modes")
    public Map<String, Object> listSimulationModes() {
        return Map.of("supportedOutcomes", SimulatedOutcome.values());
    }

    @GetMapping("/{checkoutId}")
    public PaymentResponse getPayment(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID checkoutId) {
        return PaymentResponse.from(processPayment.getPayment(jwt.getSubject(), checkoutId));
    }

    @PostMapping("/{checkoutId}/charge")
    public PaymentResponse charge(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID checkoutId,
            @RequestHeader(HttpHeaderNames.IDEMPOTENCY_KEY) @Size(min = 8, max = 128) String idempotencyKey,
            @Valid @RequestBody ChargeRequest request) {
        return PaymentResponse.from(
                processPayment.charge(jwt.getSubject(), checkoutId, idempotencyKey, request.outcome()));
    }

    /** 409 with code wallet-insufficient leaves the payment open. */
    @PostMapping("/{checkoutId}/charge-wallet")
    public PaymentResponse chargeFromWallet(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID checkoutId,
            @RequestHeader(HttpHeaderNames.IDEMPOTENCY_KEY) @Size(min = 8, max = 128) String idempotencyKey) {
        return PaymentResponse.from(processPayment.chargeFromWallet(jwt.getSubject(), checkoutId, idempotencyKey));
    }

    /** For a refund that failed or timed out; the first attempt runs by itself when the order is cancelled. */
    @PostMapping("/refunds/{orderId}/retry")
    public RefundResponse retryRefund(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID orderId,
            @RequestHeader(HttpHeaderNames.IDEMPOTENCY_KEY) @Size(min = 8, max = 128) String idempotencyKey,
            @Valid @RequestBody ChargeRequest request) {
        return RefundResponse.from(refundOrder.retry(jwt.getSubject(), orderId, idempotencyKey, request.outcome()));
    }

    public record ChargeRequest(@NotNull SimulatedOutcome outcome) {}

    public record PaymentResponse(
            UUID id,
            UUID checkoutId,
            BigDecimal amount,
            BigDecimal refundedAmount,
            PaymentStatus status,
            Instant expiresAt,
            boolean fromWallet) {
        static PaymentResponse from(Payment payment) {
            return new PaymentResponse(
                    payment.id(),
                    payment.checkoutId(),
                    payment.amount(),
                    payment.refundedAmount(),
                    payment.status(),
                    payment.expiresAt(),
                    payment.fromWallet());
        }
    }

    public record RefundResponse(UUID id, UUID orderId, BigDecimal amount, RefundStatus status) {
        static RefundResponse from(Refund refund) {
            return new RefundResponse(refund.id(), refund.orderId(), refund.amount(), refund.status());
        }
    }
}
