package com.apirat.shop.order.infrastructure.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.apirat.shop.contracts.ContractSamples;
import com.apirat.shop.contracts.http.HttpHeaderNames;
import com.apirat.shop.order.application.port.DownstreamUnavailableException;
import com.apirat.shop.order.domain.model.MemberTier;
import com.apirat.shop.order.domain.model.Membership;
import com.apirat.shop.order.domain.model.VariantSnapshot;
import com.apirat.shop.order.presentation.InternalOrderController;
import com.apirat.shop.support.web.RequestContextInterceptor;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class RestClientsTest {

    private static final UUID FIRST = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID SECOND = UUID.fromString("00000000-0000-0000-0000-000000000002");

    private MockRestServiceServer server;
    private RestClient restClient;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder =
                RestClient.builder().baseUrl("http://service").requestInterceptor(new RequestContextInterceptor());
        server = MockRestServiceServer.bindTo(builder).build();
        restClient = builder.build();
        SecurityContextHolder.getContext()
                .setAuthentication(new JwtAuthenticationToken(Jwt.withTokenValue("user-token")
                        .header("alg", "none")
                        .subject("sub")
                        .build()));
        MDC.put("requestId", "req-12345678");
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        MDC.clear();
    }

    @Test
    void theOtherServicesPromiseEverythingThatIsRead() {
        ContractSamples.assertReads("http/catalog-variants", VariantSnapshot[].class);
        ContractSamples.assertReads("http/user-membership", Membership.class);
        ContractSamples.assertReads("http/inventory-availability", RestInventoryClient.Availability[].class);
        ContractSamples.assertSends("http/order-open-count", InternalOrderController.CountResponse.class);
    }

    @Test
    void relaysUserTokenAndRequestIdToCatalog() {
        server.expect(requestTo("http://service/internal/v1/variants?ids=" + FIRST + "&ids=" + SECOND))
                .andExpect(header("Authorization", "Bearer user-token"))
                .andExpect(header(HttpHeaderNames.X_REQUEST_ID, "req-12345678"))
                .andRespond(withSuccess(ContractSamples.read("http/catalog-variants"), MediaType.APPLICATION_JSON));

        var variants = new RestCatalogClient(restClient).findVariants(List.of(FIRST, SECOND));
        assertThat(variants)
                .singleElement()
                .satisfies(variant -> assertThat(variant.price()).isEqualByComparingTo("10.50"));
        server.verify();
    }

    @Test
    void tellsASellerWithoutAShopFromACatalogFailure() {
        String uri = "http://service/api/v1/seller/shop";
        server.expect(requestTo(uri))
                .andRespond(withSuccess(ContractSamples.read("http/catalog-own-shop"), MediaType.APPLICATION_JSON));
        server.expect(requestTo(uri)).andRespond(withResourceNotFound());
        server.expect(requestTo(uri)).andRespond(withServerError());

        RestCatalogClient catalog = new RestCatalogClient(restClient);
        assertThat(catalog.findOwnShopId()).contains(FIRST);
        assertThat(catalog.findOwnShopId()).isEmpty();
        assertThatThrownBy(catalog::findOwnShopId).isInstanceOf(DownstreamUnavailableException.class);
    }

    @Test
    void readsTheMembershipOrNoneFromAnEmptyAnswer() {
        String uri = "http://service/internal/v1/memberships/me";
        server.expect(requestTo(uri))
                .andExpect(header("Authorization", "Bearer user-token"))
                .andRespond(withSuccess(ContractSamples.read("http/user-membership"), MediaType.APPLICATION_JSON));
        server.expect(requestTo(uri)).andRespond(withNoContent());
        server.expect(requestTo(uri)).andRespond(withServerError());

        RestMembershipClient memberships = new RestMembershipClient(restClient);
        assertThat(memberships.findOwnMembership())
                .contains(new Membership(
                        MemberTier.SILVER,
                        4,
                        Instant.parse("2027-01-01T00:00:00.123456Z"),
                        Instant.parse("2027-02-01T00:00:00.123456Z")));
        assertThat(memberships.findOwnMembership()).isEmpty();
        assertThatThrownBy(memberships::findOwnMembership).isInstanceOf(DownstreamUnavailableException.class);
    }

    @Test
    void readsAvailabilityAndWrapsFailures() {
        String uri = "http://service/api/v1/inventory/availability?variantIds=" + FIRST;
        server.expect(requestTo(uri))
                .andRespond(
                        withSuccess(ContractSamples.read("http/inventory-availability"), MediaType.APPLICATION_JSON));
        server.expect(requestTo(uri)).andRespond(withServerError());

        RestInventoryClient inventory = new RestInventoryClient(restClient);
        assertThat(inventory.findAvailability(List.of(FIRST))).isEqualTo(Map.of(FIRST, 3));
        assertThatThrownBy(() -> inventory.findAvailability(List.of(FIRST)))
                .isInstanceOf(DownstreamUnavailableException.class);
    }
}
