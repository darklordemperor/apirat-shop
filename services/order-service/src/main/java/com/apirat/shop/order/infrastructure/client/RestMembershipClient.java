package com.apirat.shop.order.infrastructure.client;

import com.apirat.shop.order.application.port.DownstreamUnavailableException;
import com.apirat.shop.order.application.port.MembershipClient;
import com.apirat.shop.order.domain.model.Membership;
import java.util.Optional;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

public class RestMembershipClient implements MembershipClient {

    private final RestClient restClient;

    public RestMembershipClient(RestClient restClient) {
        this.restClient = restClient;
    }

    @Override
    public Optional<Membership> findOwnMembership() {
        try {
            // 204 without a membership has no body
            return Optional.ofNullable(restClient
                    .get()
                    .uri("/internal/v1/memberships/me")
                    .retrieve()
                    .body(Membership.class));
        } catch (RestClientException ex) {
            throw new DownstreamUnavailableException("Membership is temporarily unavailable", ex);
        }
    }
}
