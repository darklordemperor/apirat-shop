package com.apirat.shop.order;

import com.apirat.shop.order.application.port.CatalogClient;
import com.apirat.shop.order.application.port.DownstreamUnavailableException;
import com.apirat.shop.order.application.port.InventoryClient;
import com.apirat.shop.order.application.port.MembershipClient;
import com.apirat.shop.order.domain.model.Membership;
import com.apirat.shop.order.domain.model.VariantSnapshot;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Shared by all integration tests so Spring reuses one context and one set of containers.
 */
@TestConfiguration(proxyBeanMethods = false)
class OrderServiceTestConfiguration {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"));
    }

    @Bean
    @ServiceConnection
    KafkaContainer kafkaContainer() {
        return new KafkaContainer(DockerImageName.parse("apache/kafka:3.9.2"));
    }

    @Bean
    @Primary
    FakeDownstream fakeDownstream() {
        return new FakeDownstream();
    }

    /** Stands in for catalog-service, inventory-service and user-service. */
    static class FakeDownstream implements CatalogClient, InventoryClient, MembershipClient {

        final Map<UUID, VariantSnapshot> variants = new ConcurrentHashMap<>();
        final Map<UUID, Integer> stock = new ConcurrentHashMap<>();
        volatile boolean catalogDown;
        volatile boolean inventoryDown;
        volatile UUID ownShopId;
        volatile Membership membership;
        volatile boolean membershipDown;

        @Override
        public List<VariantSnapshot> findVariants(Collection<UUID> variantIds) {
            if (catalogDown) {
                throw new DownstreamUnavailableException("Catalog is temporarily unavailable", null);
            }
            return variantIds.stream()
                    .map(variants::get)
                    .filter(Objects::nonNull)
                    .toList();
        }

        @Override
        public Optional<UUID> findOwnShopId() {
            return Optional.ofNullable(ownShopId);
        }

        @Override
        public Optional<Membership> findOwnMembership() {
            if (membershipDown) {
                throw new DownstreamUnavailableException("Membership is temporarily unavailable", null);
            }
            return Optional.ofNullable(membership);
        }

        @Override
        public Map<UUID, Integer> findAvailability(Collection<UUID> variantIds) {
            if (inventoryDown) {
                throw new DownstreamUnavailableException("Inventory is temporarily unavailable", null);
            }
            Map<UUID, Integer> found = new HashMap<>(stock);
            found.keySet().retainAll(variantIds);
            return found;
        }
    }
}
