package com.apirat.shop.inventory.presentation;

import com.apirat.shop.inventory.application.port.StockHistory.MovementPage;
import com.apirat.shop.inventory.application.usecase.ManageStockUseCase;
import com.apirat.shop.inventory.application.usecase.ManageStockUseCase.Actor;
import com.apirat.shop.inventory.domain.exception.BusinessConflictException;
import com.apirat.shop.inventory.domain.exception.ResourceNotFoundException;
import com.apirat.shop.inventory.domain.model.StockItem;
import com.apirat.shop.inventory.domain.model.StockMovement;
import com.apirat.shop.support.staff.ShopStaffFilter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class InventoryController {

    private final ManageStockUseCase manageStock;

    public InventoryController(ManageStockUseCase manageStock) {
        this.manageStock = manageStock;
    }

    /** Public: sellable units per variant. Variants without a stock record are left out. */
    @GetMapping("/api/v1/inventory/availability")
    public List<AvailabilityResponse> getAvailability(@RequestParam @NotEmpty @Size(max = 100) List<UUID> variantIds) {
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
    public List<StockResponse> listStock(
            @AuthenticationPrincipal Jwt jwt, @RequestParam @NotEmpty @Size(max = 20) List<UUID> productId) {
        return manageStock.listForSeller(jwt.getSubject(), productId).stream()
                .map(StockResponse::from)
                .toList();
    }

    /** What is almost or completely sold out. */
    @GetMapping("/api/v1/seller/inventory/low-stock")
    @PreAuthorize("hasAuthority('SHOP_PRODUCTS')")
    public List<StockResponse> listLowStock(@AuthenticationPrincipal Jwt jwt) {
        return manageStock.listLowForSeller(jwt.getSubject()).stream()
                .map(StockResponse::from)
                .toList();
    }

    /** From how many units on the seller hears that a product is almost sold out. */
    @GetMapping("/api/v1/seller/inventory/low-stock/{productId}")
    @PreAuthorize("hasAuthority('SHOP_PRODUCTS')")
    public LowStockSetting getLowStockSetting(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID productId) {
        return new LowStockSetting(
                manageStock.getLowAt(jwt.getSubject(), productId).orElse(null));
    }

    @PutMapping("/api/v1/seller/inventory/low-stock/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('SHOP_PRODUCTS')")
    public void setLowStockSetting(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID productId,
            @Valid @RequestBody LowStockSetting setting) {
        manageStock.setLowAt(jwt.getSubject(), productId, setting.units());
    }

    /** Sellable units per product, for the product list of the seller. */
    @GetMapping("/api/v1/seller/inventory/totals")
    @PreAuthorize("hasAuthority('SHOP_PRODUCTS')")
    public List<ProductTotalResponse> listTotals(
            @AuthenticationPrincipal Jwt jwt, @RequestParam @NotEmpty @Size(max = 100) List<UUID> productIds) {
        return manageStock.getTotalsForSeller(jwt.getSubject(), productIds).entrySet().stream()
                .map(total -> new ProductTotalResponse(total.getKey(), total.getValue()))
                .toList();
    }

    @PutMapping("/api/v1/seller/inventory/{variantId}")
    @PreAuthorize("hasAuthority('SHOP_PRODUCTS')")
    public StockResponse setStock(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID variantId,
            @Valid @RequestBody SetStockRequest request) {
        return StockResponse.from(manageStock.setOnHand(
                jwt.getSubject(), actorOf(jwt), variantId, request.onHand(), request.expectedOnHand()));
    }

    /** Every variant is saved on its own: the answer says which ones were not, and why. */
    @PutMapping("/api/v1/seller/inventory")
    @PreAuthorize("hasAuthority('SHOP_PRODUCTS')")
    public List<StockChangeResponse> setStocks(
            @AuthenticationPrincipal Jwt jwt,
            @RequestBody @NotEmpty @Size(max = 500) List<@NotNull @Valid StockChangeRequest> changes) {
        return changes.stream()
                .map(change -> new StockChangeResponse(change.variantId(), problemOf(jwt, change)))
                .toList();
    }

    private String problemOf(Jwt jwt, StockChangeRequest change) {
        try {
            manageStock.setOnHand(
                    jwt.getSubject(), actorOf(jwt), change.variantId(), change.onHand(), change.expectedOnHand());
            return null;
        } catch (BusinessConflictException ex) {
            return ex.code();
        } catch (ResourceNotFoundException ex) {
            return "stock-changed";
        }
    }

    /** When and why the stock of a product changed. */
    @GetMapping("/api/v1/seller/inventory/history")
    @PreAuthorize("hasAuthority('SHOP_PRODUCTS')")
    public MovementPageResponse listHistory(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam UUID productId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return MovementPageResponse.from(manageStock.listHistory(jwt.getSubject(), productId, page, size));
    }

    /** The subject is the owner of the shop, also when somebody of the staff asked. */
    private static Actor actorOf(Jwt jwt) {
        String staff = jwt.getClaimAsString(ShopStaffFilter.ACTOR);
        String sub = staff == null ? jwt.getSubject() : staff;
        String username = jwt.getClaimAsString("preferred_username");
        return new Actor(sub, username == null ? sub : username);
    }

    public record MovementPageResponse(
            List<StockMovement> items, int page, int size, long totalItems, long totalPages) {
        static MovementPageResponse from(MovementPage page) {
            return new MovementPageResponse(
                    page.items(),
                    page.page(),
                    page.size(),
                    page.totalItems(),
                    Math.ceilDiv(page.totalItems(), page.size()));
        }
    }

    /** {@code expectedOnHand} is the value last read by the client; 409 when it changed since. */
    public record SetStockRequest(
            @NotNull @PositiveOrZero @Max(1_000_000) Integer onHand,
            @NotNull @PositiveOrZero Integer expectedOnHand) {}

    /** The same for one of many variants. */
    public record StockChangeRequest(
            @NotNull UUID variantId,
            @NotNull @PositiveOrZero @Max(1_000_000) Integer onHand,
            @NotNull @PositiveOrZero Integer expectedOnHand) {}

    /** {@code code} is null when it was saved, otherwise one of those in problem.ts. */
    public record StockChangeResponse(UUID variantId, String code) {}

    /** {@code units} is null for never, and 0 for only when it is sold out. */
    public record LowStockSetting(
            @PositiveOrZero @Max(10_000) Integer units) {}

    public record AvailabilityResponse(UUID variantId, int available) {}

    public record ProductTotalResponse(UUID productId, int available) {}

    public record StockResponse(UUID variantId, int onHand, int reserved, int available) {

        static StockResponse from(StockItem item) {
            return new StockResponse(item.variantId(), item.onHand(), item.reserved(), item.available());
        }
    }
}
