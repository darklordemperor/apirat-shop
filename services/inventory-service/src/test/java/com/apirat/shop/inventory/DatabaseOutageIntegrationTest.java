package com.apirat.shop.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.apirat.shop.contracts.events.EventEnvelope;
import com.apirat.shop.contracts.events.VariantCreatedEvent;
import eu.rekawek.toxiproxy.Proxy;
import eu.rekawek.toxiproxy.ToxiproxyClient;
import eu.rekawek.toxiproxy.model.ToxicDirection;
import java.io.IOException;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.Network;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.toxiproxy.ToxiproxyContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.json.JsonMapper;

/**
 * What happens when the database is slow, silent or gone. All services share the settings (database.yml); this one
 * stands for them. Its connections go through Toxiproxy, which can cut them or let nothing through.
 */
@SpringBootTest(properties = "spring.datasource.hikari.data-source-properties.socketTimeout=6")
@AutoConfigureMockMvc
@Import(DatabaseOutageIntegrationTest.KafkaOnly.class)
class DatabaseOutageIntegrationTest {

    private static final Network NETWORK = Network.newNetwork();
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
                    DockerImageName.parse("postgres:18-alpine"))
            .withNetwork(NETWORK)
            .withNetworkAliases("postgres");
    private static final ToxiproxyContainer TOXIPROXY =
            new ToxiproxyContainer(DockerImageName.parse("ghcr.io/shopify/toxiproxy:2.12.0")).withNetwork(NETWORK);
    private static Proxy database;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private DataSource pool;

    @Autowired
    private Flyway flyway;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private JsonMapper jsonMapper;

    @TestConfiguration(proxyBeanMethods = false)
    static class KafkaOnly {

        @Bean
        @ServiceConnection
        KafkaContainer kafkaContainer() {
            return new KafkaContainer(DockerImageName.parse("apache/kafka:3.9.2"));
        }
    }

    @DynamicPropertySource
    static void databaseBehindProxy(DynamicPropertyRegistry registry) throws IOException {
        POSTGRES.start();
        TOXIPROXY.start();
        database = new ToxiproxyClient(TOXIPROXY.getHost(), TOXIPROXY.getControlPort())
                .createProxy("postgres", "0.0.0.0:8666", "postgres:5432");
        registry.add(
                "spring.datasource.url",
                () -> "jdbc:postgresql://%s:%d/%s"
                        .formatted(TOXIPROXY.getHost(), TOXIPROXY.getMappedPort(8666), POSTGRES.getDatabaseName()));
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @AfterEach
    void heal() throws IOException {
        for (var toxic : database.toxics().getAll()) {
            toxic.remove();
        }
        database.enable();
        await().atMost(Duration.ofSeconds(30))
                .ignoreExceptions()
                .until(() -> jdbcClient.sql("SELECT 1").query(Integer.class).single() == 1);
    }

    @Test
    void aRequestGetsAnAnswerSoonWhenTheDatabaseIsGoneOrSilent() throws Exception {
        database.disable();
        assertUnavailable(askForStock());

        database.enable();
        await().atMost(Duration.ofSeconds(30)).until(() -> askForStock().getStatus() == 200);

        // The connections stay open, but nothing arrives any more
        database.toxics().timeout("silent", ToxicDirection.UPSTREAM, 0);
        assertUnavailable(askForStock());
    }

    @Test
    void aStatementEndsWhenTheDatabaseFallsSilentMeanwhile() {
        CompletableFuture<Void> cut = CompletableFuture.runAsync(() -> {
            try {
                Thread.sleep(500);
                database.toxics().timeout("silent", ToxicDirection.DOWNSTREAM, 0);
            } catch (IOException | InterruptedException ex) {
                throw new IllegalStateException(ex);
            }
        });
        assertTimeoutPreemptively(
                Duration.ofSeconds(12),
                () -> assertThatThrownBy(() -> jdbcClient
                                .sql("SELECT 1 FROM pg_sleep(2)")
                                .query(Integer.class)
                                .single())
                        .isInstanceOf(DataAccessException.class));
        cut.join();
    }

    @Test
    void nobodyWaitsLongForARowThatSomebodyElseHolds() {
        UUID variant = UUID.randomUUID();
        jdbcClient
                .sql("INSERT INTO processed_events (event_id, event_type, processed_at) VALUES (:id, 'lock', now())")
                .param("id", variant)
                .update();
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        String lock = "SELECT event_id FROM processed_events WHERE event_id = :id FOR UPDATE";

        transaction.executeWithoutResult(outer -> {
            jdbcClient.sql(lock).param("id", variant).query(UUID.class).single();
            CompletableFuture<UUID> other = CompletableFuture.supplyAsync(() -> transaction.execute(inner ->
                    jdbcClient.sql(lock).param("id", variant).query(UUID.class).single()));
            assertTimeoutPreemptively(
                    Duration.ofSeconds(8),
                    () -> assertThatThrownBy(other::join).rootCause().hasMessageContaining("lock timeout"));
        });
    }

    @Test
    void onlyMigrationsMayTakeAsLongAsTheyNeed() throws SQLException {
        assertThat(setting(pool, "statement_timeout")).isEqualTo("30s");
        assertThat(setting(pool, "lock_timeout")).isEqualTo("4s");
        assertThat(setting(flyway.getConfiguration().getDataSource(), "statement_timeout"))
                .isEqualTo("0");
    }

    @Test
    void anEventWaitsForTheDatabaseAndIsNotLost() throws Exception {
        UUID variant = UUID.randomUUID();
        database.disable();
        kafkaTemplate
                .send(
                        VariantCreatedEvent.TOPIC,
                        variant.toString(),
                        jsonMapper.writeValueAsString(new EventEnvelope<>(
                                UUID.randomUUID(),
                                VariantCreatedEvent.TOPIC,
                                1,
                                Instant.now(),
                                null,
                                new VariantCreatedEvent(
                                        variant,
                                        UUID.randomUUID(),
                                        UUID.randomUUID(),
                                        "seller",
                                        "SKU",
                                        3,
                                        Instant.now()))))
                .get();
        Thread.sleep(5_000);
        database.enable();

        await().atMost(Duration.ofSeconds(40))
                .ignoreExceptions()
                .untilAsserted(() -> assertThat(jdbcClient
                                .sql("SELECT on_hand FROM stock_items WHERE variant_id = :id")
                                .param("id", variant)
                                .query(Integer.class)
                                .optional())
                        .contains(3));
        assertThat(jdbcClient
                        .sql("SELECT count(*) FROM dead_letters")
                        .query(Long.class)
                        .single())
                .isZero();
    }

    private MockHttpServletResponse askForStock() {
        return assertTimeoutPreemptively(
                Duration.ofSeconds(12),
                () -> mockMvc.perform(get("/api/v1/inventory/availability")
                                .param("variantIds", UUID.randomUUID().toString()))
                        .andReturn()
                        .getResponse());
    }

    private static void assertUnavailable(MockHttpServletResponse response) throws Exception {
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getHeader("Retry-After")).isNotBlank();
        assertThat(response.getContentAsString())
                .contains("errors/database-unavailable")
                .doesNotContain("JDBC");
    }

    private static String setting(DataSource dataSource, String name) throws SQLException {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement();
                ResultSet result = statement.executeQuery("SHOW " + name)) {
            result.next();
            return result.getString(1);
        }
    }
}
