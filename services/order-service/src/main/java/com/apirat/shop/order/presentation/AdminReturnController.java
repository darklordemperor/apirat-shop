package com.apirat.shop.order.presentation;

import static com.apirat.shop.support.web.AdminActionController.adminOf;

import com.apirat.shop.order.application.usecase.ReturnOrderUseCase;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Returns that the customer and the seller do not agree about. */
@RestController
@RequestMapping("/api/v1/admin/returns")
@PreAuthorize("hasRole('ADMIN')")
public class AdminReturnController {

    private final ReturnOrderUseCase returns;

    public AdminReturnController(ReturnOrderUseCase returns) {
        this.returns = returns;
    }

    @GetMapping
    public OrderPageResponse<OrderResponse> listDisputed(
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return OrderPageResponse.from(returns.listDisputed(page, size), OrderResponse::from);
    }

    @PostMapping("/{orderId}/decision")
    public OrderResponse decide(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID orderId, @Valid @RequestBody DecisionRequest request) {
        return OrderResponse.from(returns.decide(
                orderId, request.refund(), adminOf(jwt), request.reason().strip()));
    }

    /** {@code refund}: true for the customer, false for the seller. Both of them can read the reason. */
    public record DecisionRequest(
            @NotNull Boolean refund,
            @NotBlank @Size(max = 500) String reason) {}
}
