package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.CategoryRepository;
import com.apirat.shop.catalog.application.port.PictureStorage;
import com.apirat.shop.catalog.application.port.ProductPictures;
import com.apirat.shop.catalog.application.port.ProductRepository;
import com.apirat.shop.catalog.application.port.ProductRepository.Published;
import com.apirat.shop.catalog.application.port.ProductSearch;
import com.apirat.shop.catalog.application.port.ShopRepository;
import com.apirat.shop.catalog.domain.exception.BusinessConflictException;
import com.apirat.shop.catalog.domain.exception.InvalidProductException;
import com.apirat.shop.catalog.domain.exception.ResourceNotFoundException;
import com.apirat.shop.catalog.domain.exception.SellerBlockedException;
import com.apirat.shop.catalog.domain.model.Holiday;
import com.apirat.shop.catalog.domain.model.PictureFile;
import com.apirat.shop.catalog.domain.model.Preorder;
import com.apirat.shop.catalog.domain.model.Product;
import com.apirat.shop.catalog.domain.model.ProductDraft;
import com.apirat.shop.catalog.domain.model.ProductVariant;
import com.apirat.shop.catalog.domain.model.ShippingOption;
import com.apirat.shop.catalog.domain.model.Shop;
import com.apirat.shop.catalog.domain.model.StoredPicture;
import com.apirat.shop.contracts.events.ProductNewsEvent.Kind;
import com.apirat.shop.contracts.events.VariantCreatedEvent;
import com.apirat.shop.support.port.EventOutbox;
import com.apirat.shop.support.port.TransactionRunner;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Seller operations. The shop is always derived from the caller's identity, and another shop's
 * product is reported as not found.
 */
public class ManageSellerCatalogUseCase {

    /** Public address of an uploaded picture, followed by its id. */
    public static final String PICTURE_PATH = "/api/v1/products/pictures/";

    private static final Duration LATEST_PUBLISHING = Duration.ofDays(180);

    private final ShopRepository shops;
    private final ProductRepository products;
    private final ProductPictures pictures;
    private final PictureStorage storage;
    private final ProductSearch productSearch;
    private final CategoryRepository categories;
    private final ProductNews news;
    private final EventOutbox outbox;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ManageSellerCatalogUseCase(
            ShopRepository shops,
            ProductRepository products,
            ProductPictures pictures,
            PictureStorage storage,
            ProductSearch productSearch,
            CategoryRepository categories,
            ProductNews news,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock) {
        this.shops = shops;
        this.products = products;
        this.pictures = pictures;
        this.storage = storage;
        this.productSearch = productSearch;
        this.categories = categories;
        this.news = news;
        this.outbox = outbox;
        this.transactions = transactions;
        this.clock = clock;
    }

    public Shop getShop(String sellerSub) {
        return shops.findByOwner(sellerSub)
                .orElseThrow(() -> new ResourceNotFoundException("You do not have a shop yet"));
    }

    /** Blocked sellers can read, but not change anything. */
    Shop requireActiveShop(String sellerSub) {
        Shop shop = getShop(sellerSub);
        if (shop.sellerBlocked()) {
            throw new SellerBlockedException();
        }
        return shop;
    }

    public Shop updateShipping(String sellerSub, List<ShippingOption> options, BigDecimal freeFrom) {
        if (options.stream().map(ShippingOption::carrier).distinct().count() != options.size()) {
            throw new BusinessConflictException("carrier-duplicate", "A carrier can be offered only once");
        }
        return shops.updateShipping(requireActiveShop(sellerSub).id(), options, freeFrom, Instant.now(clock));
    }

    /**
     * A shop in Apirat Mall keeps the name it was approved with: the badge vouches for that name. Orders keep the
     * name of the day they were placed.
     */
    public Shop updateProfile(String sellerSub, String name, String description) {
        Shop shop = requireActiveShop(sellerSub);
        if (shop.mall() && !shop.name().equals(name)) {
            throw new BusinessConflictException("mall-name-fixed", "A shop in Apirat Mall cannot change its name");
        }
        return shops.updateProfile(shop.id(), name, description, Instant.now(clock));
    }

