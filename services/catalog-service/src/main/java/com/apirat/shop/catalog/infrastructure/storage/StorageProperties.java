package com.apirat.shop.catalog.infrastructure.storage;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Any storage that speaks the protocol of Amazon S3. */
@ConfigurationProperties("app.storage")
public record StorageProperties(URI endpoint, String region, String bucket, String accessKey, String secretKey) {
}
