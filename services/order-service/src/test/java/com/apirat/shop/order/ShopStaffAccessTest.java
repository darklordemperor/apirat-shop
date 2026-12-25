package com.apirat.shop.order;

import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apirat.shop.contracts.events.EventEnvelope;
import com.apirat.shop.contracts.events.ShopStaffChangedEvent;
import com.apirat.shop.contracts.security.ShopPermission;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

/** What {@link com.apirat.shop.support.staff.ShopStaffFilter} does with the endpoints of this service. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(OrderServiceTestConfiguration.class)
class ShopStaffAccessTest {

    private static final String ORDERS = "/api/v1/seller/orders";
    private static final String SALES = "/api/v1/seller/orders/summary";
    private static final String COUPONS = "/api/v1/seller/coupons";

    private final String person = "person-" + UUID.randomUUID();
    private final String owner = "owner-" + UUID.randomUUID();
    private final Instant start = Instant.now();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private JsonMapper jsonMapper;

    @Test
    void staffDoOnlyWhatTheOwnerAllows() throws Exception {
        expect(ORDERS, "CUSTOMER", 403);
        change(1, ShopPermission.ORDERS);
        awaitStatus(ORDERS, 200);
        expect(SALES, "CUSTOMER", 403);
        expect(COUPONS, "CUSTOMER", 403);

        change(2, ShopPermission.REPORTS, ShopPermission.COUPONS);
        awaitStatus(COUPONS, 200);
        expect(SALES, "CUSTOMER", 200);
        expect(ORDERS, "CUSTOMER", 403);

        // The end, and then an older event that comes late
        change(4);
        awaitStatus(COUPONS, 403);
        change(3, ShopPermission.COUPONS);
        change(5, ShopPermission.ORDERS);
        awaitStatus(ORDERS, 200);
        expect(COUPONS, "CUSTOMER", 403);
    }

    @Test
    void ownersNeedNoPermission() throws Exception {
        for (String url : new String[] {ORDERS, SALES, COUPONS}) {
            expect(url, "SELLER", 200);
        }
    }

    private void change(int second, ShopPermission... permissions) {
        Instant at = start.plusSeconds(second);
        kafkaTemplate
                .send(
                        ShopStaffChangedEvent.TOPIC,
                        person,
                        jsonMapper.writeValueAsString(new EventEnvelope<>(
                                UUID.randomUUID(),
                                ShopStaffChangedEvent.TOPIC,
                                1,
                                at,
                                null,
                                new ShopStaffChangedEvent(person, owner, Set.of(permissions), at))))
                .join();
    }

    private void awaitStatus(String url, int status) {
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> expect(url, "CUSTOMER", status));
    }

    private void expect(String url, String role, int status) throws Exception {
        mockMvc.perform(get(url).with(jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role))
                        .jwt(token -> token.subject(person))))
                .andExpect(status().is(status));
    }
}
