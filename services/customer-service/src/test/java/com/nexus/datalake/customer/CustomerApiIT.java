package com.nexus.datalake.customer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;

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
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * customer-service end to end against a real PostgreSQL, set up exactly like the
 * `sources` compose profile: same image, and the same roles script
 * (infrastructure/postgres/init/01-roles.sh). So Flyway really runs as crm_owner, the
 * service really runs as crm_app, and the default privileges are exercised.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CustomerApiIT {

    /** Keep in step with infrastructure/compose/sources.yml and infrastructure/VERSIONS.md. */
    private static final DockerImageName POSTGRES_IMAGE = DockerImageName
            .parse("postgres:17-alpine@sha256:69bacad2d537e24ac7f3e54cf875c3f0c2e8a985a40db3f63d27ab777748cd67")
            .asCompatibleSubstituteFor("postgres");

    private static final Path ROLES_SCRIPT = Path.of("..", "..", "infrastructure", "postgres", "init", "01-roles.sh");

    private static final String SIMULATOR_KEY = "it-simulator-key";

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE)
            .withDatabaseName("crm_db")
            .withUsername("postgres")
            .withPassword("it-superuser")
            .withEnv(Map.of("EDL_ROLE_PREFIX", "crm", "EDL_OWNER_PASSWORD", "it-owner",
                    "EDL_APP_PASSWORD", "it-app", "EDL_EXTRACT_PASSWORD", "it-extract"))
            .withCopyFileToContainer(MountableFile.forHostPath(ROLES_SCRIPT, 0755),
                    "/docker-entrypoint-initdb.d/01-roles.sh");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", () -> "crm_app");
        registry.add("spring.datasource.password", () -> "it-app");
        registry.add("spring.flyway.user", () -> "crm_owner");
        registry.add("spring.flyway.password", () -> "it-owner");
        registry.add("nexus.security.api-keys.simulator", () -> SIMULATOR_KEY);
    }

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;    // connected as crm_app, like a legacy-path writer with DML rights

    private RestClient client;

    @BeforeEach
    void setUp() {
        this.client = RestClient.builder()
                .baseUrl("http://127.0.0.1:" + this.port)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "ApiKey " + SIMULATOR_KEY)
                .defaultStatusHandler(status -> true, (request, response) -> { })   // assert statuses ourselves
                .build();
    }

    @Test
    void customerLifecycleThroughTheApi() {
        ResponseEntity<String> created = post("""
                {"firstName": "Ada", "lastName": "Lovelace", "email": " ADA@Example.com ",
                 "countryCode": "GB", "registrationDate": "2026-12-01"}""");
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode body = json(created);
        long id = body.get("customerId").asLong();
        Instant createdAt = Instant.parse(body.get("createdAt").asString());
        Instant firstUpdatedAt = Instant.parse(body.get("updatedAt").asString());
        assertThat(created.getHeaders().getLocation()).hasToString("http://127.0.0.1:" + this.port + "/v1/customers/" + id);
        // v1 stores the email exactly as given: not trimmed, not lower-cased (§4.2).
        assertThat(body.get("email").asString()).isEqualTo(" ADA@Example.com ");
        assertThat(firstUpdatedAt).isEqualTo(createdAt);

        ResponseEntity<String> patched = this.client.patch().uri("/v1/customers/{id}", id)
                .contentType(MediaType.APPLICATION_JSON).body("""
                        {"city": "London"}""").retrieve().toEntity(String.class);
        assertThat(patched.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode patchedBody = json(patched);
        assertThat(patchedBody.get("city").asString()).isEqualTo("London");
        assertThat(patchedBody.get("firstName").asString()).isEqualTo("Ada");
        // updated_at comes from the database trigger, read back after the update.
        assertThat(Instant.parse(patchedBody.get("updatedAt").asString())).isAfter(firstUpdatedAt);
        assertThat(Instant.parse(patchedBody.get("createdAt").asString())).isEqualTo(createdAt);

        assertThat(this.client.delete().uri("/v1/customers/{id}", id).retrieve().toBodilessEntity().getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(get(id).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(this.client.delete().uri("/v1/customers/{id}", id).retrieve().toBodilessEntity().getStatusCode())
                .as("delete is idempotent").isEqualTo(HttpStatus.NO_CONTENT);

        // Soft delete: the row stays, with deleted_at set, and updated_at moved again so
        // incremental extraction picks the deletion up (ADR-011, §5.1).
        Map<String, Object> row = this.jdbc.queryForMap(
                "SELECT deleted_at, updated_at > ? AS moved FROM customers WHERE customer_id = ?",
                java.sql.Timestamp.from(firstUpdatedAt), id);
        assertThat(row.get("deleted_at")).isNotNull();
        assertThat(row.get("moved")).isEqualTo(true);
    }

    @Test
    void triggerMaintainsUpdatedAtForLegacyPathWrites() {
        // The legacy import path (§4.6.8) writes SQL directly; the trigger must still move
        // the watermark column, and an INSERT may carry historical timestamps.
        Long id = this.jdbc.queryForObject("""
                INSERT INTO customers (first_name, last_name, registration_date, created_at, updated_at)
                VALUES ('Old', 'Import', DATE '2019-03-01', TIMESTAMPTZ '2019-03-01 09:00Z', TIMESTAMPTZ '2019-03-01 09:00Z')
                RETURNING customer_id""", Long.class);
        assertThat(this.jdbc.queryForObject("SELECT updated_at FROM customers WHERE customer_id = ?",
                java.sql.Timestamp.class, id).toInstant()).isEqualTo(Instant.parse("2019-03-01T09:00:00Z"));

        this.jdbc.update("UPDATE customers SET city = 'Leeds' WHERE customer_id = ?", id);

        Instant updatedAt = this.jdbc.queryForObject("SELECT updated_at FROM customers WHERE customer_id = ?",
                java.sql.Timestamp.class, id).toInstant();
        assertThat(updatedAt).isAfter(Instant.parse("2026-01-01T00:00:00Z"));
    }

    @Test
    void serviceRoleCannotChangeTheSchema() {
        assertThatThrownBy(() -> this.jdbc.execute("ALTER TABLE customers ADD COLUMN sneaky INT"))
                .rootCause().hasMessageContaining("must be owner");
    }

    @Test
    void missingCustomerIsProblemJson() {
        ResponseEntity<String> response = get(999_999);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(json(response).get("title").asString()).isEqualTo("Customer not found");
    }

    @Test
    void healthAndMetricsAreOpenButTheApiIsNot() {
        RestClient anonymous = RestClient.builder().baseUrl("http://127.0.0.1:" + this.port)
                .defaultStatusHandler(status -> true, (request, response) -> { }).build();

        ResponseEntity<String> readiness = anonymous.get().uri("/actuator/health/readiness").retrieve()
                .toEntity(String.class);
        assertThat(readiness.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(readiness.getBody()).contains("\"UP\"");

        get(1); // make sure at least one request metric exists
        assertThat(anonymous.get().uri("/actuator/prometheus").retrieve().body(String.class))
                .contains("http_server_requests_seconds");

        assertThat(anonymous.get().uri("/v1/customers/1").retrieve().toBodilessEntity().getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(anonymous.get().uri("/actuator/env").retrieve().toBodilessEntity().getStatusCode())
                .as("unexposed actuator endpoints stay closed").isIn(HttpStatus.UNAUTHORIZED, HttpStatus.NOT_FOUND);
    }

    /**
     * Exports the OpenAPI document (§15.4.3). CI diffs it against contracts/ (§14).
     */
    @Test
    void exportsOpenApiSpec() throws IOException {
        RestClient anonymous = RestClient.create("http://127.0.0.1:" + this.port);   // docs need no key
        // Bytes, not String: the YAML response has no charset, and decoding it with the
        // HTTP default (ISO-8859-1) would corrupt non-ASCII characters.
        byte[] spec = anonymous.get().uri("/v3/api-docs.yaml").retrieve().body(byte[].class);
        assertThat(new String(spec, StandardCharsets.UTF_8)).contains("/v1/customers", "/v1/customers/{customerId}",
                "title: customer-service API", "§4.2");

        Path target = Path.of("target", "openapi", "customer-service-v1.yaml");
        Files.createDirectories(target.getParent());
        Files.write(target, spec);
    }

    private ResponseEntity<String> post(String body) {
        return this.client.post().uri("/v1/customers").contentType(MediaType.APPLICATION_JSON).body(body)
                .retrieve().toEntity(String.class);
    }

    private ResponseEntity<String> get(long id) {
        return this.client.get().uri("/v1/customers/{id}", id).retrieve().toEntity(String.class);
    }

    private JsonNode json(ResponseEntity<String> response) {
        return this.objectMapper.readTree(response.getBody());
    }
}
