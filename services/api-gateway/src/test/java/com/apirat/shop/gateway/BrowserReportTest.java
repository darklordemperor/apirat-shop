package com.apirat.shop.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.csrf;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.springSecurity;

import io.micrometer.core.instrument.MeterRegistry;
import java.util.Collection;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest
@ActiveProfiles("local")
@Import(GatewayTestConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class BrowserReportTest {

    @Autowired
    private ApplicationContext applicationContext;

    @Autowired
    private MeterRegistry meters;

    private WebTestClient client;

    @BeforeEach
    void setUp() {
        client = WebTestClient.bindToApplicationContext(applicationContext)
                .apply(springSecurity())
                .configureClient()
                .build();
    }

    @Test
    void errorsAndSpeedOfAVisitorAreCounted(CapturedOutput output) {
        assertThat(send("203.0.113.7", """
                {"page": "products/:slug",
                 "vitals": [{"name": "LCP", "value": 1234.5}, {"name": "CLS", "value": 0.02},
                            {"name": "MADE_UP", "value": 1}, {"name": "INP", "value": -5}],
                 "failures": [{"page": "cart", "message": "x is undefined\\n2026-12-24 ERROR a made up line", "stack": null}]}
                """)).isEqualTo(204);

        assertThat(meters.get("apirat.browser.vital")
                        .tag("page", "products/:slug")
                        .tag("name", "LCP")
                        .timer()
                        .totalTime(TimeUnit.MILLISECONDS))
                .isEqualTo(1234.5);
        assertThat(meters.get("apirat.browser.layout.shift")
                        .tag("page", "products/:slug")
                        .summary()
                        .count())
                .isEqualTo(1);
        assertThat(meters.find("apirat.browser.vital").tag("name", "INP").timer())
                .isNull();
        assertThat(meters.find("apirat.browser.vital").tag("name", "MADE_UP").timer())
                .isNull();
        assertThat(meters.get("apirat.browser.errors")
                        .tag("page", "cart")
                        .counter()
                        .count())
                .isEqualTo(1);
        assertThat(output).contains("Browser error on cart: x is undefined 2026-12-24 ERROR a made up line");
    }

    @Test
    void madeUpPagesCannotFillTheMetrics() {
        for (int i = 0; i < 120; i++) {
            send("198.51.100." + i, "{\"page\": \"page-" + i + "\", \"vitals\": [{\"name\": \"FCP\", \"value\": 10}]}");
        }
        assertThat(send("203.0.113.8", "{\"page\": \"<script>\", \"vitals\": null}"))
                .isEqualTo(204);

        Collection<?> pages =
                meters.find("apirat.browser.vital").tag("name", "FCP").timers();
        assertThat(pages).hasSizeLessThanOrEqualTo(80);
    }

    @Test
    void aBrowserThatFailsAgainAndAgainIsStopped() {
        String address = "2001:db8::" + UUID.randomUUID().toString().substring(0, 4);
        assertThat(IntStream.range(0, 40).map(i -> send(address, "{\"page\": \"cart\"}")))
                .startsWith(204, 204)
                .contains(429);
    }

    @Test
    void anotherWebsiteCannotReport() {
        client.post()
                .uri("/api/v1/browser-reports")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{}")
                .exchange()
                .expectStatus()
                .isForbidden();
    }

    private int send(String address, String body) {
        return client.mutateWith(csrf())
                .post()
                .uri("/api/v1/browser-reports")
                .header("X-Forwarded-For", address)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .exchange()
                .returnResult(Void.class)
                .getStatus()
                .value();
    }
}
