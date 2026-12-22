package com.apirat.shop.catalog.presentation;

import com.apirat.shop.catalog.application.port.ProductSearch;
import com.apirat.shop.catalog.application.usecase.BrowseCatalogUseCase.ProductDetail;
import com.apirat.shop.catalog.domain.model.Category;
import com.apirat.shop.catalog.domain.model.OptionGroup;
import com.apirat.shop.catalog.domain.model.Product;
import com.apirat.shop.catalog.domain.model.ProductVariant;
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
            boolean mall,
            Instant createdAt
    ) {
        static ShopResponse from(Shop shop) {
            return new ShopResponse(
                    shop.id(), shop.name(), shop.description(), shop.shippingFee(), shop.mall(), shop.createdAt());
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
            int variantCount
    ) {
        static ProductCardResponse from(ProductSearch.Summary summary) {
            return new ProductCardResponse(
                    summary.id(), summary.slug(), summary.name(), summary.imageUrl(), summary.shopId(),
                    summary.shopName(), summary.mall(), summary.minPrice(), summary.maxPrice(),
                    summary.variantCount());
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
            int variantCount,
            boolean blocked,
            boolean sellerBlocked,
            Instant createdAt
    ) {
        static ManagedProductResponse from(ProductSearch.Summary summary) {
            return new ManagedProductResponse(
                    summary.id(), summary.slug(), summary.name(), summary.imageUrl(), summary.shopId(),
                    summary.shopName(), summary.minPrice(), summary.maxPrice(), summary.variantCount(),
                    summary.blocked(), summary.sellerBlocked(), summary.createdAt());
        }
    }

    record OptionGroupResponse(String name, List<String> values) {

        static OptionGroupResponse from(OptionGroup group) {
            return new OptionGroupResponse(group.name(), group.values());
        }
    }

    record VariantResponse(UUID id, String sku, BigDecimal price, List<String> optionValues) {

        static VariantResponse from(ProductVariant variant) {
            return new VariantResponse(variant.id(), variant.sku(), variant.price(), variant.optionValues());
        }
    }

    record ProductDetailResponse(
            UUID id,
            String slug,
            String name,
            String description,
            String imageUrl,
            Map<String, String> optionImageUrls,
            CategoryResponse category,
            ShopResponse shop,
            List<OptionGroupResponse> optionGroups,
            List<VariantResponse> variants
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
                    CategoryResponse.from(detail.category()),
                    ShopResponse.from(detail.shop()),
                    product.optionGroups().stream().map(OptionGroupResponse::from).toList(),
                    product.variants().stream().map(VariantResponse::from).toList());
        }
    }

    record SellerProductResponse(
            UUID id,
            String slug,
            String name,
            String description,
            String imageUrl,
            Map<String, String> optionImageUrls,
            UUID categoryId,
            boolean blocked,
            long version,
            List<OptionGroupResponse> optionGroups,
            List<VariantResponse> variants
    ) {
        static SellerProductResponse from(Product product) {
            return new SellerProductResponse(
                    product.id(),
                    product.slug(),
                    product.name(),
                    product.description(),
                    product.imageUrl(),
                    product.optionImageUrls(),
                    product.categoryId(),
                    product.blocked(),
                    product.version(),
                    product.optionGroups().stream().map(OptionGroupResponse::from).toList(),
                    product.variants().stream().map(VariantResponse::from).toList());
        }
    }
}