    /** Orders that are paid already still have to be sent in time. */
    public Shop planHoliday(String sellerSub, Holiday holiday) {
        LocalDate today = LocalDate.now(clock.withZone(Holiday.ZONE));
        if (!holiday.opensOn().isAfter(holiday.closedFrom())
                || !holiday.opensOn().isAfter(today)
                || holiday.closedFrom().plusDays(Holiday.MAX_DAYS).isBefore(holiday.opensOn())) {
            throw new BusinessConflictException(
                    "holiday-invalid",
                    "The shop has to open again after it closes, and within %d days".formatted(Holiday.MAX_DAYS));
        }
        return shops.updateHoliday(requireActiveShop(sellerSub).id(), holiday, Instant.now(clock));
    }

    /** Also opens a shop that is closed right now. */
    public Shop cancelHoliday(String sellerSub) {
        return shops.updateHoliday(requireActiveShop(sellerSub).id(), null, Instant.now(clock));
    }

    public ProductSearch.Page listProducts(String sellerSub, String text, int page, int size) {
        return shops.findByOwner(sellerSub)
                .map(shop -> productSearch.search(criteria(shop.id(), text, page, size)))
                .orElseGet(() -> ProductSearch.Page.empty(criteria(null, text, page, size)));
    }

    public Product getProduct(String sellerSub, UUID productId) {
        return requireOwnedProduct(getShop(sellerSub), productId);
    }

    /** A page of whole products, to work on several of them at once. */
    public ProductPage listWholeProducts(String sellerSub, String text, int page, int size) {
        ProductSearch.Page found = listProducts(sellerSub, text, page, size);
        List<Product> whole = found.items().stream()
                .flatMap(item -> products.findById(item.id()).stream())
                .toList();
        return new ProductPage(whole, found.page(), found.size(), found.totalItems());
    }

    public record ProductPage(List<Product> items, int page, int size, long totalItems) {}

    public List<Product> listAllProducts(String sellerSub) {
        return products.findByShop(getShop(sellerSub).id());
    }

    public enum Outcome {
        CREATED,
        UPDATED,
        UNCHANGED
    }

    /**
     * Saves one product of a file. Without an id it is the one that already has the SKU of the first variant, so sending
     * a file again creates nothing twice. {@code openingStock}, by SKU, only counts for new variants.
     */
    public Outcome importProduct(
            String sellerSub, UUID productId, ProductDraft draft, Map<String, Integer> openingStock) {
        return transactions.inTransaction(() -> {
            UUID shopId = requireActiveShop(sellerSub).id();
            UUID id = productId != null
                    ? productId
                    : products.findIdBySku(shopId, draft.variants().getFirst().sku())
                            .orElse(null);
            if (id == null) {
                createProduct(sellerSub, draft, false, openingStock);
                return Outcome.CREATED;
            }
            Product current = getProduct(sellerSub, id);
            if (current.revise(draft, current.updatedAt()).saysTheSameAs(current)) {
                return Outcome.UNCHANGED;
            }
            updateProduct(sellerSub, id, current.version(), draft, openingStock);
            return Outcome.UPDATED;
        });
    }

    /** {@code asDraft}: customers see it only after {@link #show} or {@link #hide} with a time. */
    public Product createProduct(String sellerSub, ProductDraft draft, boolean asDraft) {
        return createProduct(sellerSub, draft, asDraft, Map.of());
    }

    private Product createProduct(
            String sellerSub, ProductDraft draft, boolean asDraft, Map<String, Integer> openingStock) {
        return transactions.inTransaction(() -> {
            Shop shop = requireActiveShop(sellerSub);
            requireCategory(draft.categoryId());
            Preorder.check(draft.preorderShipsOn(), null, LocalDate.now(clock.withZone(Holiday.ZONE)));
            Instant now = Instant.now(clock);
            Product product = Product.create(shop.id(), draft, asDraft, now);
            products.insert(product);
            publishNewVariants(shop, product, product.variants(), openingStock, now);
            news.tellFollowers(product, Kind.NEW_PRODUCT, now);
            return product;
        });
    }

