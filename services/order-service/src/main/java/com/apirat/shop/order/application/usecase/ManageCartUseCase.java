package com.apirat.shop.order.application.usecase;

import com.apirat.shop.order.application.port.CartRepository;
import com.apirat.shop.order.application.port.CatalogClient;
import com.apirat.shop.order.application.port.DownstreamUnavailableException;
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

    /** @param availability null while nobody knows it: customers can still see their cart, and even order */
    public record CartView(List<ShopLines> shops, Map<UUID, Integer> availability) {

        public Integer availableOf(UUID variantId) {
            return availability == null ? null : availability.getOrDefault(variantId, 0);
        }
    }

    public CartView getCart(String customerKeycloakSub) {
        return view(carts.findLines(customerKeycloakSub));
    }

    /** With the prices and the stock of today, like the cart. */
    public CartView getSaved(String customerKeycloakSub) {
        return view(carts.findSaved(customerKeycloakSub));
    }

    private CartView view(List<CartLine> lines) {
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
        return new CartView(ShopLines.group(priced), findAvailability(variantIds));
    }

    private Map<UUID, Integer> findAvailability(List<UUID> variantIds) {
        try {
            return inventory.findAvailability(variantIds);
        } catch (DownstreamUnavailableException ex) {
            return null; // The checkout reserves the stock itself, and says so when there is none
        }
    }

    public void addItem(String customerKeycloakSub, CartLine line) {
        VariantSnapshot variant = catalog.findVariants(List.of(line.variantId())).stream()
                .filter(VariantSnapshot::sellable)
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Product is not available"));
        List<CartLine> current = carts.findLines(customerKeycloakSub);
        boolean newLine = !contains(current, line.variantId());
        if (newLine) {
            requireRoom(current);
        }
        carts.add(customerKeycloakSub, line, Instant.now(clock));
        if (newLine) {
            carts.countAddition(
                    variant.productId(),
                    variant.sellerKeycloakSub(),
                    LocalDate.now(clock.withZone(SellerSalesUseCase.ZONE)));
        }
    }

    private static void requireRoom(List<CartLine> lines) {
        if (lines.size() >= CartLine.MAX_LINES) {
            throw new BusinessConflictException(
                    "cart-full", "A cart can hold %d different items".formatted(CartLine.MAX_LINES));
        }
    }

    public void saveForLater(String customerKeycloakSub, UUID variantId) {
        List<CartLine> saved = carts.findSaved(customerKeycloakSub);
        if (saved.size() >= CartLine.MAX_LINES && !contains(saved, variantId)) {
            throw new BusinessConflictException(
                    "saved-full", "Only %d different items can be saved for later".formatted(CartLine.MAX_LINES));
        }
        if (!carts.saveForLater(customerKeycloakSub, variantId, Instant.now(clock))) {
            throw new ResourceNotFoundException("Item is not in the cart");
        }
    }

    /** Also when it cannot be bought at the moment: the cart says why. */
    public void putBack(String customerKeycloakSub, UUID variantId) {
        List<CartLine> current = carts.findLines(customerKeycloakSub);
        if (!contains(current, variantId)) {
            requireRoom(current);
        }
        if (!carts.putBack(customerKeycloakSub, variantId, Instant.now(clock))) {
            throw new ResourceNotFoundException("Item is not saved for later");
        }
    }

    public void removeSaved(String customerKeycloakSub, UUID variantId) {
        carts.removeSaved(customerKeycloakSub, variantId);
    }

    private static boolean contains(List<CartLine> lines, UUID variantId) {
        return lines.stream().anyMatch(line -> line.variantId().equals(variantId));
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
