package com.apirat.shop.order.infrastructure.config;

import com.apirat.shop.order.application.port.BlockedSellers;
import com.apirat.shop.order.application.port.BundleRepository;
import com.apirat.shop.order.application.port.CartRepository;
import com.apirat.shop.order.application.port.CatalogClient;
import com.apirat.shop.order.application.port.CheckoutMetrics;
import com.apirat.shop.order.application.port.CheckoutRepository;
import com.apirat.shop.order.application.port.CollectedCouponRepository;
import com.apirat.shop.order.application.port.CouponRepository;
import com.apirat.shop.order.application.port.ExchangeRepository;
import com.apirat.shop.order.application.port.InventoryClient;
import com.apirat.shop.order.application.port.MembershipClient;
import com.apirat.shop.order.application.port.OrderBooks;
import com.apirat.shop.order.application.port.OrderRepository;
import com.apirat.shop.order.application.port.ParcelRepository;
import com.apirat.shop.order.application.port.PlatformReport;
import com.apirat.shop.order.application.port.PointsRepository;
import com.apirat.shop.order.application.port.ReturnRepository;
import com.apirat.shop.order.application.port.SaleClaimRepository;
import com.apirat.shop.order.application.port.SalesReport;
import com.apirat.shop.order.application.port.SellerEarnings;
import com.apirat.shop.order.application.port.TaxInvoiceRepository;
import com.apirat.shop.order.application.usecase.CheckoutPricing;
import com.apirat.shop.order.application.usecase.CheckoutUseCase;
import com.apirat.shop.order.application.usecase.CollectCouponsUseCase;
import com.apirat.shop.order.application.usecase.ExchangeNews;
import com.apirat.shop.order.application.usecase.ExchangeOrderUseCase;
import com.apirat.shop.order.application.usecase.IssueTaxInvoiceUseCase;
import com.apirat.shop.order.application.usecase.LoyaltyPoints;
import com.apirat.shop.order.application.usecase.ManageBundlesUseCase;
import com.apirat.shop.order.application.usecase.ManageCartUseCase;
import com.apirat.shop.order.application.usecase.ManageCouponsUseCase;
import com.apirat.shop.order.application.usecase.MoveParcelsUseCase;
import com.apirat.shop.order.application.usecase.OrderLifecycleUseCase;
import com.apirat.shop.order.application.usecase.PlatformOverviewUseCase;
import com.apirat.shop.order.application.usecase.ReturnOrderUseCase;
import com.apirat.shop.order.application.usecase.SaleClaims;
import com.apirat.shop.order.application.usecase.SellerSalesUseCase;
import com.apirat.shop.order.application.usecase.SendBooksUseCase;
import com.apirat.shop.order.domain.model.CashPolicy;
import com.apirat.shop.order.domain.model.OrderDeadlines;
import com.apirat.shop.order.infrastructure.client.DownstreamProperties;
import com.apirat.shop.order.infrastructure.client.RestCatalogClient;
import com.apirat.shop.order.infrastructure.client.RestInventoryClient;
import com.apirat.shop.order.infrastructure.client.RestMembershipClient;
import com.apirat.shop.support.port.AdminActionLog;
import com.apirat.shop.support.port.EventOutbox;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
import com.apirat.shop.support.web.CircuitBreakerInterceptor;
import com.apirat.shop.support.web.RequestContextInterceptor;
import io.micrometer.observation.ObservationRegistry;
import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(DownstreamProperties.class)
public class OrderUseCaseConfiguration {

    @Bean
    public CatalogClient catalogClient(DownstreamProperties properties, ObservationRegistry observations) {
        return new RestCatalogClient(restClient("catalog-service", properties.catalogBaseUrl(), observations));
    }

    @Bean
    public InventoryClient inventoryClient(DownstreamProperties properties, ObservationRegistry observations) {
        return new RestInventoryClient(restClient("inventory-service", properties.inventoryBaseUrl(), observations));
    }

    @Bean
    public MembershipClient membershipClient(DownstreamProperties properties, ObservationRegistry observations) {
        return new RestMembershipClient(restClient("user-service", properties.userBaseUrl(), observations));
    }

    @Bean
    public ManageCartUseCase manageCartUseCase(
            CartRepository carts, CatalogClient catalog, InventoryClient inventory, Clock clock) {
        return new ManageCartUseCase(carts, catalog, inventory, clock);
    }

    @Bean
    public CheckoutPricing checkoutPricing(
            CartRepository carts,
            CatalogClient catalog,
            CouponRepository coupons,
            BundleRepository bundles,
            MembershipClient memberships) {
        return new CheckoutPricing(carts, catalog, coupons, bundles, memberships);
    }

    @Bean
    public CheckoutUseCase checkoutUseCase(
            CheckoutRepository checkouts,
            OrderRepository orders,
            BlockedSellers blockedSellers,
            CartRepository carts,
            CheckoutPricing pricing,
            CouponRepository coupons,
            SaleClaims saleClaims,
            LoyaltyPoints points,
            ProcessedEvents processedEvents,
            EventOutbox outbox,
            CheckoutMetrics metrics,
            TransactionRunner transactions,
            Clock clock,
            @Value("${app.checkout.payment-window}") Duration paymentWindow,
            @Value("${app.checkout.stock-window}") Duration stockWindow,
            CashPolicy cashPolicy) {
        return new CheckoutUseCase(
                checkouts,
                orders,
                blockedSellers,
                carts,
                pricing,
                coupons,
                saleClaims,
                points,
                processedEvents,
                outbox,
                metrics,
                transactions,
                clock,
                paymentWindow,
                stockWindow,
                cashPolicy);
    }

