package com.apirat.shop.user.infrastructure.config;

import com.apirat.shop.support.port.AdminActionLog;
import com.apirat.shop.support.port.EventOutbox;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
import com.apirat.shop.user.application.port.DeliveryAddressRepository;
import com.apirat.shop.user.application.port.IdentityProvider;
import com.apirat.shop.user.application.port.NotificationRepository;
import com.apirat.shop.user.application.port.SellerApplicationRepository;
import com.apirat.shop.user.application.port.SubscriptionRepository;
import com.apirat.shop.user.application.port.UserAccountRepository;
import com.apirat.shop.user.application.usecase.ManageAddressesUseCase;
import com.apirat.shop.user.application.usecase.ModerateUserUseCase;
import com.apirat.shop.user.application.usecase.NotificationUseCase;
import com.apirat.shop.user.application.usecase.SellerApplicationUseCase;
import com.apirat.shop.user.application.usecase.SubscriptionUseCase;
import com.apirat.shop.user.infrastructure.identity.KeycloakAdminProperties;
import com.apirat.shop.user.infrastructure.identity.KeycloakIdentityProvider;
import io.micrometer.observation.ObservationRegistry;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties({KeycloakAdminProperties.class, SubscriptionProperties.class})
public class UserUseCaseConfiguration {

    @Bean
    public IdentityProvider identityProvider(
            KeycloakAdminProperties properties,
            ObservationRegistry observations,
            Clock clock
    ) {
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());
        requestFactory.setReadTimeout(Duration.ofSeconds(3));
        return new KeycloakIdentityProvider(
                RestClient.builder().observationRegistry(observations).requestFactory(requestFactory),
                properties, clock);
    }

    @Bean
    public SellerApplicationUseCase sellerApplicationUseCase(
            SellerApplicationRepository applications,
            UserAccountRepository users,
            IdentityProvider identityProvider,
            NotificationRepository notifications,
            AdminActionLog actions,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock
    ) {
        return new SellerApplicationUseCase(
                applications, users, identityProvider, notifications, actions, outbox, transactions, clock);
    }

    @Bean
    public NotificationUseCase notificationUseCase(
            NotificationRepository notifications,
            ProcessedEvents processedEvents,
            TransactionRunner transactions,
            Clock clock
    ) {
        return new NotificationUseCase(notifications, processedEvents, transactions, clock);
    }

    @Bean
    public ModerateUserUseCase moderateUserUseCase(
            UserAccountRepository users,
            IdentityProvider identityProvider,
            AdminActionLog actions,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock
    ) {
        return new ModerateUserUseCase(users, identityProvider, actions, outbox, transactions, clock);
    }

    @Bean
    public ManageAddressesUseCase manageAddressesUseCase(
            DeliveryAddressRepository addresses,
            UserAccountRepository users,
            TransactionRunner transactions,
            Clock clock
    ) {
        return new ManageAddressesUseCase(addresses, users, transactions, clock);
    }

    @Bean
    public SubscriptionUseCase subscriptionUseCase(
            SubscriptionRepository subscriptions,
            UserAccountRepository users,
            ProcessedEvents processedEvents,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock,
            SubscriptionProperties properties
    ) {
        return new SubscriptionUseCase(
                subscriptions, users, processedEvents, outbox, transactions, clock, properties.toSettings());
    }
}
