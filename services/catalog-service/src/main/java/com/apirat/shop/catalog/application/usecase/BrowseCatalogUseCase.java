package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.CategoryRepository;
import com.apirat.shop.catalog.application.port.PictureStorage;
import com.apirat.shop.catalog.application.port.ProductPictures;
import com.apirat.shop.catalog.application.port.ProductRepository;
import com.apirat.shop.catalog.application.port.ProductSearch;
import com.apirat.shop.catalog.application.port.ReviewRepository;
import com.apirat.shop.catalog.application.port.ShopRepository;
import com.apirat.shop.catalog.application.port.SitemapReader;
import com.apirat.shop.catalog.domain.exception.ResourceNotFoundException;
import com.apirat.shop.catalog.domain.model.Category;
import com.apirat.shop.catalog.domain.model.OptionGroup;
import com.apirat.shop.catalog.domain.model.PictureFile;
import com.apirat.shop.catalog.domain.model.Product;
import com.apirat.shop.catalog.domain.model.Rating;
import com.apirat.shop.catalog.domain.model.Shop;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Public storefront reads. Hidden and blocked products and everything of a blocked seller look like they do not exist.
 */
public class BrowseCatalogUseCase {

    private static final Pattern UUID_FORMAT = Pattern.compile("^[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}$");

    /** One sitemap may list 50,000 addresses. */
    private static final int MAX_SITEMAP_PRODUCTS = 40_000;

    private static final int MAX_SITEMAP_SHOPS = 9_000;

    private static final int MAX_SUGGESTED_PRODUCTS = 6;
    private static final int MAX_OTHER_SUGGESTIONS = 3;

    private final ProductSearch productSearch;
    private final ProductRepository products;
    private final ProductPictures pictures;
    private final PictureStorage storage;
    private final ShopRepository shops;
    private final CategoryRepository categories;
    private final ReviewRepository reviews;
    private final SitemapReader sitemap;
    private final Clock clock;

    public BrowseCatalogUseCase(
            ProductSearch productSearch,
            ProductRepository products,
            ProductPictures pictures,
            PictureStorage storage,
            ShopRepository shops,
            CategoryRepository categories,
            ReviewRepository reviews,
            SitemapReader sitemap,
            Clock clock) {
        this.productSearch = productSearch;
        this.products = products;
        this.pictures = pictures;
        this.storage = storage;
        this.shops = shops;
        this.categories = categories;
        this.reviews = reviews;
        this.sitemap = sitemap;
        this.clock = clock;
    }

    /** {@code parentCategory} is null for a main category. {@code readAt} decides which prices count. */
    public record ProductDetail(
            Product product, Shop shop, Category category, Category parentCategory, Rating rating, Instant readAt) {}

    public record Suggestions(
            List<ProductSearch.Summary> products, List<Category> categories, List<ProductSearch.ShopName> shops) {}

    public List<Category> listCategories() {
        return categories.findAll();
    }

    public ProductSearch.Page search(ProductSearch.Criteria criteria) {
        return productSearch.search(criteria);
    }

    /** To narrow down what a search finds. */
    public List<OptionGroup> listOptions(ProductSearch.Criteria criteria) {
        return productSearch.findOptions(criteria);
    }

    /** For somebody who is still typing. */
    public Suggestions suggest(String text) {
        String typed = text.strip();
        List<Category> matching = categories.findAll().stream()
                .filter(category -> category.name().toLowerCase(Locale.ROOT).contains(typed.toLowerCase(Locale.ROOT)))
                .limit(MAX_OTHER_SUGGESTIONS)
                .toList();
        return new Suggestions(
                productSearch
                        .search(new ProductSearch.Criteria(
                                true,
                                null,
                                null,
                                typed,
                                null,
                                null,
                                null,
                                ProductSearch.Filters.NONE,
                                null,
                                0,
                                MAX_SUGGESTED_PRODUCTS))
                        .items(),
                matching,
                productSearch.findShops(typed, MAX_OTHER_SUGGESTIONS));
    }

    public SitemapReader.Sitemap getSitemap() {
        return sitemap.read(MAX_SITEMAP_PRODUCTS, MAX_SITEMAP_SHOPS);
    }

    public ProductDetail getProduct(String idOrSlug) {
        Optional<Product> found = UUID_FORMAT.matcher(idOrSlug).matches()
                ? products.findById(UUID.fromString(idOrSlug))
                : products.findBySlug(idOrSlug);
        Product product =
                found.filter(Product::offered).orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        Shop shop = shops.findById(product.shopId())
                .filter(candidate -> !candidate.sellerBlocked())
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        Category category = categories.findById(product.categoryId()).orElseThrow();
        Category parent = Optional.ofNullable(category.parentId())
                .flatMap(categories::findById)
                .orElse(null);
        return new ProductDetail(product, shop, category, parent, reviews.findRating(product.id()), Instant.now(clock));
    }

    public PictureFile getPicture(UUID id, boolean small) {
        return pictures.findVisible(id)
                .flatMap(picture -> storage.read(id, small && picture.hasSmall()))
                .orElseThrow(() -> new ResourceNotFoundException("Picture not found"));
    }

    public Shop getShop(UUID id) {
        return shops.findById(id)
                .filter(shop -> !shop.sellerBlocked())
                .orElseThrow(() -> new ResourceNotFoundException("Shop not found"));
    }
}
