package com.apirat.shop.user.infrastructure.config;

import com.apirat.shop.support.port.AdminActionLog;
import com.apirat.shop.support.port.EventOutbox;
import com.apirat.shop.support.port.PersonalData;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
import com.apirat.shop.support.web.CircuitBreakerInterceptor;
import com.apirat.shop.support.web.RequestContextInterceptor;
import com.apirat.shop.user.application.port.DeliveryAddressRepository;
import com.apirat.shop.user.application.port.IdentityProvider;
import com.apirat.shop.user.application.port.Mailer;
import com.apirat.shop.user.application.port.NotificationRepository;
import com.apirat.shop.user.application.port.OpenBusiness;
import com.apirat.shop.user.application.port.OrderEmailQueue;
import com.apirat.shop.user.application.port.PlatformCounts;
import com.apirat.shop.user.application.port.PushSender;
import com.apirat.shop.user.application.port.PushSubscriptionRepository;
import com.apirat.shop.user.application.port.SellerApplicationRepository;
import com.apirat.shop.user.application.port.ShopStaffRepository;
import com.apirat.shop.user.application.port.SubscriptionRenewalRepository;
import com.apirat.shop.user.application.port.SubscriptionRepository;
import com.apirat.shop.user.application.port.UserAccountRepository;
import com.apirat.shop.user.application.usecase.DeleteAccountUseCase;
import com.apirat.shop.user.application.usecase.ManageAddressesUseCase;
import com.apirat.shop.user.application.usecase.ModerateUserUseCase;
import com.apirat.shop.user.application.usecase.NotificationUseCase;
import com.apirat.shop.user.application.usecase.OrderEmailText;
import com.apirat.shop.user.application.usecase.OrderEmailUseCase;
import com.apirat.shop.user.application.usecase.PlatformOverviewUseCase;
import com.apirat.shop.user.application.usecase.PushUseCase;
import com.apirat.shop.user.application.usecase.RenewSubscriptionUseCase;
import com.apirat.shop.user.application.usecase.SellerApplicationUseCase;
import com.apirat.shop.user.application.usecase.ShopStaffUseCase;
import com.apirat.shop.user.application.usecase.SubscriptionUseCase;
import com.apirat.shop.user.infrastructure.client.DownstreamProperties;
import com.apirat.shop.user.infrastructure.client.RestOpenBusiness;
import com.apirat.shop.user.infrastructure.identity.KeycloakAdminProperties;
import com.apirat.shop.user.infrastructure.identity.KeycloakIdentityProvider;
import io.micrometer.observation.ObservationRegistry;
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
@EnableConfigurationProperties({KeycloakAdminProperties.class, SubscriptionProperties.class, DownstreamProperties.class
})
public class UserUseCaseConfiguration {

    @Bean
    public IdentityProvider identityProvider(
            KeycloakAdminProperties properties, ObservationRegistry observations, Clock clock) {
        return new KeycloakIdentityProvider(
                restClient(observations).requestInterceptor(new CircuitBreakerInterceptor("keycloak")),
                properties,
                clock);
    }

    @Bean
    public OpenBusiness openBusiness(DownstreamProperties properties, ObservationRegistry observations) {
        RestClient.Builder builder = restClient(observations).requestInterceptor(new RequestContextInterceptor());
        return new RestOpenBusiness(
                builder.clone()
                        .baseUrl(properties.orderBaseUrl())
                        .requestInterceptor(new CircuitBreakerInterceptor("order-service"))
                        .build(),
                builder.clone()
                        .baseUrl(properties.paymentBaseUrl())
                        .requestInterceptor(new CircuitBreakerInterceptor("mock-payment-service"))
                        .build());
    }

