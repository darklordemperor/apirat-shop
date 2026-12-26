package com.apirat.shop.catalog.presentation;

import com.apirat.shop.catalog.application.port.ProductSearch;
import com.apirat.shop.catalog.application.usecase.BrowseCatalogUseCase.ProductDetail;
import com.apirat.shop.catalog.application.usecase.BrowseCatalogUseCase.Suggestions;
import com.apirat.shop.catalog.domain.model.Category;
import com.apirat.shop.catalog.domain.model.Holiday;
import com.apirat.shop.catalog.domain.model.OptionGroup;
import com.apirat.shop.catalog.domain.model.Preorder;
import com.apirat.shop.catalog.domain.model.Product;
import com.apirat.shop.catalog.domain.model.ProductVariant;
import com.apirat.shop.catalog.domain.model.Sale;
import com.apirat.shop.catalog.domain.model.ShippingOption;
import com.apirat.shop.catalog.domain.model.Shop;
import com.apirat.shop.catalog.domain.model.SizeChart;
import com.apirat.shop.catalog.domain.model.Spec;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * JSON shapes returned by catalog-service.
 */
final class CatalogResponses {

    private CatalogResponses() {}

    record PageResponse<T>(List<T> items, int page, int size, long totalItems, long totalPages, boolean approximate) {

        static <T> PageResponse<T> from(ProductSearch.Page page, Function<ProductSearch.Summary, T> mapper) {
            return new PageResponse<>(
                    page.items().stream().map(mapper).toList(),
                    page.page(),
                    page.size(),
                    page.totalItems(),
                    Math.ceilDiv(page.totalItems(), page.size()),
                    page.approximate());
        }
    }

    record SuggestionsResponse(
            List<SuggestedProduct> products, List<CategoryResponse> categories, List<ProductSearch.ShopName> shops) {

        static SuggestionsResponse from(Suggestions suggestions) {
            return new SuggestionsResponse(
                    suggestions.products().stream().map(SuggestedProduct::from).toList(),
                    suggestions.categories().stream()
                            .map(CategoryResponse::from)
                            .toList(),
                    suggestions.shops());
        }
    }

    record SuggestedProduct(UUID id, String slug, String name, String imageUrl) {

        static SuggestedProduct from(ProductSearch.Summary product) {
            return new SuggestedProduct(product.id(), product.slug(), product.name(), product.imageUrl());
        }
    }

    /** {@code parentId} is null for a main category. */
    record CategoryResponse(UUID id, String slug, String name, UUID parentId) {

        static CategoryResponse from(Category category) {
            return new CategoryResponse(category.id(), category.slug(), category.name(), category.parentId());
        }
    }

    /** {@code closed} tells whether it has begun. */
    record HolidayResponse(LocalDate closedFrom, LocalDate opensOn, boolean closed) {

        /** Null when there is none, or when it is over. */
        static HolidayResponse from(Holiday holiday) {
            LocalDate today = LocalDate.now(Holiday.ZONE);
            return holiday == null || !holiday.opensOn().isAfter(today)
                    ? null
                    : new HolidayResponse(holiday.closedFrom(), holiday.opensOn(), holiday.isOn(today));
        }
    }

    record ShopResponse(
            UUID id,
            String name,
            String description,
            List<ShippingOption> shippingOptions,
            BigDecimal freeShippingFrom,
            boolean mall,
            int followers,
            HolidayResponse holiday,
            Instant createdAt) {
        static ShopResponse from(Shop shop) {
            return new ShopResponse(
                    shop.id(),
                    shop.name(),
                    shop.description(),
                    shop.shippingOptions(),
                    shop.freeShippingFrom(),
                    shop.mall(),
                    shop.followers(),
                    HolidayResponse.from(shop.holiday()),
                    shop.createdAt());
        }
    }

    /** {@code quantity} and {@code left} are null when it is not limited, as is {@code perCustomer}. */
    record RunningSale(Instant endsAt, Integer quantity, Integer left, Integer perCustomer) {

        static RunningSale from(Sale sale) {
            return sale == null
                    ? null
                    : new RunningSale(sale.endsAt(), sale.quantity(), sale.left(), sale.perCustomer());
        }
    }

    /** {@code preorderShipsOn} is null unless that day is still to come. */
    record ProductCardResponse(
            UUID id,
            String slug,
            String name,
            String imageUrl,
            UUID shopId,
            String shopName,
            boolean mall,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            BigDecimal regularMinPrice,
            boolean onSale,
            RunningSale sale,
            int variantCount,
            BigDecimal ratingAverage,
            int ratingCount,
            LocalDate preorderShipsOn) {
        static ProductCardResponse from(ProductSearch.Summary summary) {
            return new ProductCardResponse(
                    summary.id(),
                    summary.slug(),
                    summary.name(),
                    summary.imageUrl(),
                    summary.shopId(),
                    summary.shopName(),
                    summary.mall(),
                    summary.minPrice(),
                    summary.maxPrice(),
                    summary.regularMinPrice(),
                    summary.onSale(),
                    RunningSale.from(summary.sale()),
                    summary.variantCount(),
                    summary.rating().average(),
                    summary.rating().count(),
                    summary.preorderShipsOn());
        }
    }

