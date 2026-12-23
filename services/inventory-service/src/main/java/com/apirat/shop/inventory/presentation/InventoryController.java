package com.apirat.shop.inventory.presentation;

import com.apirat.shop.inventory.application.usecase.ManageStockUseCase;
import com.apirat.shop.inventory.domain.model.StockItem;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class InventoryController {

    private final ManageStockUseCase manageStock;

    public InventoryController(ManageStockUseCase manageStock) {
        this.manageStock = manageStock;
    }

    /** Public: sellable units per variant. Variants without a stock record are left out. */
    @GetMapping("/api/v1/inventory/availability")
    public List<AvailabilityResponse> getAvailability(
            @RequestParam @NotEmpty @Size(max = 100) List<UUID> variantIds
    ) {
        return manageStock.getAvailability(variantIds).stream()
                .map(item -> new AvailabilityResponse(item.variantId(), item.available()))
                .toList();
    }

    /** Public: which of these products have at least one unit to sell. All others are sold out. */
    @GetMapping("/api/v1/inventory/in-stock")
    public List<UUID> getProductsInStock(@RequestParam @NotEmpty @Size(max = 100) List<UUID> productIds) {
        return manageStock.getProductsInStock(productIds);
    }

    @GetMapping("/api/v1/seller/inventory")
    @PreAuthorize("hasAuthority('SHOP_PRODUCTS')")
    public List<StockResponse> listStock(@AuthenticationPrincipal Jwt jwt, @RequestParam UUID productId) {
        return manageStock.listForSeller(jwt.getSubject(), productId).stream().map(StockResponse::from).toList();
    }

    /** What is almost or completely sold out. */
    @GetMapping("/api/v1/seller/inventory/low-stock")
    @PreAuthorize("hasAuthority('SHOP_PRODUCTS')")
    public List<StockResponse> listLowStock(@AuthenticationPrincipal Jwt jwt) {
        return manageStock.listLowForSeller(jwt.getSubject()).stream().map(StockResponse::from).toList();
    }

    /** Sellable units per product, for the product list of the seller. */
    @GetMapping("/api/v1/seller/inventory/totals")
    @PreAuthorize("hasAuthority('SHOP_PRODUCTS')")
    public List<ProductTotalResponse> listTotals(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam @NotEmpty @Size(max = 100) List<UUID> productIds
    ) {
        return manageStock.getTotalsForSeller(jwt.getSubject(), productIds).entrySet().stream()
                .map(total -> new ProductTotalResponse(total.getKey(), total.getValue()))
                .toList();
    }

    @PutMapping("/api/v1/seller/inventory/{variantId}")
    @PreAuthorize("hasAuthority('SHOP_PRODUCTS')")
    public StockResponse setStock(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID variantId,
            @Valid @RequestBody SetStockRequest request
    ) {
        return StockResponse.from(manageStock.setOnHand(
                jwt.getSubject(), variantId, request.onHand(), request.expectedOnHand()));
    }

    /** {@code expectedOnHand} is the value last read by the client; 409 when it changed since. */
    public record SetStockRequest(
            @NotNull @PositiveOrZero @Max(1_000_000) Integer onHand,
            @NotNull @PositiveOrZero Integer expectedOnHand
    ) {
    }

    public record AvailabilityResponse(UUID variantId, int available) {
    }

    public record ProductTotalResponse(UUID productId, int available) {
    }

    public record StockResponse(UUID variantId, int onHand, int reserved, int available) {

        static StockResponse from(StockItem item) {
            return new StockResponse(item.variantId(), item.onHand(), item.reserved(), item.available());
        }
    }
}
