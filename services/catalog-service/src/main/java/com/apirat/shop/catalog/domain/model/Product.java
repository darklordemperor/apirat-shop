package com.apirat.shop.catalog.domain.model;

import com.apirat.shop.catalog.domain.exception.InvalidProductException;
import com.apirat.shop.catalog.domain.model.ProductDraft.VariantDraft;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Product aggregate: details, option groups and active variants. {@code version} guards concurrent edits.
 * {@code imageUrl} is null for a product without a picture. {@code optionImageUrls} has the pictures of the values
 * of the first option group that have their own; {@code moreImageUrls} are further pictures of the product.
 * {@code videoUrl} is null without a clip.
 * The seller can take a product off the shop ({@code hidden}), an admin can block it. A {@code draft} is hidden and was
 * never on sale; {@code publishAt} is null unless a hidden product comes on sale by itself then. {@code sale} is null without one.
 * {@code weightGrams} is that of one unit with its packaging. {@code preorderShipsOn} is null unless it is, or was, a
 * {@link Preorder}. {@code sizeChart} is null without one.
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
        List<String> moreImageUrls,
        String videoUrl,
        boolean blocked,
        boolean hidden,
        boolean draft,
        Instant publishAt,
        long version,
        Sale sale,
        int weightGrams,
        LocalDate preorderShipsOn,
        List<Spec> specs,
        SizeChart sizeChart,
        List<OptionGroup> optionGroups,
        List<ProductVariant> variants,
        Instant createdAt,
        Instant updatedAt) {
    public static final int MAX_MORE_PICTURES = 8;
    /** Of a product whose seller did not say. */
    private static final int USUAL_WEIGHT_GRAMS = 500;

    private static final int MAX_SLUG_BASE_LENGTH = 80;

    public Product {
        optionImageUrls = Map.copyOf(optionImageUrls);
        moreImageUrls = List.copyOf(moreImageUrls);
        specs = List.copyOf(specs);
        optionGroups = List.copyOf(optionGroups);
        variants = List.copyOf(variants);
    }

    /** {@code asDraft}: customers do not see it yet, and it does not need a description. */
    public static Product create(UUID shopId, ProductDraft draft, boolean asDraft, Instant now) {
        requireDescription(draft.description(), asDraft);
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
                List.of(),
                null,
                false,
                asDraft,
                asDraft,
                null,
                0,
                draft.sale(),
                draft.weightGrams() == null ? USUAL_WEIGHT_GRAMS : draft.weightGrams(),
                draft.preorderShipsOn(),
                draft.specs() == null ? List.of() : draft.specs(),
                sizeChartAfter(draft, null),
                draft.optionGroups(),
                draft.variants().stream()
                        .map(variant -> toVariant(UUID.randomUUID(), variant))
                        .toList(),
                now,
                now);
    }

    /** Whether customers see this product at all, as far as the product itself decides it. */
    public boolean offered() {
        return !blocked && !hidden;
    }

    /** Before it comes on sale, now or later. */
    public void requireComplete() {
        requireDescription(description, false);
    }

    private static void requireDescription(String description, boolean canBeMissing) {
        if (description.isEmpty() && !canBeMissing) {
            throw new InvalidProductException("description-missing", "A product on sale needs a description");
        }
    }

    public boolean onSaleAt(Instant moment) {
        return sale != null && sale.runsAt(moment);
    }

    /** What a customer pays for a variant of this product. */
    public BigDecimal priceAt(ProductVariant variant, Instant moment) {
        return variant.salePrice() != null && onSaleAt(moment) ? variant.salePrice() : variant.price();
    }

    public BigDecimal lowestPriceAt(Instant moment) {
        return variants.stream()
                .map(variant -> priceAt(variant, moment))
                .min(Comparator.naturalOrder())
                .orElseThrow();
    }

    /**
     * Applies a seller edit. A variant whose option combination already exists keeps its id, so stock
     * and carts stay attached; the slug never changes, so shared links keep working.
     */
    public Product revise(ProductDraft draft, Instant now) {
        requireDescription(draft.description(), this.draft && publishAt == null);
        Map<List<String>, UUID> existingIds =
                variants.stream().collect(Collectors.toMap(ProductVariant::optionValues, ProductVariant::id));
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
                moreImageUrls,
                videoUrl,
                blocked,
                hidden,
                this.draft,
                publishAt,
                version + 1,
                draft.sale() == null ? null : draft.sale().continuing(sale),
                draft.weightGrams() == null ? weightGrams : draft.weightGrams(),
                draft.preorderShipsOn(),
                draft.specs() == null ? specs : draft.specs(),
                sizeChartAfter(draft, sizeChart),
                draft.optionGroups(),
                draft.variants().stream()
                        .map(variant -> {
                            UUID existingId = existingIds.get(variant.optionValues());
                            return toVariant(existingId == null ? UUID.randomUUID() : existingId, variant);
                        })
                        .toList(),
                createdAt,
                now);
    }

    /** This product as it is, with other regular prices for some variants. */
    public ProductDraft withPrices(Map<UUID, BigDecimal> prices) {
        return new ProductDraft(
                name,
                description,
                categoryId,
                optionGroups,
                variants.stream()
                        .map(variant -> new VariantDraft(
                                variant.sku(),
                                prices.getOrDefault(variant.id(), variant.price()),
                                variant.salePrice(),
                                variant.optionValues()))
                        .toList(),
                sale,
                weightGrams,
                preorderShipsOn,
                null,
                null);
    }

    /** Whether the seller sees no difference between this and an earlier state of the product. */
    public boolean saysTheSameAs(Product earlier) {
        return name.equals(earlier.name)
                && description.equals(earlier.description)
                && categoryId.equals(earlier.categoryId)
                && optionGroups.equals(earlier.optionGroups)
                && variants.equals(earlier.variants)
                && weightGrams == earlier.weightGrams
                && Objects.equals(preorderShipsOn, earlier.preorderShipsOn)
                && specs.equals(earlier.specs)
                && Objects.equals(sizeChart, earlier.sizeChart)
                && Objects.equals(sale, earlier.sale);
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
        Set<UUID> previousIds =
                previous.variants().stream().map(ProductVariant::id).collect(Collectors.toSet());
        return variants.stream()
                .filter(variant -> !previousIds.contains(variant.id()))
                .toList();
    }

    private static SizeChart sizeChartAfter(ProductDraft draft, SizeChart current) {
        if (draft.sizeChart() == null) {
            return current;
        }
        return draft.sizeChart().isEmpty() ? null : draft.sizeChart();
    }

    private static ProductVariant toVariant(UUID id, VariantDraft draft) {
        return new ProductVariant(
                id, draft.sku(), inSatang(draft.price()), inSatang(draft.salePrice()), draft.optionValues());
    }

    private static BigDecimal inSatang(BigDecimal price) {
        return price == null ? null : price.setScale(2, RoundingMode.UNNECESSARY);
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
