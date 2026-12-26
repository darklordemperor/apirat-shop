package com.apirat.shop.order.presentation;

import com.apirat.shop.order.application.port.BundleRepository.BundleUse;
import com.apirat.shop.order.application.usecase.ManageBundlesUseCase;
import com.apirat.shop.order.application.usecase.ManageBundlesUseCase.Terms;
import com.apirat.shop.order.domain.model.Bundle;
import com.apirat.shop.order.domain.model.BundleKind;
import com.apirat.shop.order.presentation.CouponController.ActiveRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class BundleController {

    private static final String OF_SHOP = "/api/v1/seller/bundles";

    private final ManageBundlesUseCase bundles;

    public BundleController(ManageBundlesUseCase bundles) {
        this.bundles = bundles;
    }

    /** Public, for the product pages. */
    @GetMapping("/api/v1/bundles")
    public List<BundleResponse> listRunning(@RequestParam UUID shopId, @RequestParam(required = false) UUID productId) {
        return bundles.listRunning(shopId, productId).stream()
                .map(BundleResponse::from)
                .toList();
    }

    @GetMapping(OF_SHOP)
    @PreAuthorize("hasAuthority('SHOP_COUPONS')")
    public List<ManagedBundleResponse> listOwn(@AuthenticationPrincipal Jwt jwt) {
        return bundles.listForSeller(jwt.getSubject()).stream()
                .map(ManagedBundleResponse::from)
                .toList();
    }

    @PostMapping(OF_SHOP)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SHOP_COUPONS')")
    public BundleResponse create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody BundleRequest request) {
        return BundleResponse.from(bundles.create(jwt.getSubject(), request.toTerms()));
    }

    @PutMapping(OF_SHOP + "/{id}/active")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('SHOP_COUPONS')")
    public void setActive(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody ActiveRequest request) {
        bundles.setActive(jwt.getSubject(), id, request.active());
    }

    /** No products means all of the shop. */
    public record BundleRequest(
            @NotBlank @Size(max = 60) String name,
            @NotNull BundleKind kind,
            @NotNull @Size(max = 50) Set<@NotNull UUID> productIds,
            @Min(2) @Max(99) Integer minQuantity,
            @NotNull @Min(1) @Max(90) Integer percent,
            Instant startsAt,
            @NotNull @Future Instant expiresAt) {
        @AssertTrue(message = "a set needs 2 to 5 products and no quantity, the other kind needs a quantity")
        boolean isKindComplete() {
            if (kind == null || productIds == null) {
                return true;
            }
            return kind == BundleKind.SET
                    ? minQuantity == null && productIds.size() >= 2 && productIds.size() <= 5
                    : minQuantity != null;
        }

        @AssertTrue(message = "must start before it expires")
        boolean isPeriodInOrder() {
            return startsAt == null || expiresAt == null || startsAt.isBefore(expiresAt);
        }

        Terms toTerms() {
            return new Terms(name.strip(), kind, List.copyOf(productIds), minQuantity, percent, startsAt, expiresAt);
        }
    }

    public record BundleResponse(
            UUID id,
            String name,
            BundleKind kind,
            List<UUID> productIds,
            Integer minQuantity,
            int percent,
            Instant startsAt,
            Instant expiresAt) {
        static BundleResponse from(Bundle bundle) {
            return new BundleResponse(
                    bundle.id(),
                    bundle.name(),
                    bundle.kind(),
                    bundle.productIds(),
                    bundle.minQuantity(),
                    bundle.percent(),
                    bundle.startsAt(),
                    bundle.expiresAt());
        }
    }

    /** With what only the shop sees. */
    public record ManagedBundleResponse(BundleResponse bundle, boolean active, int orders, BigDecimal discount) {
        static ManagedBundleResponse from(BundleUse use) {
            return new ManagedBundleResponse(
                    BundleResponse.from(use.bundle()), use.bundle().active(), use.orders(), use.discount());
        }
    }
}