    private static RestClient.Builder restClient(ObservationRegistry observations) {
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());
        requestFactory.setReadTimeout(Duration.ofSeconds(3));
        return RestClient.builder().observationRegistry(observations).requestFactory(requestFactory);
    }

    @Bean
    public DeleteAccountUseCase deleteAccountUseCase(
            UserAccountRepository users,
            IdentityProvider identityProvider,
            OpenBusiness openBusiness,
            ShopStaffUseCase staff,
            PersonalData personalData,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock) {
        return new DeleteAccountUseCase(
                users, identityProvider, openBusiness, staff, personalData, outbox, transactions, clock);
    }

    @Bean
    public SellerApplicationUseCase sellerApplicationUseCase(
            SellerApplicationRepository applications,
            UserAccountRepository users,
            IdentityProvider identityProvider,
            ShopStaffUseCase staff,
            NotificationRepository notifications,
            AdminActionLog actions,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock) {
        return new SellerApplicationUseCase(
                applications, users, identityProvider, staff, notifications, actions, outbox, transactions, clock);
    }

    @Bean
    public OrderEmailUseCase orderEmailUseCase(
            OrderEmailQueue queue,
            UserAccountRepository users,
            Mailer mailer,
            @Value("${app.site-url}") String siteUrl,
            TransactionRunner transactions,
            Clock clock) {
        return new OrderEmailUseCase(queue, users, mailer, new OrderEmailText(siteUrl), transactions, clock);
    }

    @Bean
    public PushUseCase pushUseCase(
            PushSubscriptionRepository subscriptions, PushSender sender, TransactionRunner transactions, Clock clock) {
        return new PushUseCase(subscriptions, sender, transactions, clock);
    }

    @Bean
    public NotificationUseCase notificationUseCase(
            NotificationRepository notifications,
            UserAccountRepository users,
            ShopStaffRepository staff,
            OrderEmailUseCase emails,
            ProcessedEvents processedEvents,
            TransactionRunner transactions,
            Clock clock) {
        return new NotificationUseCase(notifications, users, staff, emails, processedEvents, transactions, clock);
    }

    @Bean
    public ShopStaffUseCase shopStaffUseCase(
            ShopStaffRepository staff,
            UserAccountRepository users,
            IdentityProvider identityProvider,
            NotificationRepository notifications,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock) {
        return new ShopStaffUseCase(staff, users, identityProvider, notifications, outbox, transactions, clock);
    }

    @Bean
    public ModerateUserUseCase moderateUserUseCase(
            UserAccountRepository users,
            IdentityProvider identityProvider,
            ShopStaffUseCase staff,
            AdminActionLog actions,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock) {
        return new ModerateUserUseCase(users, identityProvider, staff, actions, outbox, transactions, clock);
    }

    @Bean
    public ManageAddressesUseCase manageAddressesUseCase(
            DeliveryAddressRepository addresses,
            UserAccountRepository users,
            TransactionRunner transactions,
            Clock clock) {
        return new ManageAddressesUseCase(addresses, users, transactions, clock);
    }

    @Bean
    public SubscriptionUseCase subscriptionUseCase(
            SubscriptionRepository subscriptions,
            SubscriptionRenewalRepository renewals,
            NotificationRepository notifications,
            UserAccountRepository users,
            ProcessedEvents processedEvents,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock,
            SubscriptionProperties properties) {
        return new SubscriptionUseCase(
                subscriptions,
                renewals,
                notifications,
                users,
                processedEvents,
                outbox,
                transactions,
                clock,
                properties.toSettings());
    }

    @Bean
    public RenewSubscriptionUseCase renewSubscriptionUseCase(
            SubscriptionRepository subscriptions,
            SubscriptionRenewalRepository renewals,
            UserAccountRepository users,
            NotificationRepository notifications,
            SubscriptionUseCase purchases,
            TransactionRunner transactions,
            Clock clock,
            SubscriptionProperties properties) {
        return new RenewSubscriptionUseCase(
                subscriptions, renewals, users, notifications, purchases, transactions, clock, properties.toSettings());
    }

    @Bean
    public PlatformOverviewUseCase platformOverviewUseCase(PlatformCounts counts, Clock clock) {
        return new PlatformOverviewUseCase(counts, clock);
    }
}
