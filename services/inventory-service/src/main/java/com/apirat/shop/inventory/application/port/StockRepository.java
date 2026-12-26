package com.apirat.shop.inventory.application.port;

import com.apirat.shop.inventory.domain.model.StockItem;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface StockRepository {

    /** Opens an empty stock record. Does nothing when the variant already has one. */
    void open(UUID variantId, UUID productId, UUID shopId, String sellerKeycloakSub, Instant createdAt);

    List<StockItem> findByIds(Collection<UUID> variantIds);

    /** Those of the given products that have a variant with sellable units. */
    List<UUID> findProductsInStock(Collection<UUID> productIds);

    List<StockItem> findOwnedByProducts(String sellerKeycloakSub, Collection<UUID> productIds);

    /**
     * What this seller has so few units of that they want to know, latest change first: deleted products, which this
     * service does not know about, stay behind.
     */
    List<StockItem> findLow(String sellerKeycloakSub, int limit);

    /** From how many units on the seller is warned, for each product. Without an entry they never want to be. */
    Map<UUID, Integer> findLowAt(Collection<UUID> productIds);

    /** {@code units} is null for never. Returns false when the product is not of this seller. */
    boolean setLowAt(String sellerKeycloakSub, UUID productId, Integer units);

    /** Returns false when the seller heard about this product after {@code pausedSince}. */
    boolean claimLowNews(UUID productId, Instant now, Instant pausedSince);

    /** Locks one record of this seller until the transaction ends. Empty when it is not theirs. */
    Optional<StockItem> lockOwned(String sellerKeycloakSub, UUID variantId);

    void setOnHand(UUID variantId, int onHand, Instant updatedAt);

    /** Locks the records in a fixed order, so checkouts sharing variants cannot deadlock. */
    List<StockItem> lockAll(Collection<UUID> variantIds);

    /**
     * Compares the stock of a product with what was last announced. Returns the variants with sellable units when these
     * are others now.
     */
    Optional<List<UUID>> refreshProductState(UUID productId);

    /** Sellable units of each of the given products, as far as they belong to this seller. */
    Map<UUID, Integer> sumAvailable(String sellerKeycloakSub, Collection<UUID> productIds);

    /** Applies the given changes per unit reserved: +1/-1/0 to on-hand and to reserved. */
    void adjust(Map<UUID, Integer> quantities, int onHandSign, int reservedSign, Instant updatedAt);
}
