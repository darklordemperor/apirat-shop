package com.apirat.shop.user.infrastructure.client;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.downstream")
public record DownstreamProperties(String orderBaseUrl, String paymentBaseUrl) {
}