    @Bean
    public CashPolicy cashPolicy(
            @Value("${app.checkout.cash.limit}") BigDecimal limit,
            @Value("${app.checkout.cash.max-not-accepted}") int maxNotAccepted,
            @Value("${app.checkout.cash.within}") Duration within) {
        return new CashPolicy(limit, maxNotAccepted, within);
    }

    @Bean
    public ManageCouponsUseCase manageCouponsUseCase(
            CouponRepository coupons, CatalogClient catalog, MembershipClient memberships, Clock clock) {
        return new ManageCouponsUseCase(coupons, catalog, memberships, clock);
    }

    @Bean
    public CollectCouponsUseCase collectCouponsUseCase(
            CouponRepository coupons,
            CollectedCouponRepository collected,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock) {
        return new CollectCouponsUseCase(coupons, collected, outbox, transactions, clock);
    }

    @Bean
    public ManageBundlesUseCase manageBundlesUseCase(BundleRepository bundles, CatalogClient catalog, Clock clock) {
        return new ManageBundlesUseCase(bundles, catalog, clock);
    }

    @Bean
    public OrderDeadlines orderDeadlines(
            @Value("${app.order.ship-within}") Duration shipWithin,
            @Value("${app.order.complete-after}") Duration completeAfter,
            @Value("${app.order.answer-return-within}") Duration answerReturnWithin,
            @Value("${app.order.exchange-within}") Duration exchangeWithin) {
        return new OrderDeadlines(shipWithin, completeAfter, answerReturnWithin, exchangeWithin);
    }

    @Bean
    public SaleClaims saleClaims(SaleClaimRepository claims, EventOutbox outbox) {
        return new SaleClaims(claims, outbox);
    }

    @Bean
    public MoveParcelsUseCase moveParcelsUseCase(
            ParcelRepository parcels,
            OrderRepository orders,
            OrderLifecycleUseCase lifecycle,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock,
            @Value("${app.order.parcel-step}") Duration stepEvery) {
        return new MoveParcelsUseCase(parcels, orders, lifecycle, outbox, transactions, clock, stepEvery);
    }

    @Bean
    public ReturnOrderUseCase returnOrderUseCase(
            OrderRepository orders,
            ReturnRepository returns,
            ParcelRepository parcels,
            OrderLifecycleUseCase lifecycle,
            LoyaltyPoints points,
            AdminActionLog actions,
            EventOutbox outbox,
            Clock clock,
            OrderDeadlines deadlines) {
        return new ReturnOrderUseCase(orders, returns, parcels, lifecycle, points, actions, outbox, clock, deadlines);
    }

    @Bean
    public ExchangeNews exchangeNews(ExchangeRepository exchanges, EventOutbox outbox) {
        return new ExchangeNews(exchanges, outbox);
    }

    @Bean
    public ExchangeOrderUseCase exchangeOrderUseCase(
            OrderRepository orders,
            ExchangeRepository exchanges,
            ExchangeNews news,
            OrderLifecycleUseCase lifecycle,
            ParcelRepository parcels,
            CatalogClient catalog,
            InventoryClient inventory,
            ProcessedEvents processedEvents,
            TransactionRunner transactions,
            Clock clock,
            OrderDeadlines deadlines) {
        return new ExchangeOrderUseCase(
                orders,
                exchanges,
                news,
                lifecycle,
                parcels,
                catalog,
                inventory,
                processedEvents,
                transactions,
                clock,
                deadlines);
    }

    @Bean
    public SendBooksUseCase sendBooksUseCase(
            OrderBooks books,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock,
            @Value("${app.books.look-back}") Duration lookBack,
            @Value("${app.books.settle-within}") Duration settleWithin) {
        return new SendBooksUseCase(books, outbox, transactions, clock, lookBack, settleWithin);
    }

    @Bean
    public LoyaltyPoints loyaltyPoints(PointsRepository points, Clock clock) {
        return new LoyaltyPoints(points, clock);
    }

    @Bean
    public IssueTaxInvoiceUseCase issueTaxInvoiceUseCase(
            OrderLifecycleUseCase orders, TaxInvoiceRepository invoices, TransactionRunner transactions, Clock clock) {
        return new IssueTaxInvoiceUseCase(orders, invoices, transactions, clock);
    }

    @Bean
    public OrderLifecycleUseCase orderLifecycleUseCase(
            OrderRepository orders,
            SellerEarnings earnings,
            BlockedSellers blockedSellers,
            CouponRepository coupons,
            SaleClaims saleClaims,
            LoyaltyPoints points,
            ParcelRepository parcels,
            ExchangeNews exchanges,
            ProcessedEvents processedEvents,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock,
            OrderDeadlines deadlines,
            @Value("${app.order.commission-rate}") BigDecimal commissionRate) {
        return new OrderLifecycleUseCase(
                orders,
                earnings,
                blockedSellers,
                coupons,
                saleClaims,
                points,
                parcels,
                exchanges,
                processedEvents,
                outbox,
                transactions,
                clock,
                deadlines,
                commissionRate);
    }

    private static RestClient restClient(String service, String baseUrl, ObservationRegistry observations) {
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build());
        requestFactory.setReadTimeout(Duration.ofSeconds(2));
        return RestClient.builder()
                .observationRegistry(observations)
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .requestInterceptor(new CircuitBreakerInterceptor(service))
                .requestInterceptor(new RequestContextInterceptor())
                .build();
    }

    @Bean
    public SellerSalesUseCase sellerSalesUseCase(SalesReport report, Clock clock) {
        return new SellerSalesUseCase(report, clock);
    }

    @Bean
    public PlatformOverviewUseCase platformOverviewUseCase(PlatformReport report, Clock clock) {
        return new PlatformOverviewUseCase(report, clock);
    }
}
