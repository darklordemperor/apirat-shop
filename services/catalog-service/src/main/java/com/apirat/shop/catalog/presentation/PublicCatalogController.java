package com.apirat.shop.catalog.presentation;

import com.apirat.shop.catalog.application.port.ProductSearch;
import com.apirat.shop.catalog.application.port.SitemapReader.Sitemap;
import com.apirat.shop.catalog.application.usecase.BrowseCatalogUseCase;
import com.apirat.shop.catalog.application.usecase.ManageSellerCatalogUseCase;
import com.apirat.shop.catalog.application.usecase.RecommendProductsUseCase;
import com.apirat.shop.catalog.domain.model.PictureFile;
import com.apirat.shop.catalog.presentation.CatalogResponses.CategoryResponse;
import com.apirat.shop.catalog.presentation.CatalogResponses.OptionGroupResponse;
import com.apirat.shop.catalog.presentation.CatalogResponses.PageResponse;
import com.apirat.shop.catalog.presentation.CatalogResponses.ProductCardResponse;
import com.apirat.shop.catalog.presentation.CatalogResponses.ProductDetailResponse;
import com.apirat.shop.catalog.presentation.CatalogResponses.ShopResponse;
import com.apirat.shop.catalog.presentation.CatalogResponses.SuggestionsResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springdoc.core.annotations.ParameterObject;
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
            @ParameterObject @Valid SearchRequest search,
            @RequestParam(required = false) ProductSearch.Sort sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ok(PageResponse.from(catalog.search(search.toCriteria(sort, page, size)), ProductCardResponse::from));
    }

    /** The sizes, colors and so on to narrow the same search with, the most common ones first. */
    @GetMapping("/api/v1/products/options")
    public ResponseEntity<List<OptionGroupResponse>> listOptions(@ParameterObject @Valid SearchRequest search) {
        return ok(catalog.listOptions(search.toCriteria(null, 0, 1)).stream()
                .map(OptionGroupResponse::from)
                .toList());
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

    /**
     * {@code category} is a slug, {@code group} the id of a group on the page of a shop.
     * {@code option} is the name of a group and a value, such as "Size:M", as often as needed:
     * any of the values of a group, but all of the groups.
     */
    public record SearchRequest(
            String q,
            String category,
            UUID shopId,
            UUID group,

            @PositiveOrZero @Digits(integer = 10, fraction = 2)
            BigDecimal minPrice,

            @PositiveOrZero @Digits(integer = 10, fraction = 2)
            BigDecimal maxPrice,

            Boolean mall,
            Boolean flash,
            Boolean ready,
            @Min(1) @Max(5) Integer minStars,

            @Size(max = 30) List<@Size(max = 101) @Pattern(regexp = "[^:]+:.+") String> option) {

        ProductSearch.Criteria toCriteria(ProductSearch.Sort sort, int page, int size) {
            List<ProductSearch.OptionChoice> options = option == null
                    ? List.of()
                    : option.stream()
                            .map(choice -> choice.split(":", 2))
                            .map(parts -> new ProductSearch.OptionChoice(parts[0].strip(), parts[1].strip()))
                            .toList();
            return new ProductSearch.Criteria(
                    true,
                    null,
                    null,
                    q,
                    category,
                    shopId,
                    null,
                    new ProductSearch.Filters(
                            new ProductSearch.PriceRange(minPrice, maxPrice),
                            Boolean.TRUE.equals(mall),
                            Boolean.TRUE.equals(flash),
                            Boolean.TRUE.equals(ready),
                            minStars,
                            group,
                            options),
                    sort,
                    page,
                    size);
        }
    }

    private static <T> ResponseEntity<T> ok(T body) {
        return ResponseEntity.ok().cacheControl(REVALIDATE).body(body);
    }
}
