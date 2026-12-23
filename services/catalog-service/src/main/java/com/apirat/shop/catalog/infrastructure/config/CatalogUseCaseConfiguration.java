package com.apirat.shop.catalog.infrastructure.config;

import com.apirat.shop.catalog.application.port.CategoryRepository;
import com.apirat.shop.catalog.application.port.MallApplicationRepository;
import com.apirat.shop.catalog.application.port.ProductPictures;
import com.apirat.shop.catalog.application.port.ProductRepository;
import com.apirat.shop.catalog.application.port.ProductSearch;
import com.apirat.shop.catalog.application.port.ReviewRepository;
import com.apirat.shop.catalog.application.port.ShopRepository;
import com.apirat.shop.catalog.application.port.SitemapReader;
import com.apirat.shop.catalog.application.port.WishlistRepository;
import com.apirat.shop.catalog.application.usecase.BrowseCatalogUseCase;
import com.apirat.shop.catalog.application.usecase.ManageCategoriesUseCase;
import com.apirat.shop.catalog.application.usecase.ManageMallUseCase;
import com.apirat.shop.catalog.application.usecase.ManageSellerCatalogUseCase;
import com.apirat.shop.catalog.application.usecase.ManageWishlistUseCase;
import com.apirat.shop.catalog.application.usecase.ModerateProductUseCase;
import com.apirat.shop.catalog.application.usecase.ReplicateSellerUseCase;
import com.apirat.shop.catalog.application.usecase.ReplicateStockUseCase;
import com.apirat.shop.catalog.application.usecase.ReviewProductUseCase;
import com.apirat.shop.support.port.AdminActionLog;
import com.apirat.shop.support.port.EventOutbox;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class CatalogUseCaseConfiguration {

    @Bean
    public BrowseCatalogUseCase browseCatalogUseCase(
            ProductSearch productSearch,
            ProductRepository products,
            ProductPictures pictures,
            ShopRepository shops,
            CategoryRepository categories,
            ReviewRepository reviews,
            SitemapReader sitemap,
            Clock clock
    ) {
        return new BrowseCatalogUseCase(
                productSearch, products, pictures, shops, categories, reviews, sitemap, clock);
    }

    @Bean
    public ReviewProductUseCase reviewProductUseCase(
            ReviewRepository reviews,
            BrowseCatalogUseCase catalog,
            ProcessedEvents processedEvents,
            AdminActionLog actions,
            TransactionRunner transactions,
            Clock clock
    ) {
        return new ReviewProductUseCase(reviews, catalog, processedEvents, actions, transactions, clock);
    }

    @Bean
    public ManageSellerCatalogUseCase manageSellerCatalogUseCase(
            ShopRepository shops,
            ProductRepository products,
            ProductPictures pictures,
            ProductSearch productSearch,
            CategoryRepository categories,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock
    ) {
        return new ManageSellerCatalogUseCase(
                shops, products, pictures, productSearch, categories, outbox, transactions, clock);
    }

    @Bean
    public ModerateProductUseCase moderateProductUseCase(
            ProductRepository products,
            ProductSearch productSearch,
            AdminActionLog actions,
            TransactionRunner transactions,
            Clock clock
    ) {
        return new ModerateProductUseCase(products, productSearch, actions, transactions, clock);
    }

    @Bean
    public ManageCategoriesUseCase manageCategoriesUseCase(
            CategoryRepository categories,
            AdminActionLog actions,
            TransactionRunner transactions,
            Clock clock
    ) {
        return new ManageCategoriesUseCase(categories, actions, transactions, clock);
    }

    @Bean
    public ManageWishlistUseCase manageWishlistUseCase(
            WishlistRepository wishlist,
            ProductSearch productSearch,
            BrowseCatalogUseCase catalog,
            Clock clock
    ) {
        return new ManageWishlistUseCase(wishlist, productSearch, catalog, clock);
    }

    @Bean
    public ManageMallUseCase manageMallUseCase(
            MallApplicationRepository applications,
            ShopRepository shops,
            AdminActionLog actions,
            TransactionRunner transactions,
            Clock clock
    ) {
        return new ManageMallUseCase(applications, shops, actions, transactions, clock);
    }

    @Bean
    public ReplicateSellerUseCase replicateSellerUseCase(
            ShopRepository shops,
            ProcessedEvents processedEvents,
            TransactionRunner transactions,
            Clock clock
    ) {
        return new ReplicateSellerUseCase(shops, processedEvents, transactions, clock);
    }

    @Bean
    public ReplicateStockUseCase replicateStockUseCase(
            ProductRepository products,
            ProcessedEvents processedEvents,
            TransactionRunner transactions,
            Clock clock
    ) {
        return new ReplicateStockUseCase(products, processedEvents, transactions, clock);
    }
}
