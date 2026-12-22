package com.apirat.shop.catalog.presentation;

import com.apirat.shop.catalog.application.port.ProductSearch;
import com.apirat.shop.catalog.application.usecase.BrowseCatalogUseCase;
import com.apirat.shop.catalog.application.usecase.ManageSellerCatalogUseCase;
import com.apirat.shop.catalog.domain.model.PictureFile;
import com.apirat.shop.catalog.presentation.CatalogResponses.CategoryResponse;
import com.apirat.shop.catalog.presentation.CatalogResponses.PageResponse;
import com.apirat.shop.catalog.presentation.CatalogResponses.ProductCardResponse;
import com.apirat.shop.catalog.presentation.CatalogResponses.ProductDetailResponse;
import com.apirat.shop.catalog.presentation.CatalogResponses.ShopResponse;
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
    private static final CacheControl REVALIDATE = CacheControl.maxAge(Duration.ZERO).mustRevalidate();

    /** A picture never changes. The limit is for blocked products, whose pictures should not stay forever. */
    private static final CacheControl PICTURE_CACHE = CacheControl.maxAge(Duration.ofDays(7)).cachePublic().immutable();

    private final BrowseCatalogUseCase catalog;

    public PublicCatalogController(BrowseCatalogUseCase catalog) {
        this.catalog = catalog;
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
            @RequestParam(defaultValue = "NEWEST") ProductSearch.Sort sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        ProductSearch.Page result = catalog.search(
                new ProductSearch.Criteria(true, q, category, shopId, null, sort, page, size));
        return ok(PageResponse.from(result, ProductCardResponse::from));
    }

    @GetMapping("/api/v1/products/{idOrSlug}")
    public ResponseEntity<ProductDetailResponse> getProduct(@PathVariable String idOrSlug) {
        return ok(ProductDetailResponse.from(catalog.getProduct(idOrSlug)));
    }

    @GetMapping(ManageSellerCatalogUseCase.PICTURE_PATH + "{id}")
    public ResponseEntity<byte[]> getPicture(@PathVariable UUID id) {
        PictureFile picture = catalog.getPicture(id);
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
