package com.apirat.shop.user;

import com.apirat.shop.user.application.port.IdentityProvider;
import com.apirat.shop.user.application.port.Mailer;
import com.apirat.shop.user.application.port.OpenBusiness;
import com.apirat.shop.user.application.port.PushSender;
import com.apirat.shop.user.domain.model.PushSubscription;
import com.apirat.shop.user.infrastructure.push.WebPushSender;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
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

    @Bean
    @Primary
    FakeOpenBusiness fakeOpenBusiness() {
        return new FakeOpenBusiness();
    }

    @Bean
    @Primary
    FakeMailer fakeMailer() {
        return new FakeMailer();
    }

    @Bean
    @Primary
    FakePushSender fakePushSender(WebPushSender real) {
        return new FakePushSender(real);
    }

    /** Remembers what would go to the push services on the internet. */
    static class FakePushSender implements PushSender {

        record Push(String endpoint, PushMessage message) {}

        final List<Push> sent = new CopyOnWriteArrayList<>();
        final Map<String, Result> answers = new ConcurrentHashMap<>();
        private final WebPushSender real;

        FakePushSender(WebPushSender real) {
            this.real = real;
        }

        @Override
        public String publicKey() {
            return real.publicKey();
        }

        @Override
        public boolean canEncryptFor(String browserKey, String authSecret) {
            return real.canEncryptFor(browserKey, authSecret);
        }

        @Override
        public Result send(PushSubscription subscription, PushMessage message) {
            Result answer = answers.getOrDefault(subscription.endpoint(), Result.SENT);
            if (answer == Result.SENT) {
                sent.add(new Push(subscription.endpoint(), message));
            }
            return answer;
        }

        List<PushMessage> sentTo(String endpoint) {
            return sent.stream()
                    .filter(push -> push.endpoint().equals(endpoint))
                    .map(Push::message)
                    .toList();
        }
    }

    static class FakeMailer implements Mailer {

        record Mail(String to, String subject, String text) {}

        final List<Mail> sent = new CopyOnWriteArrayList<>();
        /** The mail server does not take what is for this address. */
        volatile String refused = "";

        @Override
        public void send(String to, String subject, String text) {
            if (to.equals(refused)) {
                throw new MailNotSentException(new IllegalStateException("Not today"));
            }
            sent.add(new Mail(to, subject, text));
        }

        List<Mail> sentTo(String address) {
            return sent.stream().filter(mail -> mail.to().equals(address)).toList();
        }
    }

    static class FakeOpenBusiness implements OpenBusiness {

        volatile int openOrders;
        volatile BigDecimal balance = BigDecimal.ZERO;

        @Override
        public int countOpenOrders() {
            return openOrders;
        }

        @Override
        public BigDecimal walletBalance() {
            return balance;
        }
    }

    static class FakeIdentityProvider implements IdentityProvider {

        final Set<String> admins = ConcurrentHashMap.newKeySet();
        final Set<String> sellers = ConcurrentHashMap.newKeySet();
        final Map<String, Boolean> loginEnabled = new ConcurrentHashMap<>();
        final Map<String, List<Authenticator>> authenticators = new ConcurrentHashMap<>();
        final Set<String> deleted = ConcurrentHashMap.newKeySet();
        volatile boolean unavailable;

        @Override
        public boolean isAdmin(String keycloakSub) {
            failWhenUnavailable();
            return admins.contains(keycloakSub);
        }

        @Override
        public boolean isSeller(String keycloakSub) {
            failWhenUnavailable();
            return sellers.contains(keycloakSub);
        }

        @Override
        public List<Authenticator> findAuthenticators(String keycloakSub) {
            failWhenUnavailable();
            return authenticators.getOrDefault(keycloakSub, List.of());
        }

        @Override
        public void removeAuthenticators(String keycloakSub) {
            failWhenUnavailable();
            authenticators.remove(keycloakSub);
        }

        @Override
        public void deleteLogin(String keycloakSub) {
            failWhenUnavailable();
            deleted.add(keycloakSub);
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
