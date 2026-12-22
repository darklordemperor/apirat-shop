package com.apirat.shop.order.infrastructure.client;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.downstream")
public record DownstreamProperties(String catalogBaseUrl, String inventoryBaseUrl, String userBaseUrl) {
}
