package com.apirat.shop.catalog.domain.model;

import com.apirat.shop.catalog.domain.exception.InvalidProductException;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Everything a seller can edit on a product, normalized and validated as a whole.
 */
public record ProductDraft(
        String name,
        String description,
        UUID categoryId,
        List<OptionGroup> optionGroups,
        List<VariantDraft> variants
) {
    public static final int MAX_OPTION_GROUPS = 3;
    public static final int MAX_VALUES_PER_GROUP = 20;
    public static final int MAX_VARIANTS = 100;

    public record VariantDraft(String sku, BigDecimal price, List<String> optionValues) {
    }

    public ProductDraft {
        name = name.strip();
        description = description.strip();
        optionGroups = optionGroups.stream()
                .map(group -> new OptionGroup(
                        group.name().strip(), group.values().stream().map(String::strip).toList()))
                .toList();
        variants = variants.stream()
                .map(variant -> new VariantDraft(
                        variant.sku().strip(),
                        variant.price(),
                        variant.optionValues().stream().map(String::strip).toList()))
                .toList();
        validateOptionGroups(optionGroups);
        validateVariants(optionGroups, variants);
    }

    private static void validateOptionGroups(List<OptionGroup> groups) {
        require(groups.size() <= MAX_OPTION_GROUPS,
                "product-invalid", "A product can have at most " + MAX_OPTION_GROUPS + " option groups");
        require(allDistinct(groups.stream().map(OptionGroup::name).toList()),
                "options-duplicate", "Option group names must be unique");
        for (OptionGroup group : groups) {
            require(!group.name().isEmpty(), "product-invalid", "Option group name must not be blank");
            require(!group.values().isEmpty() && group.values().size() <= MAX_VALUES_PER_GROUP,
                    "product-invalid",
                    "Option group '" + group.name() + "' must have 1 to " + MAX_VALUES_PER_GROUP + " values");
            require(group.values().stream().noneMatch(String::isEmpty),
                    "product-invalid", "Option group '" + group.name() + "' has a blank value");
            require(allDistinct(group.values()),
                    "options-duplicate", "Option group '" + group.name() + "' has duplicate values");
        }
    }

    private static void validateVariants(List<OptionGroup> groups, List<VariantDraft> variants) {
        require(!variants.isEmpty() && variants.size() <= MAX_VARIANTS,
                "product-invalid", "A product must have 1 to " + MAX_VARIANTS + " variants");
        require(!groups.isEmpty() || variants.size() == 1,
                "product-invalid", "A product without options must have exactly one default variant");
        require(allDistinct(variants.stream().map(VariantDraft::sku).toList()),
                "sku-duplicate", "Variant SKUs must be unique");

        Set<List<String>> combinations = new HashSet<>();
        for (VariantDraft variant : variants) {
            require(!variant.sku().isEmpty(), "product-invalid", "Variant SKU must not be blank");
            require(variant.price().signum() > 0, "price-invalid", "Variant price must be greater than zero");
            require(variant.price().stripTrailingZeros().scale() <= 2,
                    "price-invalid", "Variant price can have at most two decimal places");
            require(variant.optionValues().size() == groups.size(),
                    "product-invalid", "Variant '" + variant.sku() + "' must choose one value for every option group");
            for (int i = 0; i < groups.size(); i++) {
                require(groups.get(i).values().contains(variant.optionValues().get(i)),
                        "product-invalid",
                        "Variant '" + variant.sku() + "' uses an unknown value for '" + groups.get(i).name() + "'");
            }
            require(combinations.add(variant.optionValues()),
                    "options-duplicate", "Two variants use the same option combination");
        }
    }

    private static boolean allDistinct(List<String> values) {
        return values.stream().map(value -> value.toLowerCase(Locale.ROOT)).distinct().count() == values.size();
    }

    private static void require(boolean condition, String code, String message) {
        if (!condition) {
            throw new InvalidProductException(code, message);
        }
    }
}
