package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.PictureStorage;
import com.apirat.shop.catalog.application.port.ProductSearch;
import com.apirat.shop.catalog.application.port.ShopFrontRepository;
import com.apirat.shop.catalog.application.port.ShopFrontRepository.NamedProduct;
import com.apirat.shop.catalog.application.port.ShopFrontRepository.VisibleGroup;
import com.apirat.shop.catalog.domain.exception.BusinessConflictException;
import com.apirat.shop.catalog.domain.exception.ResourceNotFoundException;
import com.apirat.shop.catalog.domain.model.PictureFile;
import com.apirat.shop.catalog.domain.model.ShopFront;
import com.apirat.shop.catalog.domain.model.ShopFront.Group;
import com.apirat.shop.catalog.domain.model.StoredPicture;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Stream;

/** How a shop looks to its customers, and the answers it keeps for its chats. */
public class ManageShopFrontUseCase {

    private final ShopFrontRepository fronts;
    private final BrowseCatalogUseCase catalog;
    private final ManageSellerCatalogUseCase sellerCatalog;
    private final ProductSearch productSearch;
    private final PictureStorage storage;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ManageShopFrontUseCase(
            ShopFrontRepository fronts,
            BrowseCatalogUseCase catalog,
            ManageSellerCatalogUseCase sellerCatalog,
            ProductSearch productSearch,
            PictureStorage storage,
            TransactionRunner transactions,
            Clock clock) {
        this.fronts = fronts;
        this.catalog = catalog;
        this.sellerCatalog = sellerCatalog;
        this.productSearch = productSearch;
        this.storage = storage;
        this.transactions = transactions;
        this.clock = clock;
    }

    /** What customers see: only products and groups with something to buy. */
    public record PublicFront(UUID coverPictureId, List<ProductSearch.Summary> featured, List<VisibleGroup> groups) {}

    /** What the seller works on, with the names of all products in it. */
    public record EditedFront(ShopFront front, List<NamedProduct> products) {}

    public PublicFront show(UUID shopId) {
        catalog.getShop(shopId);
        ShopFront front = fronts.find(shopId);
        return new PublicFront(
                front.coverPictureId(),
                productSearch.findOffered(front.featuredProductIds()),
                fronts.findVisibleGroups(shopId));
    }

    public EditedFront get(String sellerSub) {
        UUID shopId = sellerCatalog.getShop(sellerSub).id();
        ShopFront front = fronts.find(shopId);
        List<UUID> productIds = Stream.concat(
                        front.featuredProductIds().stream(),
                        front.groups().stream().flatMap(group -> group.productIds().stream()))
                .distinct()
                .toList();
        return new EditedFront(front, fronts.findNames(shopId, productIds));
    }

    /** Returns the address of the new picture. */
    public String replaceCover(String sellerSub, byte[] content) {
        PictureFile file = PictureFile.check(content);
        UUID shopId = sellerCatalog.requireActiveShop(sellerSub).id();
        StoredPicture picture = storage.save(file, true);
        return transactions.inTransaction(() -> {
            fronts.setCover(shopId, picture, Instant.now(clock));
            return ManageSellerCatalogUseCase.PICTURE_PATH + picture.id();
        });
    }

    public void removeCover(String sellerSub) {
        UUID shopId = sellerCatalog.requireActiveShop(sellerSub).id();
        transactions.inTransaction(() -> {
            fronts.setCover(shopId, null, Instant.now(clock));
            return null;
        });
    }

    /** Both in the order in which customers see them. */
    public void arrange(String sellerSub, List<UUID> featuredProductIds, List<Group> groups) {
        UUID shopId = sellerCatalog.requireActiveShop(sellerSub).id();
        if (groups.stream()
                        .map(group -> group.name().toLowerCase(Locale.ROOT))
                        .distinct()
                        .count()
                != groups.size()) {
            throw new BusinessConflictException("group-duplicate", "Two groups have the same name");
        }
        List<UUID> all = Stream.concat(
                        featuredProductIds.stream(), groups.stream().flatMap(group -> group.productIds().stream()))
                .distinct()
                .toList();
        if (fronts.findOwned(shopId, all).size() != all.size()) {
            throw new ResourceNotFoundException("Product not found");
        }
        transactions.inTransaction(() -> {
            fronts.setFeatured(shopId, featuredProductIds.stream().distinct().toList());
            fronts.setGroups(shopId, groups);
            return null;
        });
    }

    public List<String> listQuickReplies(String sellerSub) {
        return fronts.findQuickReplies(sellerCatalog.getShop(sellerSub).id());
    }

    public void saveQuickReplies(String sellerSub, List<String> texts) {
        fronts.setQuickReplies(
                sellerCatalog.requireActiveShop(sellerSub).id(),
                texts.stream().map(String::strip).distinct().toList());
    }
}
