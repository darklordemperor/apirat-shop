package com.apirat.shop.order.application.usecase;

import com.apirat.shop.order.application.port.CartRepository;
import com.apirat.shop.order.application.port.CatalogClient;
import com.apirat.shop.order.application.port.InventoryClient;
import com.apirat.shop.order.domain.exception.BusinessConflictException;
import com.apirat.shop.order.domain.exception.ResourceNotFoundException;
import com.apirat.shop.order.domain.model.CartLine;
import com.apirat.shop.order.domain.model.PricedLine;
import com.apirat.shop.order.domain.model.ShopLines;
import com.apirat.shop.order.domain.model.VariantSnapshot;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The cart stores only variant ids and quantities; names, prices and stock are always current.
 */
public class ManageCartUseCase {

    private final CartRepository carts;
    private final CatalogClient catalog;
    private final InventoryClient inventory;
    private final Clock clock;

    public ManageCartUseCase(CartRepository carts, CatalogClient catalog, InventoryClient inventory, Clock clock) {
        this.carts = carts;
        this.catalog = catalog;
        this.inventory = inventory;
        this.clock = clock;
    }

    public record CartView(List<ShopLines> shops, Map<UUID, Integer> availability) {
    }

    public CartView getCart(String customerKeycloakSub) {
        List<CartLine> lines = carts.findLines(customerKeycloakSub);
        if (lines.isEmpty()) {
            return new CartView(List.of(), Map.of());
        }
        List<UUID> variantIds = lines.stream().map(CartLine::variantId).toList();
        Map<UUID, VariantSnapshot> variants = catalog.findVariants(variantIds).stream()
                .collect(Collectors.toMap(VariantSnapshot::variantId, Function.identity()));
        List<PricedLine> priced = lines.stream()
                .map(line -> {
                    VariantSnapshot variant = variants.get(line.variantId());
                    return variant == null ? null : new PricedLine(variant, line.quantity());
                })
                .filter(Objects::nonNull)
                .toList();
        return new CartView(ShopLines.group(priced), inventory.findAvailability(variantIds));
    }

    public void addItem(String customerKeycloakSub, CartLine line) {
        VariantSnapshot variant = catalog.findVariants(List.of(line.variantId())).stream()
                .filter(VariantSnapshot::sellable)
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Product is not available"));
        List<CartLine> current = carts.findLines(customerKeycloakSub);
        boolean newLine = current.stream().noneMatch(existing -> existing.variantId().equals(line.variantId()));
        if (newLine && current.size() >= CartLine.MAX_LINES) {
            throw new BusinessConflictException(
                    "cart-full", "A cart can hold %d different items".formatted(CartLine.MAX_LINES));
        }
        carts.add(customerKeycloakSub, line, Instant.now(clock));
        if (newLine) {
            carts.countAddition(
                    variant.productId(), variant.sellerKeycloakSub(), LocalDate.now(clock.withZone(SellerSalesUseCase.ZONE)));
        }
    }

    public void setQuantity(String customerKeycloakSub, CartLine line) {
        if (!carts.setQuantity(customerKeycloakSub, line)) {
            throw new ResourceNotFoundException("Item is not in the cart");
        }
    }

    public void removeItem(String customerKeycloakSub, UUID variantId) {
        carts.remove(customerKeycloakSub, List.of(variantId));
    }
}
