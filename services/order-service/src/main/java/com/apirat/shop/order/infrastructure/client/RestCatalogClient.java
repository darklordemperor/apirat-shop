package com.apirat.shop.order.infrastructure.client;

import com.apirat.shop.order.application.port.CatalogClient;
import com.apirat.shop.order.application.port.DownstreamUnavailableException;
import com.apirat.shop.order.domain.model.VariantSnapshot;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

public class RestCatalogClient implements CatalogClient {

    private static final ParameterizedTypeReference<List<VariantSnapshot>> VARIANTS =
            new ParameterizedTypeReference<>() {};

    private final RestClient restClient;

    public RestCatalogClient(RestClient restClient) {
        this.restClient = restClient;
    }

    @Override
    public List<VariantSnapshot> findVariants(Collection<UUID> variantIds) {
        try {
            return restClient
                    .get()
                    .uri(uri -> uri.path("/internal/v1/variants")
                            .queryParam("ids", variantIds)
                            .build())
                    .retrieve()
                    .body(VARIANTS);
        } catch (RestClientException ex) {
            throw unavailable(ex);
        }
    }

    @Override
    public Optional<UUID> findOwnShopId() {
        try {
            return Optional.ofNullable(restClient
                            .get()
                            .uri("/api/v1/seller/shop")
                            .retrieve()
                            .body(OwnShop.class))
                    .map(OwnShop::id);
        } catch (HttpClientErrorException.NotFound ex) {
            return Optional.empty();
        } catch (RestClientException ex) {
            throw unavailable(ex);
        }
    }

    private static DownstreamUnavailableException unavailable(RestClientException ex) {
        return new DownstreamUnavailableException("Catalog is temporarily unavailable", ex);
    }

    private record OwnShop(UUID id) {}
}
