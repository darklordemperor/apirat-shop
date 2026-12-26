package com.apirat.shop.order.application.port;

import com.apirat.shop.order.domain.model.CartLine;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface CartRepository {

    /** Oldest line first. */
    List<CartLine> findLines(String customerKeycloakSub);

    /** Adds to an existing line, capped at the maximum quantity. */
    void add(String customerKeycloakSub, CartLine line, Instant addedAt);

    /** Counts that a product of this seller came into a cart. */
    void countAddition(UUID productId, String sellerKeycloakSub, LocalDate day);

    /** Returns false when the variant is not in the cart. */
    boolean setQuantity(String customerKeycloakSub, CartLine line);

    void remove(String customerKeycloakSub, Collection<UUID> variantIds);

    /** What the customer took out of the cart to buy it another time, newest first. */
    List<CartLine> findSaved(String customerKeycloakSub);

    /**
     * Moves a line out of the cart, together with what was saved of it before. Returns false when the variant is not in
     * the cart.
     */
    boolean saveForLater(String customerKeycloakSub, UUID variantId, Instant savedAt);

    /** The way back of {@link #saveForLater}. Returns false when the variant is not saved. */
    boolean putBack(String customerKeycloakSub, UUID variantId, Instant addedAt);

    void removeSaved(String customerKeycloakSub, UUID variantId);

    /** Puts lines back after a cancelled checkout, keeping whatever the customer has added since. */
    void restore(String customerKeycloakSub, List<CartLine> lines, Instant restoredAt);
}
