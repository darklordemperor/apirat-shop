package com.apirat.shop.order.infrastructure.client;

import com.apirat.shop.order.application.port.DownstreamUnavailableException;
import com.apirat.shop.order.application.port.InventoryClient;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

public class RestInventoryClient implements InventoryClient {

    private static final ParameterizedTypeReference<List<Availability>> AVAILABILITY =
            new ParameterizedTypeReference<>() {};

    private final RestClient restClient;

    public RestInventoryClient(RestClient restClient) {
        this.restClient = restClient;
    }

    @Override
    public Map<UUID, Integer> findAvailability(Collection<UUID> variantIds) {
        try {
            return restClient
                    .get()
                    .uri(uri -> uri.path("/api/v1/inventory/availability")
                            .queryParam("variantIds", variantIds)
                            .build())
                    .retrieve()
                    .body(AVAILABILITY)
                    .stream()
                    .collect(Collectors.toMap(Availability::variantId, Availability::available));
        } catch (RestClientException ex) {
            throw new DownstreamUnavailableException("Inventory is temporarily unavailable", ex);
        }
    }

    record Availability(UUID variantId, int available) {}
}
