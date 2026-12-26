package com.apirat.shop.gateway.config;

import io.netty.channel.ChannelOption;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.config.HttpClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import reactor.netty.http.client.HttpClient;
import reactor.util.retry.Retry;

@Configuration
public class GatewayHttpClientConfiguration {

    /**
     * A service that starts again may have another address, and one that runs twice has two of them. Docker lets
     * others remember addresses for ten minutes, and until then every request to that service would fail.
     */
    @Bean
    public HttpClientCustomizer forgetAddressesSoon() {
        return GatewayHttpClientConfiguration::forgetAddressesSoon;
    }

    /**
     * For what the gateway asks Keycloak itself. When one of two Keycloaks is gone, it does not answer at all, and
     * the other one is asked; without a limit, a login would wait until the first one is back.
     */
    @Bean
    public WebClient keycloakClient() {
        return client().build();
    }

    /** For what the gateway asks itself, not for the requests of the website. */
    @Bean
    public WebClient userServiceClient(@Value("${USER_SERVICE_URI:http://localhost:8081}") String userServiceUri) {
        return client().baseUrl(userServiceUri).build();
    }

    private static WebClient.Builder client() {
        HttpClient client = forgetAddressesSoon(HttpClient.create())
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 1_000)
                .responseTimeout(Duration.ofSeconds(5));
        return WebClient.builder()
                .clientConnector(new ReactorClientHttpConnector(client))
                // It ended in the middle of the answer. A code that was already used is refused the second time
                .filter((request, next) -> next.exchange(request)
                        .retryWhen(Retry.max(1)
                                .filter(WebClientRequestException.class::isInstance)
                                .onRetryExhaustedThrow((spec, signal) -> signal.failure())));
    }

    private static HttpClient forgetAddressesSoon(HttpClient client) {
        return client.resolver(names -> names.cacheMaxTimeToLive(Duration.ofSeconds(2))
                .cacheNegativeTimeToLive(Duration.ZERO)
                .roundRobinSelection(true));
    }
}
