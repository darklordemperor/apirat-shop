package com.apirat.shop.catalog.domain.model;

import com.apirat.shop.catalog.domain.exception.InvalidProductException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Everything a seller can edit on a product, normalized and validated as a whole. {@code sale} is null without a sale.
 * {@code weightGrams}, {@code specs} and {@code sizeChart} are null to leave them as they are; an empty size chart takes
 * it away. {@code preorderShipsOn} is null unless it is a {@link Preorder}.
 */
public record ProductDraft(
        String name,
        String description,
        UUID categoryId,
        List<OptionGroup> optionGroups,
        List<VariantDraft> variants,
        Sale sale,
        Integer weightGrams,
        LocalDate preorderShipsOn,
        List<Spec> specs,
        SizeChart sizeChart) {
    public static final int MAX_WEIGHT_GRAMS = 100_000;
    public static final int MAX_OPTION_GROUPS = 3;
    public static final int MAX_VALUES_PER_GROUP = 20;
    public static final int MAX_VARIANTS = 100;
    public static final int MAX_SPECS = 20;
    public static final int MAX_MEASURES = 8;
    public static final int MAX_SIZES = 20;

    /** {@code salePrice} is null for a variant that takes no part in the sale. */
    public record VariantDraft(String sku, BigDecimal price, BigDecimal salePrice, List<String> optionValues) {}

    public ProductDraft {
        name = name.strip();
        description = description.strip();
        optionGroups = optionGroups.stream()
                .map(group -> new OptionGroup(
                        group.name().strip(),
                        group.values().stream().map(String::strip).toList()))
                .toList();
        variants = variants.stream()
                .map(variant -> new VariantDraft(
                        variant.sku().strip(),
                        variant.price(),
                        variant.salePrice(),
                        variant.optionValues().stream().map(String::strip).toList()))
                .toList();
        specs = specs == null
                ? null
                : specs.stream()
                        .map(spec -> new Spec(spec.name().strip(), spec.value().strip()))
                        .toList();
        sizeChart = sizeChart == null
                ? null
                : new SizeChart(
                        sizeChart.measures().stream().map(String::strip).toList(),
                        sizeChart.rows().stream()
                                .map(row -> new SizeChart.Row(
                                        row.size().strip(),
                                        row.values().stream().map(String::strip).toList()))
                                .toList());
        validateSpecs(specs);
        validateSizeChart(sizeChart);
        validateOptionGroups(optionGroups);
        validateVariants(optionGroups, variants);
        validateSale(sale, variants);
    }

    private static void validateSpecs(List<Spec> specs) {
        if (specs == null) {
            return;
        }
        require(
                specs.size() <= MAX_SPECS
                        && specs.stream()
                                .noneMatch(spec ->
                                        spec.name().isEmpty() || spec.value().isEmpty())
                        && allDistinct(specs.stream().map(Spec::name).toList()),
                "specs-invalid",
                "A product can have at most " + MAX_SPECS + " facts, each with a name of its own and a value");
    }

    private static void validateSizeChart(SizeChart chart) {
        if (chart == null || chart.isEmpty()) {
            return;
        }
        List<String> sizes = chart.rows().stream().map(SizeChart.Row::size).toList();
        require(
                isListOfNames(chart.measures(), MAX_MEASURES) && isListOfNames(sizes, MAX_SIZES),
                "size-chart-invalid",
                "A size chart needs 1 to %d measures and 1 to %d sizes, each with a name of its own"
                        .formatted(MAX_MEASURES, MAX_SIZES));
        require(
                chart.rows().stream()
                        .allMatch(row -> row.values().size() == chart.measures().size()),
                "size-chart-invalid",
                "Every size needs one value for each measure, which can be empty");
    }

    private static boolean isListOfNames(List<String> names, int max) {
        return !names.isEmpty()
                && names.size() <= max
                && names.stream().noneMatch(String::isEmpty)
                && allDistinct(names);
    }

    private static void validateOptionGroups(List<OptionGroup> groups) {
        require(
                groups.size() <= MAX_OPTION_GROUPS,
                "product-invalid",
                "A product can have at most " + MAX_OPTION_GROUPS + " option groups");
        require(
                allDistinct(groups.stream().map(OptionGroup::name).toList()),
                "options-duplicate",
                "Option group names must be unique");
        for (OptionGroup group : groups) {
            require(!group.name().isEmpty(), "product-invalid", "Option group name must not be blank");
            require(
                    !group.values().isEmpty() && group.values().size() <= MAX_VALUES_PER_GROUP,
                    "product-invalid",
                    "Option group '" + group.name() + "' must have 1 to " + MAX_VALUES_PER_GROUP + " values");
            require(
                    group.values().stream().noneMatch(String::isEmpty),
                    "product-invalid",
                    "Option group '" + group.name() + "' has a blank value");
            require(
                    allDistinct(group.values()),
                    "options-duplicate",
                    "Option group '" + group.name() + "' has duplicate values");
        }
    }

    private static void validateVariants(List<OptionGroup> groups, List<VariantDraft> variants) {
        require(
                !variants.isEmpty() && variants.size() <= MAX_VARIANTS,
                "product-invalid",
                "A product must have 1 to " + MAX_VARIANTS + " variants");
        require(
                !groups.isEmpty() || variants.size() == 1,
                "product-invalid",
                "A product without options must have exactly one default variant");
        require(
                allDistinct(variants.stream().map(VariantDraft::sku).toList()),
                "sku-duplicate",
                "Variant SKUs must be unique");

        Set<List<String>> combinations = new HashSet<>();
        for (VariantDraft variant : variants) {
            require(!variant.sku().isEmpty(), "product-invalid", "Variant SKU must not be blank");
            validatePrice(variant.price());
            require(
                    variant.optionValues().size() == groups.size(),
                    "product-invalid",
                    "Variant '" + variant.sku() + "' must choose one value for every option group");
            for (int i = 0; i < groups.size(); i++) {
                require(
                        groups.get(i).values().contains(variant.optionValues().get(i)),
                        "product-invalid",
                        "Variant '" + variant.sku() + "' uses an unknown value for '"
                                + groups.get(i).name() + "'");
            }
            require(
                    combinations.add(variant.optionValues()),
                    "options-duplicate",
                    "Two variants use the same option combination");
        }
    }

    private static void validatePrice(BigDecimal price) {
        require(price.signum() > 0, "price-invalid", "Variant price must be greater than zero");
        require(
                price.stripTrailingZeros().scale() <= 2,
                "price-invalid",
                "Variant price can have at most two decimal places");
    }

    private static void validateSale(Sale sale, List<VariantDraft> variants) {
        List<VariantDraft> reduced =
                variants.stream().filter(variant -> variant.salePrice() != null).toList();
        require(
                (sale == null) == reduced.isEmpty(),
                "sale-invalid",
                "A sale needs a period and at least one variant with a sale price");
        require(
                sale == null || sale.startsAt().isBefore(sale.endsAt()),
                "sale-invalid",
                "A sale must end after it starts");
        require(
                sale == null || isLimit(sale.quantity()) && isLimit(sale.perCustomer()),
                "sale-invalid",
                "The limits of a sale must be greater than zero");
        for (VariantDraft variant : reduced) {
            validatePrice(variant.salePrice());
            require(
                    variant.salePrice().compareTo(variant.price()) < 0,
                    "sale-invalid",
                    "The sale price of '" + variant.sku() + "' must be lower than its price");
        }
    }

    private static boolean isLimit(Integer units) {
        return units == null || units > 0;
    }

    private static boolean allDistinct(List<String> values) {
        return values.stream()
                        .map(value -> value.toLowerCase(Locale.ROOT))
                        .distinct()
                        .count()
                == values.size();
    }

    private static void require(boolean condition, String code, String message) {
        if (!condition) {
            throw new InvalidProductException(code, message);
        }
    }
}
