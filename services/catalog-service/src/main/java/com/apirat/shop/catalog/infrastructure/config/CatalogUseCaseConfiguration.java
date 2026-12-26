package com.apirat.shop.catalog.infrastructure.config;

import com.apirat.shop.catalog.application.port.CategoryRepository;
import com.apirat.shop.catalog.application.port.ChatReportRepository;
import com.apirat.shop.catalog.application.port.ContentReportRepository;
import com.apirat.shop.catalog.application.port.ConversationRepository;
import com.apirat.shop.catalog.application.port.MallApplicationRepository;
import com.apirat.shop.catalog.application.port.PictureStorage;
import com.apirat.shop.catalog.application.port.PlatformCounts;
import com.apirat.shop.catalog.application.port.ProductPictures;
import com.apirat.shop.catalog.application.port.ProductRepository;
import com.apirat.shop.catalog.application.port.ProductSearch;
import com.apirat.shop.catalog.application.port.ProductViewCounter;
import com.apirat.shop.catalog.application.port.QuestionRepository;
import com.apirat.shop.catalog.application.port.RecommendationReader;
import com.apirat.shop.catalog.application.port.ReviewRepository;
import com.apirat.shop.catalog.application.port.SearchTerms;
import com.apirat.shop.catalog.application.port.ShopFollowerRepository;
import com.apirat.shop.catalog.application.port.ShopFrontRepository;
import com.apirat.shop.catalog.application.port.ShopRepository;
import com.apirat.shop.catalog.application.port.SitemapReader;
import com.apirat.shop.catalog.application.port.WishlistRepository;
import com.apirat.shop.catalog.application.usecase.ApplySalesUseCase;
import com.apirat.shop.catalog.application.usecase.BrowseCatalogUseCase;
import com.apirat.shop.catalog.application.usecase.ChatUseCase;
import com.apirat.shop.catalog.application.usecase.CountProductViewsUseCase;
import com.apirat.shop.catalog.application.usecase.FollowShopsUseCase;
import com.apirat.shop.catalog.application.usecase.ManageCategoriesUseCase;
import com.apirat.shop.catalog.application.usecase.ManageMallUseCase;
import com.apirat.shop.catalog.application.usecase.ManageSellerCatalogUseCase;
import com.apirat.shop.catalog.application.usecase.ManageShopFrontUseCase;
import com.apirat.shop.catalog.application.usecase.ManageWishlistUseCase;
import com.apirat.shop.catalog.application.usecase.ModerateProductUseCase;
import com.apirat.shop.catalog.application.usecase.PlatformOverviewUseCase;
import com.apirat.shop.catalog.application.usecase.PopularSearchesUseCase;
import com.apirat.shop.catalog.application.usecase.ProductNews;
import com.apirat.shop.catalog.application.usecase.ProductQuestionsUseCase;
import com.apirat.shop.catalog.application.usecase.RecommendProductsUseCase;
import com.apirat.shop.catalog.application.usecase.ReplicateSaleClaimsUseCase;
import com.apirat.shop.catalog.application.usecase.ReplicateSellerUseCase;
import com.apirat.shop.catalog.application.usecase.ReplicateStockUseCase;
import com.apirat.shop.catalog.application.usecase.ReplyToReviewUseCase;
import com.apirat.shop.catalog.application.usecase.ReportChatUseCase;
import com.apirat.shop.catalog.application.usecase.ReportContentUseCase;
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
            PictureStorage storage,
            ShopRepository shops,
            CategoryRepository categories,
            ReviewRepository reviews,
            SitemapReader sitemap,
            Clock clock) {
        return new BrowseCatalogUseCase(
                productSearch, products, pictures, storage, shops, categories, reviews, sitemap, clock);
    }

    @Bean
    public ProductNews productNews(
            ProductRepository products,
            ShopRepository shops,
            WishlistRepository wishlist,
            ShopFollowerRepository followers,
            EventOutbox outbox) {
        return new ProductNews(products, shops, wishlist, followers, outbox);
    }

    @Bean
    public FollowShopsUseCase followShopsUseCase(
            ShopFollowerRepository followers, ProductSearch productSearch, BrowseCatalogUseCase catalog, Clock clock) {
        return new FollowShopsUseCase(followers, productSearch, catalog, clock);
    }

    @Bean
    public RecommendProductsUseCase recommendProductsUseCase(
            RecommendationReader recommendations, ProductSearch productSearch) {
        return new RecommendProductsUseCase(recommendations, productSearch);
    }

    @Bean
    public ApplySalesUseCase applySalesUseCase(
            ProductRepository products, ProductNews news, TransactionRunner transactions, Clock clock) {
        return new ApplySalesUseCase(products, news, transactions, clock);
    }

    @Bean
    public ChatUseCase chatUseCase(
            ConversationRepository conversations,
            ChatReportRepository reports,
            ShopRepository shops,
            ProductRepository products,
            ManageSellerCatalogUseCase sellerCatalog,
            PictureStorage storage,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock) {
        return new ChatUseCase(
                conversations, reports, shops, products, sellerCatalog, storage, outbox, transactions, clock);
    }

    @Bean
    public ReportChatUseCase reportChatUseCase(
            ChatReportRepository reports,
            ConversationRepository conversations,
            ChatUseCase chat,
            PictureStorage storage,
            AdminActionLog actions,
            TransactionRunner transactions,
            Clock clock) {
        return new ReportChatUseCase(reports, conversations, chat, storage, actions, transactions, clock);
    }

    @Bean
    public ReplyToReviewUseCase replyToReviewUseCase(
            ReviewRepository reviews,
            ManageSellerCatalogUseCase sellerCatalog,
            ProductNews news,
            TransactionRunner transactions,
            Clock clock) {
        return new ReplyToReviewUseCase(reviews, sellerCatalog, news, transactions, clock);
    }

    @Bean
    public ReviewProductUseCase reviewProductUseCase(
            ReviewRepository reviews,
            BrowseCatalogUseCase catalog,
            PictureStorage storage,
            ProductNews news,
            ProcessedEvents processedEvents,
            AdminActionLog actions,
            TransactionRunner transactions,
            Clock clock) {
        return new ReviewProductUseCase(reviews, catalog, storage, news, processedEvents, actions, transactions, clock);
    }

    @Bean
    public ManageSellerCatalogUseCase manageSellerCatalogUseCase(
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
        return new ManageSellerCatalogUseCase(
                shops, products, pictures, storage, productSearch, categories, news, outbox, transactions, clock);
    }

    @Bean
    public ManageShopFrontUseCase manageShopFrontUseCase(
            ShopFrontRepository fronts,
            BrowseCatalogUseCase catalog,
            ManageSellerCatalogUseCase sellerCatalog,
            ProductSearch productSearch,
            PictureStorage storage,
            TransactionRunner transactions,
            Clock clock) {
        return new ManageShopFrontUseCase(fronts, catalog, sellerCatalog, productSearch, storage, transactions, clock);
    }

    @Bean
    public ModerateProductUseCase moderateProductUseCase(
            ProductRepository products,
            ProductSearch productSearch,
            AdminActionLog actions,
            TransactionRunner transactions,
            Clock clock) {
        return new ModerateProductUseCase(products, productSearch, actions, transactions, clock);
    }

    @Bean
    public ProductQuestionsUseCase productQuestionsUseCase(
            QuestionRepository questions,
            BrowseCatalogUseCase catalog,
            ManageSellerCatalogUseCase sellerCatalog,
            ProductNews news,
            AdminActionLog actions,
            TransactionRunner transactions,
            Clock clock) {
        return new ProductQuestionsUseCase(questions, catalog, sellerCatalog, news, actions, transactions, clock);
    }

    @Bean
    public ReportContentUseCase reportContentUseCase(
            ContentReportRepository reports,
            ReviewRepository reviews,
            BrowseCatalogUseCase catalog,
            ModerateProductUseCase moderateProduct,
            ReviewProductUseCase reviewProduct,
            QuestionRepository questions,
            ProductQuestionsUseCase productQuestions,
            AdminActionLog actions,
            TransactionRunner transactions,
            Clock clock) {
        return new ReportContentUseCase(
                reports,
                reviews,
                questions,
                catalog,
                moderateProduct,
                reviewProduct,
                productQuestions,
                actions,
                transactions,
                clock);
    }

    @Bean
    public ManageCategoriesUseCase manageCategoriesUseCase(
            CategoryRepository categories, AdminActionLog actions, TransactionRunner transactions, Clock clock) {
        return new ManageCategoriesUseCase(categories, actions, transactions, clock);
    }

    @Bean
    public ManageWishlistUseCase manageWishlistUseCase(
            WishlistRepository wishlist, ProductSearch productSearch, BrowseCatalogUseCase catalog, Clock clock) {
        return new ManageWishlistUseCase(wishlist, productSearch, catalog, clock);
    }

    @Bean
    public PopularSearchesUseCase popularSearchesUseCase(SearchTerms terms, ProductSearch products, Clock clock) {
        return new PopularSearchesUseCase(terms, products, clock);
    }

    @Bean
    public CountProductViewsUseCase countProductViewsUseCase(ProductViewCounter views, Clock clock) {
        return new CountProductViewsUseCase(views, clock);
    }

    @Bean
    public ManageMallUseCase manageMallUseCase(
            MallApplicationRepository applications,
            ShopRepository shops,
            AdminActionLog actions,
            TransactionRunner transactions,
            Clock clock) {
        return new ManageMallUseCase(applications, shops, actions, transactions, clock);
    }

    @Bean
    public ReplicateSellerUseCase replicateSellerUseCase(
            ShopRepository shops, ProcessedEvents processedEvents, TransactionRunner transactions, Clock clock) {
        return new ReplicateSellerUseCase(shops, processedEvents, transactions, clock);
    }

    @Bean
    public ReplicateSaleClaimsUseCase replicateSaleClaimsUseCase(
            ProductRepository products, ProcessedEvents processedEvents, TransactionRunner transactions, Clock clock) {
        return new ReplicateSaleClaimsUseCase(products, processedEvents, transactions, clock);
    }

    @Bean
    public ReplicateStockUseCase replicateStockUseCase(
            ProductRepository products,
            ProductNews news,
            ProcessedEvents processedEvents,
            TransactionRunner transactions,
            Clock clock) {
        return new ReplicateStockUseCase(products, news, processedEvents, transactions, clock);
    }

    @Bean
    public PlatformOverviewUseCase platformOverviewUseCase(PlatformCounts counts, Clock clock) {
        return new PlatformOverviewUseCase(counts, clock);
    }
}
