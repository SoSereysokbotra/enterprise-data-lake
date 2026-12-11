package com.nexus.datalake.payment;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * payment-service against a real PostgreSQL configured like the `sources` profile's
 * payment-db (same image, same roles script, wal_level=logical).
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PaymentApiIT {

    /** Keep in step with infrastructure/compose/sources.yml and infrastructure/VERSIONS.md. */
    private static final DockerImageName POSTGRES_IMAGE = DockerImageName
            .parse("postgres:17-alpine@sha256:69bacad2d537e24ac7f3e54cf875c3f0c2e8a985a40db3f63d27ab777748cd67")
            .asCompatibleSubstituteFor("postgres");

    private static final Path ROLES_SCRIPT = Path.of("..", "..", "infrastructure", "postgres", "init", "01-roles.sh");

    private static final String SIMULATOR_KEY = "it-simulator-key";

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE)
            .withDatabaseName("payment_db")
            .withUsername("postgres")
            .withPassword("it-superuser")
            .withCommand("postgres", "-c", "wal_level=logical", "-c", "max_replication_slots=4",
                    "-c", "max_wal_senders=4", "-c", "fsync=off")
            .withEnv(Map.of("EDL_ROLE_PREFIX", "payment", "EDL_OWNER_PASSWORD", "it-owner",
                    "EDL_APP_PASSWORD", "it-app", "EDL_EXTRACT_PASSWORD", "it-extract"))
            .withCopyFileToContainer(MountableFile.forHostPath(ROLES_SCRIPT, 0755),
                    "/docker-entrypoint-initdb.d/01-roles.sh");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", () -> "payment_app");
        registry.add("spring.datasource.password", () -> "it-app");
        registry.add("spring.flyway.user", () -> "payment_owner");
        registry.add("spring.flyway.password", () -> "it-owner");
        registry.add("nexus.security.api-keys.simulator", () -> SIMULATOR_KEY);
    }

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    private RestClient client;

    @BeforeEach
    void setUp() {
        this.client = RestClient.builder()
                .baseUrl("http://127.0.0.1:" + this.port)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "ApiKey " + SIMULATOR_KEY)
                .defaultStatusHandler(status -> true, (request, response) -> { })
                .build();
    }

    @Test
    void billCompleteRefund() {
        JsonNode billed = json(bill());
        long id = billed.get("paymentId").asLong();
        assertThat(billed.get("status").asString()).isEqualTo("PENDING");
        assertThat(billed.get("currency").asString()).isEqualTo("USD");
        assertThat(billed.get("paymentDate").isNull()).isTrue();

        assertThat(action(id, "refund", null).getStatusCode()).as("refund before completion")
                .isEqualTo(HttpStatus.CONFLICT);

        JsonNode completed = json(action(id, "complete", "{\"method\": \"DIRECT_DEBIT\"}"));
        assertThat(completed.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(completed.get("method").asString()).isEqualTo("DIRECT_DEBIT");
        assertThat(completed.get("paymentDate").isNull()).isFalse();
        JsonNode stored = json(this.client.get().uri("/v1/payments/{id}", id).retrieve().toEntity(String.class));
        assertThat(stored.get("paymentDate").asString()).as("the returned time is the stored time")
                .isEqualTo(completed.get("paymentDate").asString());

        ResponseEntity<String> again = action(id, "complete", "{\"method\": \"CARD\"}");
        assertThat(again.getStatusCode()).as("never completed twice").isEqualTo(HttpStatus.CONFLICT);
        assertThat(json(again).get("detail").asString()).isEqualTo("Payment " + id + " cannot move from COMPLETED to COMPLETED");

        assertThat(json(action(id, "refund", null)).get("status").asString()).isEqualTo("REFUNDED");
    }

    @Test
    void failedPaymentCanBeCollectedLater() {
        long id = json(bill()).get("paymentId").asLong();

        assertThat(json(action(id, "fail", null)).get("status").asString()).isEqualTo("FAILED");
        assertThat(json(action(id, "complete", "{\"method\": \"CARD\"}")).get("status").asString())
                .isEqualTo("COMPLETED");
    }

    @Test
    void concurrentCompletionsLetExactlyOneWin() throws Exception {
        long id = json(bill()).get("paymentId").asLong();

        List<Callable<HttpStatusCode>> racers = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            racers.add(() -> action(id, "complete", "{\"method\": \"CARD\"}").getStatusCode());
        }
        List<HttpStatusCode> outcomes = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(racers.size())) {
            for (Future<HttpStatusCode> outcome : pool.invokeAll(racers)) {
                outcomes.add(outcome.get());
            }
        }
        assertThat(outcomes).filteredOn(status -> status.equals(HttpStatus.OK)).hasSize(1);
        assertThat(outcomes).filteredOn(status -> status.equals(HttpStatus.CONFLICT)).hasSize(4);
    }

    @Test
    void tableIsReadyForTableCdc() {
        // REPLICA IDENTITY FULL ('f'): update/delete events carry the full before-image (§4.4).
        assertThat(this.jdbc.queryForObject("SELECT relreplident FROM pg_class WHERE relname = 'payments'",
                String.class)).isEqualTo("f");
        assertThat(this.jdbc.queryForObject("SHOW wal_level", String.class)).isEqualTo("logical");
    }

    @Test
    void exportsOpenApiSpec() throws IOException {
        byte[] spec = RestClient.create("http://127.0.0.1:" + this.port).get().uri("/v3/api-docs.yaml")
                .retrieve().body(byte[].class);
        assertThat(new String(spec, StandardCharsets.UTF_8))
                .contains("/v1/payments", "/v1/payments/{paymentId}/complete", "title: payment-service API");

        Path target = Path.of("target", "openapi", "payment-service-v1.yaml");
        Files.createDirectories(target.getParent());
        Files.write(target, spec);
    }

    private ResponseEntity<String> bill() {
        return this.client.post().uri("/v1/payments").contentType(MediaType.APPLICATION_JSON).body("""
                {"policyId": 7, "customerId": 42, "amount": 99.90, "dueDate": "2027-01-01"}""")
                .retrieve().toEntity(String.class);
    }

    private ResponseEntity<String> action(long id, String verb, String body) {
        RestClient.RequestBodySpec request = this.client.post().uri("/v1/payments/{id}/{verb}", id, verb)
                .contentType(MediaType.APPLICATION_JSON);
        if (body != null) {
            request.body(body);
        }
        return request.retrieve().toEntity(String.class);
    }

    private JsonNode json(ResponseEntity<String> response) {
        return this.objectMapper.readTree(response.getBody());
    }
}
