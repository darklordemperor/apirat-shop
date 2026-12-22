package com.apirat.shop.user;

import com.apirat.shop.user.application.port.IdentityProvider;
import java.util.Map;
import java.util.Set;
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
class UserServiceTestConfiguration {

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
    FakeIdentityProvider fakeIdentityProvider() {
        return new FakeIdentityProvider();
    }

    static class FakeIdentityProvider implements IdentityProvider {

        final Set<String> admins = ConcurrentHashMap.newKeySet();
        final Set<String> sellers = ConcurrentHashMap.newKeySet();
        final Map<String, Boolean> loginEnabled = new ConcurrentHashMap<>();
        volatile boolean unavailable;

        @Override
        public boolean isAdmin(String keycloakSub) {
            failWhenUnavailable();
            return admins.contains(keycloakSub);
        }

        @Override
        public void grantSellerRole(String keycloakSub) {
            failWhenUnavailable();
            sellers.add(keycloakSub);
        }

        @Override
        public void setLoginEnabled(String keycloakSub, boolean enabled) {
            failWhenUnavailable();
            loginEnabled.put(keycloakSub, enabled);
        }

        private void failWhenUnavailable() {
            if (unavailable) {
                throw new IdentityProviderException("simulated outage", null);
            }
        }
    }
}