    /** List row for sellers and admins, including moderation state. */
    record ManagedProductResponse(
            UUID id,
            String slug,
            String name,
            String imageUrl,
            UUID shopId,
            String shopName,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            boolean onSale,
            int variantCount,
            boolean blocked,
            boolean hidden,
            boolean draft,
            Instant publishAt,
            boolean sellerBlocked,
            Instant createdAt) {
        static ManagedProductResponse from(ProductSearch.Summary summary) {
            return new ManagedProductResponse(
                    summary.id(),
                    summary.slug(),
                    summary.name(),
                    summary.imageUrl(),
                    summary.shopId(),
                    summary.shopName(),
                    summary.minPrice(),
                    summary.maxPrice(),
                    summary.onSale(),
                    summary.variantCount(),
                    summary.blocked(),
                    summary.hidden(),
                    summary.draft(),
                    summary.publishAt(),
                    summary.sellerBlocked(),
                    summary.createdAt());
        }
    }

    record OptionGroupResponse(String name, List<String> values) {

        static OptionGroupResponse from(OptionGroup group) {
            return new OptionGroupResponse(group.name(), group.values());
        }
    }

    /** {@code price} is what a customer pays now. {@code regularPrice} is null when that is the regular price. */
    record VariantResponse(UUID id, String sku, BigDecimal price, BigDecimal regularPrice, List<String> optionValues) {

        static VariantResponse from(Product product, ProductVariant variant, Instant now) {
            BigDecimal price = product.priceAt(variant, now);
            return new VariantResponse(
                    variant.id(),
                    variant.sku(),
                    price,
                    price.compareTo(variant.price()) < 0 ? variant.price() : null,
                    variant.optionValues());
        }
    }

    /** As the seller entered it, whether or not the sale runs now. */
    record SellerVariantResponse(
            UUID id, String sku, BigDecimal price, BigDecimal salePrice, List<String> optionValues) {

        static SellerVariantResponse from(ProductVariant variant) {
            return new SellerVariantResponse(
                    variant.id(), variant.sku(), variant.price(), variant.salePrice(), variant.optionValues());
        }
    }

    /**
     * {@code parentCategory} is null when the product is in a main category, {@code sale} when no sale runs now,
     * {@code preorderShipsOn} unless that day is still to come, {@code sizeChart} and {@code videoUrl} without one.
     */
    record ProductDetailResponse(
            UUID id,
            String slug,
            String name,
            String description,
            String imageUrl,
            Map<String, String> optionImageUrls,
            List<String> moreImageUrls,
            String videoUrl,
            CategoryResponse category,
            CategoryResponse parentCategory,
            ShopResponse shop,
            BigDecimal ratingAverage,
            int ratingCount,
            List<OptionGroupResponse> optionGroups,
            List<VariantResponse> variants,
            RunningSale sale,
            LocalDate preorderShipsOn,
            List<Spec> specs,
            SizeChart sizeChart) {
        static ProductDetailResponse from(ProductDetail detail) {
            Product product = detail.product();
            return new ProductDetailResponse(
                    product.id(),
                    product.slug(),
                    product.name(),
                    product.description(),
                    product.imageUrl(),
                    product.optionImageUrls(),
                    product.moreImageUrls(),
                    product.videoUrl(),
                    CategoryResponse.from(detail.category()),
                    detail.parentCategory() == null ? null : CategoryResponse.from(detail.parentCategory()),
                    ShopResponse.from(detail.shop()),
                    detail.rating().average(),
                    detail.rating().count(),
                    product.optionGroups().stream()
                            .map(OptionGroupResponse::from)
                            .toList(),
                    product.variants().stream()
                            .map(variant -> VariantResponse.from(product, variant, detail.readAt()))
                            .toList(),
                    product.onSaleAt(detail.readAt()) ? RunningSale.from(product.sale()) : null,
                    Preorder.ahead(product.preorderShipsOn()),
                    product.specs(),
                    product.sizeChart());
        }
    }

    record SellerProductResponse(
            UUID id,
            String slug,
            String name,
            String description,
            String imageUrl,
            Map<String, String> optionImageUrls,
            List<String> moreImageUrls,
            String videoUrl,
            UUID categoryId,
            boolean blocked,
            boolean hidden,
            boolean draft,
            Instant publishAt,
            long version,
            List<OptionGroupResponse> optionGroups,
            List<SellerVariantResponse> variants,
            Sale sale,
            int weightGrams,
            LocalDate preorderShipsOn,
            List<Spec> specs,
            SizeChart sizeChart) {
        static SellerProductResponse from(Product product) {
            return new SellerProductResponse(
                    product.id(),
                    product.slug(),
                    product.name(),
                    product.description(),
                    product.imageUrl(),
                    product.optionImageUrls(),
                    product.moreImageUrls(),
                    product.videoUrl(),
                    product.categoryId(),
                    product.blocked(),
                    product.hidden(),
                    product.draft(),
                    product.publishAt(),
                    product.version(),
                    product.optionGroups().stream()
                            .map(OptionGroupResponse::from)
                            .toList(),
                    product.variants().stream().map(SellerVariantResponse::from).toList(),
                    product.sale(),
                    product.weightGrams(),
                    Preorder.ahead(product.preorderShipsOn()),
                    product.specs(),
                    product.sizeChart());
        }
    }
}
