package com.apirat.shop.gateway.config;

import java.time.Duration;
import org.springframework.cloud.gateway.config.HttpClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class GatewayHttpClientConfiguration {

    /**
     * A service that starts again may have another address, and one that runs twice has two of them. Docker lets
     * others remember addresses for ten minutes, and until then every request to that service would fail.
     */
    @Bean
    public HttpClientCustomizer forgetAddressesSoon() {
        return client -> client.resolver(names -> names
                .cacheMaxTimeToLive(Duration.ofSeconds(2))
                .cacheNegativeTimeToLive(Duration.ZERO)
                .roundRobinSelection(true));
    }
}
