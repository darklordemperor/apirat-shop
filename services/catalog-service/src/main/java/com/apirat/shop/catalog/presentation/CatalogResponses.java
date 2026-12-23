package com.apirat.shop.catalog.presentation;

import com.apirat.shop.catalog.application.port.ProductSearch;
import com.apirat.shop.catalog.application.usecase.BrowseCatalogUseCase.ProductDetail;
import com.apirat.shop.catalog.domain.model.Category;
import com.apirat.shop.catalog.domain.model.OptionGroup;
import com.apirat.shop.catalog.domain.model.Product;
import com.apirat.shop.catalog.domain.model.ProductVariant;
import com.apirat.shop.catalog.domain.model.Sale;
import com.apirat.shop.catalog.domain.model.Shop;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * JSON shapes returned by catalog-service.
 */
final class CatalogResponses {

    private CatalogResponses() {
    }

    record PageResponse<T>(List<T> items, int page, int size, long totalItems, long totalPages) {

        static <T> PageResponse<T> from(ProductSearch.Page page, Function<ProductSearch.Summary, T> mapper) {
            return new PageResponse<>(
                    page.items().stream().map(mapper).toList(),
                    page.page(),
                    page.size(),
                    page.totalItems(),
                    Math.ceilDiv(page.totalItems(), page.size()));
        }
    }

    record CategoryResponse(UUID id, String slug, String name) {

        static CategoryResponse from(Category category) {
            return new CategoryResponse(category.id(), category.slug(), category.name());
        }
    }

    record ShopResponse(
            UUID id,
            String name,
            String description,
            BigDecimal shippingFee,
            BigDecimal freeShippingFrom,
            boolean mall,
            Instant createdAt
    ) {
        static ShopResponse from(Shop shop) {
            return new ShopResponse(
                    shop.id(), shop.name(), shop.description(), shop.shippingFee(), shop.freeShippingFrom(),
                    shop.mall(), shop.createdAt());
        }
    }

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
            int variantCount,
            BigDecimal ratingAverage,
            int ratingCount
    ) {
        static ProductCardResponse from(ProductSearch.Summary summary) {
            return new ProductCardResponse(
                    summary.id(), summary.slug(), summary.name(), summary.imageUrl(), summary.shopId(),
                    summary.shopName(), summary.mall(), summary.minPrice(), summary.maxPrice(),
                    summary.regularMinPrice(), summary.onSale(), summary.variantCount(),
                    summary.rating().average(), summary.rating().count());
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
            boolean sellerBlocked,
            Instant createdAt
    ) {
        static ManagedProductResponse from(ProductSearch.Summary summary) {
            return new ManagedProductResponse(
                    summary.id(), summary.slug(), summary.name(), summary.imageUrl(), summary.shopId(),
                    summary.shopName(), summary.minPrice(), summary.maxPrice(), summary.onSale(),
                    summary.variantCount(), summary.blocked(), summary.hidden(), summary.sellerBlocked(), summary.createdAt());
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
            return new VariantResponse(variant.id(), variant.sku(), price,
                    price.compareTo(variant.price()) < 0 ? variant.price() : null, variant.optionValues());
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

    /** {@code saleEndsAt} is null when no sale runs now. */
    record ProductDetailResponse(
            UUID id,
            String slug,
            String name,
            String description,
            String imageUrl,
            Map<String, String> optionImageUrls,
            List<String> moreImageUrls,
            CategoryResponse category,
            ShopResponse shop,
            BigDecimal ratingAverage,
            int ratingCount,
            List<OptionGroupResponse> optionGroups,
            List<VariantResponse> variants,
            Instant saleEndsAt
    ) {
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
                    CategoryResponse.from(detail.category()),
                    ShopResponse.from(detail.shop()),
                    detail.rating().average(),
                    detail.rating().count(),
                    product.optionGroups().stream().map(OptionGroupResponse::from).toList(),
                    product.variants().stream()
                            .map(variant -> VariantResponse.from(product, variant, detail.readAt()))
                            .toList(),
                    product.onSaleAt(detail.readAt()) ? product.sale().endsAt() : null);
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
            UUID categoryId,
            boolean blocked,
            boolean hidden,
            long version,
            List<OptionGroupResponse> optionGroups,
            List<SellerVariantResponse> variants,
            Sale sale
    ) {
        static SellerProductResponse from(Product product) {
            return new SellerProductResponse(
                    product.id(),
                    product.slug(),
                    product.name(),
                    product.description(),
                    product.imageUrl(),
                    product.optionImageUrls(),
                    product.moreImageUrls(),
                    product.categoryId(),
                    product.blocked(),
                    product.hidden(),
                    product.version(),
                    product.optionGroups().stream().map(OptionGroupResponse::from).toList(),
                    product.variants().stream().map(SellerVariantResponse::from).toList(),
                    product.sale());
        }
    }
}
