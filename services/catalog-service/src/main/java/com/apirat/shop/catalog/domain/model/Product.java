package com.apirat.shop.catalog.domain.model;

import com.apirat.shop.catalog.domain.model.ProductDraft.VariantDraft;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Product aggregate: details, option groups and active variants. {@code version} guards concurrent edits.
 * {@code imageUrl} is null for a product without a picture. {@code optionImageUrls} has the pictures of the values
 * of the first option group that have their own.
 */
public record Product(
        UUID id,
        UUID shopId,
        UUID categoryId,
        String slug,
        String name,
        String description,
        String imageUrl,
        Map<String, String> optionImageUrls,
        boolean blocked,
        long version,
        List<OptionGroup> optionGroups,
        List<ProductVariant> variants,
        Instant createdAt,
        Instant updatedAt
) {
    private static final int MAX_SLUG_BASE_LENGTH = 80;

    public Product {
        optionImageUrls = Map.copyOf(optionImageUrls);
        optionGroups = List.copyOf(optionGroups);
        variants = List.copyOf(variants);
    }

    public static Product create(UUID shopId, ProductDraft draft, Instant now) {
        UUID id = UUID.randomUUID();
        return new Product(
                id,
                shopId,
                draft.categoryId(),
                slugFor(draft.name(), id),
                draft.name(),
                draft.description(),
                null,
                Map.of(),
                false,
                0,
                draft.optionGroups(),
                draft.variants().stream().map(variant -> toVariant(UUID.randomUUID(), variant)).toList(),
                now,
                now
        );
    }

    public BigDecimal lowestPrice() {
        return variants.stream().map(ProductVariant::price).min(Comparator.naturalOrder()).orElseThrow();
    }

    /**
     * Applies a seller edit. A variant whose option combination already exists keeps its id, so stock
     * and carts stay attached; the slug never changes, so shared links keep working.
     */
    public Product revise(ProductDraft draft, Instant now) {
        Map<List<String>, UUID> existingIds = variants.stream()
                .collect(Collectors.toMap(ProductVariant::optionValues, ProductVariant::id));
        return new Product(
                id,
                shopId,
                draft.categoryId(),
                slug,
                draft.name(),
                draft.description(),
                imageUrl,
                optionImageUrls.entrySet().stream()
                        .filter(image -> picturedValues(draft.optionGroups()).contains(image.getKey()))
                        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue)),
                blocked,
                version + 1,
                draft.optionGroups(),
                draft.variants().stream()
                        .map(variant -> {
                            UUID existingId = existingIds.get(variant.optionValues());
                            return toVariant(existingId == null ? UUID.randomUUID() : existingId, variant);
                        })
                        .toList(),
                createdAt,
                now
        );
    }

    /** The option values that can have their own picture. */
    public List<String> picturedValues() {
        return picturedValues(optionGroups);
    }

    private static List<String> picturedValues(List<OptionGroup> groups) {
        return groups.isEmpty() ? List.of() : groups.getFirst().values();
    }

    /** Variants present here but not in {@code previous}. */
    public List<ProductVariant> variantsAddedSince(Product previous) {
        Set<UUID> previousIds = previous.variants().stream()
                .map(ProductVariant::id)
                .collect(Collectors.toSet());
        return variants.stream().filter(variant -> !previousIds.contains(variant.id())).toList();
    }

    private static ProductVariant toVariant(UUID id, VariantDraft draft) {
        BigDecimal price = draft.price().setScale(2, RoundingMode.UNNECESSARY);
        return new ProductVariant(id, draft.sku(), price, draft.optionValues());
    }

    /** ASCII slug plus an id suffix; names without Latin characters (Thai) fall back to "product". */
    private static String slugFor(String name, UUID id) {
        String base = Normalizer.normalize(name, Normalizer.Form.NFKD)
                .toLowerCase(Locale.ROOT)
                .replaceAll("\\p{M}+", "")
                .replaceAll("[^a-z0-9]+", "-");
        base = base.substring(0, Math.min(base.length(), MAX_SLUG_BASE_LENGTH)).replaceAll("^-+|-+$", "");
        return (base.isEmpty() ? "product" : base) + "-" + id.toString().substring(0, 8);
    }
}