    public Product updateProduct(String sellerSub, UUID productId, long expectedVersion, ProductDraft draft) {
        return updateProduct(sellerSub, productId, expectedVersion, draft, Map.of());
    }

    private Product updateProduct(
            String sellerSub,
            UUID productId,
            long expectedVersion,
            ProductDraft draft,
            Map<String, Integer> openingStock) {
        return transactions.inTransaction(() -> {
            Shop shop = requireActiveShop(sellerSub);
            Product current = requireOwnedProduct(shop, productId);
            requireCategory(draft.categoryId());
            Preorder.check(
                    draft.preorderShipsOn(), current.preorderShipsOn(), LocalDate.now(clock.withZone(Holiday.ZONE)));
            Instant now = Instant.now(clock);
            Product revised = current.revise(draft, now);
            if (current.version() != expectedVersion || !products.update(revised)) {
                throw productChanged();
            }
            publishNewVariants(shop, revised, revised.variantsAddedSince(current), openingStock, now);
            if (revised.lowestPriceAt(now).compareTo(current.lowestPriceAt(now)) < 0) {
                news.tellWishlists(productId, Kind.PRICE_DROPPED, now);
                if (!current.onSaleAt(now)) {
                    news.tellOfFlashSale(productId, now);
                }
            }
            return revised;
        });
    }

    /** Changes only regular prices, by variant id. */
    public Product changePrices(String sellerSub, UUID productId, long expectedVersion, Map<UUID, BigDecimal> prices) {
        Product current = getProduct(sellerSub, productId);
        if (!current.variants().stream().map(ProductVariant::id).toList().containsAll(prices.keySet())) {
            throw productChanged();
        }
        return updateProduct(sellerSub, productId, expectedVersion, current.withPrices(prices));
    }

    private static BusinessConflictException productChanged() {
        return new BusinessConflictException(
                "product-changed", "Product was changed by someone else. Reload and try again.");
    }

    /**
     * Hidden products cannot be found or bought. Orders that exist already go on. With {@code publishAt} it comes on sale
     * by itself then; null forgets an earlier time.
     */
    public void hide(String sellerSub, UUID productId, Instant publishAt) {
        Product product = requireOwnedProduct(requireActiveShop(sellerSub), productId);
        Instant now = Instant.now(clock);
        if (publishAt != null) {
            if (!publishAt.isAfter(now) || publishAt.isAfter(now.plus(LATEST_PUBLISHING))) {
                throw new InvalidProductException(
                        "publish-time-invalid",
                        "The time must be within the next %d days".formatted(LATEST_PUBLISHING.toDays()));
            }
            product.requireComplete();
        }
        products.hide(productId, publishAt, now);
    }

