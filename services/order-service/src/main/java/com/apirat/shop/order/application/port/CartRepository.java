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

    /** Puts lines back after a cancelled checkout, keeping whatever the customer has added since. */
    void restore(String customerKeycloakSub, List<CartLine> lines, Instant restoredAt);
}
