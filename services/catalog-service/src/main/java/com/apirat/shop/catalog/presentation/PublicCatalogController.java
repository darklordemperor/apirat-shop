package com.apirat.shop.catalog.presentation;

import com.apirat.shop.catalog.application.port.ProductSearch;
import com.apirat.shop.catalog.application.port.SitemapReader.Sitemap;
import com.apirat.shop.catalog.application.usecase.BrowseCatalogUseCase;
import com.apirat.shop.catalog.application.usecase.ManageSellerCatalogUseCase;
import com.apirat.shop.catalog.application.usecase.RecommendProductsUseCase;
import com.apirat.shop.catalog.domain.model.PictureFile;
import com.apirat.shop.catalog.presentation.CatalogResponses.CategoryResponse;
import com.apirat.shop.catalog.presentation.CatalogResponses.PageResponse;
import com.apirat.shop.catalog.presentation.CatalogResponses.ProductCardResponse;
import com.apirat.shop.catalog.presentation.CatalogResponses.ProductDetailResponse;
import com.apirat.shop.catalog.presentation.CatalogResponses.ShopResponse;
import com.apirat.shop.catalog.presentation.CatalogResponses.SuggestionsResponse;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PublicCatalogController {

    /**
     * Replaces Spring Security's default "no-store", which would stop Angular SSR from handing the
     * response to the browser. Browsers still revalidate, so blocked products disappear at once.
     */
    private static final CacheControl REVALIDATE =
            CacheControl.maxAge(Duration.ZERO).mustRevalidate();

    /** A picture never changes. The limit is for blocked products, whose pictures should not stay forever. */
    private static final CacheControl PICTURE_CACHE =
            CacheControl.maxAge(Duration.ofDays(7)).cachePublic().immutable();

    private final BrowseCatalogUseCase catalog;
    private final RecommendProductsUseCase recommendations;

    public PublicCatalogController(BrowseCatalogUseCase catalog, RecommendProductsUseCase recommendations) {
        this.catalog = catalog;
        this.recommendations = recommendations;
    }

    @GetMapping("/api/v1/categories")
    public ResponseEntity<List<CategoryResponse>> listCategories() {
        return ok(catalog.listCategories().stream().map(CategoryResponse::from).toList());
    }

    @GetMapping("/api/v1/products")
    public ResponseEntity<PageResponse<ProductCardResponse>> searchProducts(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) UUID shopId,
            @RequestParam(required = false) @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal minPrice,
            @RequestParam(required = false) @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal maxPrice,
            @RequestParam(defaultValue = "false") boolean mall,
            @RequestParam(defaultValue = "false") boolean flash,
            @RequestParam(required = false) ProductSearch.Sort sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        ProductSearch.Page result = catalog.search(new ProductSearch.Criteria(
                true,
                null,
                null,
                q,
                category,
                shopId,
                null,
                new ProductSearch.PriceRange(minPrice, maxPrice),
                mall,
                flash,
                sort,
                page,
                size));
        return ok(PageResponse.from(result, ProductCardResponse::from));
    }

    /** While somebody types into the search field. */
    @GetMapping("/api/v1/products/suggestions")
    public ResponseEntity<SuggestionsResponse> suggest(@RequestParam @NotBlank @Size(max = 100) String q) {
        return ok(SuggestionsResponse.from(catalog.suggest(q)));
    }

    /** The web server turns this into sitemap.xml. A product slug ends in an id, so none is called "sitemap". */
    @GetMapping("/api/v1/products/sitemap")
    public ResponseEntity<Sitemap> getSitemap() {
        return ok(catalog.getSitemap());
    }

    /** Those that this browser has seen before. It sends the ids, and nobody remembers them here. */
    @GetMapping("/api/v1/products/cards")
    public ResponseEntity<List<ProductCardResponse>> getCards(@RequestParam @NotEmpty @Size(max = 12) List<UUID> ids) {
        return ok(recommendations.offeredOf(ids).stream()
                .map(ProductCardResponse::from)
                .toList());
    }

    @GetMapping("/api/v1/products/{idOrSlug}")
    public ResponseEntity<ProductDetailResponse> getProduct(@PathVariable String idOrSlug) {
        return ok(ProductDetailResponse.from(catalog.getProduct(idOrSlug)));
    }

    /** What customers of this product also bought, and others like it. */
    @GetMapping("/api/v1/products/{id}/recommendations")
    public ResponseEntity<List<ProductCardResponse>> recommend(@PathVariable UUID id) {
        return ok(recommendations.similarTo(id).stream()
                .map(ProductCardResponse::from)
                .toList());
    }

    /** {@code size=small} is for lists. */
    @GetMapping(ManageSellerCatalogUseCase.PICTURE_PATH + "{id}")
    public ResponseEntity<byte[]> getPicture(@PathVariable UUID id, @RequestParam(required = false) String size) {
        PictureFile picture = catalog.getPicture(id, "small".equals(size));
        return ResponseEntity.ok()
                .cacheControl(PICTURE_CACHE)
                .contentType(MediaType.parseMediaType(picture.contentType()))
                .body(picture.content());
    }

    @GetMapping("/api/v1/shops/{id}")
    public ResponseEntity<ShopResponse> getShop(@PathVariable UUID id) {
        return ok(ShopResponse.from(catalog.getShop(id)));
    }

    private static <T> ResponseEntity<T> ok(T body) {
        return ResponseEntity.ok().cacheControl(REVALIDATE).body(body);
    }
}