    public void show(String sellerSub, UUID productId) {
        requireOwnedProduct(requireActiveShop(sellerSub), productId).requireComplete();
        transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            if (products.publish(productId, now)) {
                tellOfNewProduct(productId, now);
            }
            return null;
        });
    }

    /** Shows the products whose time has come. Returns how many. */
    public int publishDue() {
        return transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            List<Published> published = products.publishDue(now);
            published.stream()
                    .filter(Published::wasDraft)
                    .forEach(product -> tellOfNewProduct(product.productId(), now));
            return published.size();
        });
    }

    private void tellOfNewProduct(UUID productId, Instant now) {
        products.findById(productId).ifPresent(product -> news.tellFollowers(product, Kind.NEW_PRODUCT, now));
    }

    /** Returns the address of the new picture. */
    public String replacePicture(String sellerSub, UUID productId, byte[] content) {
        PictureFile file = PictureFile.check(content);
        requireOwnedProduct(requireActiveShop(sellerSub), productId);
        StoredPicture picture = storage.save(file, true);
        return transactions.inTransaction(() -> {
            requireOwnedProduct(requireActiveShop(sellerSub), productId);
            String url = PICTURE_PATH + picture.id();
            pictures.replace(productId, picture, url, Instant.now(clock));
            return url;
        });
    }

    public void removePicture(String sellerSub, UUID productId) {
        requireOwnedProduct(requireActiveShop(sellerSub), productId);
        pictures.remove(productId, Instant.now(clock));
    }

    /** For a value of the first option group. Returns the address of the new picture. */
    public String replaceOptionPicture(String sellerSub, UUID productId, String optionValue, byte[] content) {
        PictureFile file = PictureFile.check(content);
        requireOptionValue(sellerSub, productId, optionValue);
        StoredPicture picture = storage.save(file, true);
        return transactions.inTransaction(() -> {
            requireOptionValue(sellerSub, productId, optionValue);
            String url = PICTURE_PATH + picture.id();
            pictures.replaceForOption(productId, optionValue, picture, url, Instant.now(clock));
            return url;
        });
    }

    public void removeOptionPicture(String sellerSub, UUID productId, String optionValue) {
        transactions.inTransaction(() -> {
            requireOwnedProduct(requireActiveShop(sellerSub), productId);
            pictures.removeForOption(productId, optionValue, Instant.now(clock));
            return null;
        });
    }

    /** Adds a picture after the others. Returns its address. */
    public String addPicture(String sellerSub, UUID productId, byte[] content) {
        PictureFile file = PictureFile.check(content);
        requireOwnedProduct(requireActiveShop(sellerSub), productId);
        StoredPicture picture = storage.save(file, true);
        return transactions.inTransaction(() -> {
            requireOwnedProduct(requireActiveShop(sellerSub), productId);
            if (!pictures.addToGallery(productId, picture, Product.MAX_MORE_PICTURES, Instant.now(clock))) {
                throw new BusinessConflictException(
                        "pictures-full",
                        "A product can have at most %d more pictures".formatted(Product.MAX_MORE_PICTURES));
            }
            return PICTURE_PATH + picture.id();
        });
    }

    public void removeAddedPicture(String sellerSub, UUID productId, UUID pictureId) {
        transactions.inTransaction(() -> {
            requireOwnedProduct(requireActiveShop(sellerSub), productId);
            if (!pictures.removeFromGallery(productId, pictureId, Instant.now(clock))) {
                throw new ResourceNotFoundException("Picture not found");
            }
            return null;
        });
    }

    public void deleteProduct(String sellerSub, UUID productId) {
        requireOwnedProduct(requireActiveShop(sellerSub), productId);
        products.softDelete(productId, Instant.now(clock));
    }

    private void publishNewVariants(
            Shop shop, Product product, List<ProductVariant> variants, Map<String, Integer> openingStock, Instant now) {
        for (ProductVariant variant : variants) {
            outbox.append(
                    VariantCreatedEvent.TOPIC,
                    "product-variant",
                    variant.id().toString(),
                    now,
                    new VariantCreatedEvent(
                            variant.id(),
                            product.id(),
                            shop.id(),
                            shop.ownerKeycloakSub(),
                            variant.sku(),
                            openingStock.get(variant.sku()),
                            now));
        }
    }

    private void requireOptionValue(String sellerSub, UUID productId, String optionValue) {
        if (!requireOwnedProduct(requireActiveShop(sellerSub), productId)
                .picturedValues()
                .contains(optionValue)) {
            throw new ResourceNotFoundException("Option value not found");
        }
    }

    void requireOwnProduct(String sellerSub, UUID productId) {
        requireOwnedProduct(requireActiveShop(sellerSub), productId);
    }

    private Product requireOwnedProduct(Shop shop, UUID productId) {
        return products.findById(productId)
                .filter(product -> product.shopId().equals(shop.id()))
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
    }

    private void requireCategory(UUID categoryId) {
        if (categories.findById(categoryId).isEmpty()) {
            throw new InvalidProductException("category-missing", "Category does not exist");
        }
    }

    private static ProductSearch.Criteria criteria(UUID shopId, String text, int page, int size) {
        return ProductSearch.Criteria.managed(text, shopId, null, page, size);
    }
}
