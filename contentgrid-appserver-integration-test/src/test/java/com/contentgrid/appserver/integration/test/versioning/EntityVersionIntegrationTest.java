package com.contentgrid.appserver.integration.test.versioning;

import static org.assertj.core.api.Assertions.assertThat;

import com.contentgrid.appserver.integration.test.fixture.invoicing.InvoicingApiApplication;
import com.contentgrid.appserver.security.authority.GatewayAuthClaimNames;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.OctetSequenceKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.output.Slf4jLogConsumer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Checks the version history endpoints against a real HTTP server and a real OPA policy that is pulled as a bundle.
 * <p>
 * The policy of this test only allows a user to touch company invoices of their own company. It is applied to the
 * current row and to the historical snapshot separately, which is what makes a revision that belonged to a former
 * owner unreadable once the invoice is transferred.
 */
@Testcontainers
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "contentgrid.events.rabbitmq.enabled=false",
        "contentgrid.thunx.abac.source=opa",
        "opa.query=data.contentgrid.appserver.allow == true",
        "management.endpoints.web.exposure.include=*",
        // The application model is part of the blueprint artifact, next to the rego policy of this test
        "contentgrid.appserver.blueprint-artifact.location=classpath:versioning-blueprint",
})
@ContextConfiguration(classes = {InvoicingApiApplication.class, EntityVersionIntegrationTest.JwtConfiguration.class})
class EntityVersionIntegrationTest {

    private static final Logger logger = LoggerFactory.getLogger(EntityVersionIntegrationTest.class);

    private static final String ISSUER = "https://tenant.example.com";

    private static final byte[] DOCUMENT_A = "content of invoice document A".getBytes(StandardCharsets.UTF_8);

    private static final JsonMapper JSON = new JsonMapper();

    /**
     * Fixed so it can be handed to OPA before the application binds it. OPA retries its bundle poll, so it
     * tolerates the port not listening yet when the container starts.
     */
    private static final int MANAGEMENT_PORT = freePort();

    static {
        // Makes the host's management port reachable from inside the OPA container as host.testcontainers.internal.
        org.testcontainers.Testcontainers.exposeHostPorts(MANAGEMENT_PORT);
    }

    @Container
    static GenericContainer<?> opa = new GenericContainer<>("openpolicyagent/opa:1.15.2-static")
            .withCopyToContainer(Transferable.of("""
                    services:
                      - name: appserver
                        url: http://host.testcontainers.internal:%d/actuator
                    bundles:
                      contentgrid:
                        service: appserver
                        resource: policybundle
                        polling:
                          min_delay_seconds: 1
                          max_delay_seconds: 10
                    """.formatted(MANAGEMENT_PORT)), "/config.yaml")
            .withCommand("run", "--server", "--log-format=json-pretty", "--set=decision_logs.console=true",
                    "--config-file=/config.yaml", "--addr", "0.0.0.0:8181")
            .withExposedPorts(8181)
            .withLogConsumer(new Slf4jLogConsumer(logger))
            // Only wait for health, not bundles since bundles requires the appserver application
            .waitingFor(Wait.forHttp("/health").forPort(8181));

    @DynamicPropertySource
    static void opaProperties(DynamicPropertyRegistry registry) {
        registry.add("opa.service.url",
                () -> "http://%s:%d".formatted(opa.getHost(), opa.getMappedPort(8181)));
        registry.add("management.server.port", () -> MANAGEMENT_PORT);
    }

    @LocalServerPort
    private int port;

    @Autowired
    private JwtEncoder jwtEncoder;

    @AutoClose
    private final HttpClient httpClient = HttpClient.newHttpClient();

    /**
     * Waits until OPA reports every configured bundle as activated, which it can only do once it has pulled
     * the bundle from {@code /actuator/policybundle}. This cannot be the container's wait strategy: the
     * application only starts after the container does, so the container would never become ready.
     */
    @BeforeEach
    void awaitBundleActivation() {
        Awaitility.await("OPA to activate the bundle pulled from the policy bundle endpoint")
                .atMost(Duration.ofSeconds(30))
                .pollInterval(Duration.ofMillis(800))
                .until(() -> bundlesAreActivated(httpClient));
    }

    @Test
    void currentOwnerOnlySeesTheRevisionsThatMatchTheirOwnAccess() throws Exception {
        var formerOwner = token("acme-user", "acme");
        var owner = token("other-user", "other");
        var transferAdmin = token("platform-admin", "platform", "role", "admin");

        var invoiceId = createCompanyInvoice(formerOwner, "INV-1001", "2025-11", "acme");
        putDocument(formerOwner, invoiceId, "invoice-a.pdf", DOCUMENT_A);
        transferCompanyInvoice(transferAdmin, invoiceId, "other");

        var history = historyOf(owner, invoiceId);

        // Revisions 1 and 2 belonged to the former owner: neither their labels nor their files may leak
        assertThat(revisionNumbers(history)).containsExactly(3L);
        assertThat(labels(history)).containsExactly("Metadata updated");
        assertThat(history.at("/page/total_items_exact").asInt()).isEqualTo(1);
        assertThat(history.at("/_links/cg:current-version/href").asText())
                .endsWith("/company-invoices/%s/.versions/3".formatted(invoiceId));

        assertThat(send("GET", versionUrl(invoiceId, 3), owner, null, null, Map.of()).statusCode()).isEqualTo(200);
        assertThat(send("GET", versionUrl(invoiceId, 1), owner, null, null, Map.of()).statusCode()).isEqualTo(404);
        assertThat(send("GET", versionUrl(invoiceId, 2), owner, null, null, Map.of()).statusCode()).isEqualTo(404);

        var currentFile = send("GET", versionUrl(invoiceId, 3) + "/content/document", owner, null, null, Map.of());
        assertThat(currentFile.statusCode()).isEqualTo(200);
        assertThat(currentFile.body()).isEqualTo(DOCUMENT_A);
        assertThat(currentFile.headers().firstValue(HttpHeaders.CONTENT_TYPE)).contains("application/pdf");

        // The file of a revision that the caller may not read is not served, not even as a fallback
        var hiddenFile = send("GET", versionUrl(invoiceId, 2) + "/content/document", owner, null, null, Map.of());
        assertThat(hiddenFile.statusCode()).isEqualTo(404);
        assertThat(new String(hiddenFile.body(), StandardCharsets.UTF_8)).doesNotContain("invoice document A");
    }

    @Test
    void formerOwnerLosesTheCurrentItemAndAllHistory() throws Exception {
        var formerOwner = token("acme-user", "acme");
        var owner = token("other-user", "other");
        var transferAdmin = token("platform-admin", "platform", "role", "admin");

        var invoiceId = createCompanyInvoice(formerOwner, "INV-1002", "2025-11", "acme");
        putDocument(formerOwner, invoiceId, "invoice-a.pdf", DOCUMENT_A);
        transferCompanyInvoice(transferAdmin, invoiceId, "other");

        // The current item is excluded by the residual predicate, like it is for the normal item endpoint
        assertThat(send("GET", "/company-invoices/" + invoiceId, formerOwner, null, null, Map.of()).statusCode())
                .isEqualTo(403);

        var history = historyOf(formerOwner, invoiceId);
        assertThat(history.at("/_embedded/cg:version").size()).isZero();
        assertThat(history.at("/page/total_items_exact").asInt()).isZero();
        assertThat(history.at("/_links/cg:current-version").isMissingNode()).isTrue();
        assertThat(history.toString()).doesNotContain("Created").doesNotContain("File replaced");

        assertThat(send("GET", versionUrl(invoiceId, 1), formerOwner, null, null, Map.of()).statusCode())
                .isEqualTo(404);
        assertThat(send("GET", versionUrl(invoiceId, 2) + "/content/document", formerOwner, null, null, Map.of())
                .statusCode()).isEqualTo(404);

        // The new owner can still read the revision that belongs to them, so the data was not lost
        assertThat(send("GET", versionUrl(invoiceId, 3), owner, null, null, Map.of()).statusCode()).isEqualTo(200);
    }

    @Test
    void unauthenticatedRequestsAreRejected() throws Exception {
        var owner = token("other-user", "other");
        var invoiceId = createCompanyInvoice(owner, "INV-1003", "2025-11", "other");

        assertThat(send("GET", historyUrl(invoiceId), null, null, null, Map.of()).statusCode()).isEqualTo(401);
        assertThat(send("GET", versionUrl(invoiceId, 1), null, null, null, Map.of()).statusCode()).isEqualTo(401);
    }

    private String token(String subject, String company, String... additionalClaims) {
        var principalClaims = new java.util.HashMap<String, Object>(Map.of(
                GatewayAuthClaimNames.KIND, GatewayAuthClaimNames.KIND_USER,
                "iss", ISSUER,
                "sub", subject,
                "company", company
        ));
        for (int i = 0; i + 1 < additionalClaims.length; i += 2) {
            principalClaims.put(additionalClaims[i], additionalClaims[i + 1]);
        }

        var claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(subject)
                .claim(GatewayAuthClaimNames.AUTH_KIND, GatewayAuthClaimNames.AUTH_KIND_USER)
                .claim(GatewayAuthClaimNames.AUTH_PRINCIPAL, principalClaims)
                .build();
        return jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    private String historyUrl(String invoiceId) {
        return "/company-invoices/" + invoiceId + "/.versions";
    }

    private String versionUrl(String invoiceId, long revisionNumber) {
        return historyUrl(invoiceId) + "/" + revisionNumber;
    }

    private String createCompanyInvoice(String token, String number, String billingMonth, String company)
            throws Exception {
        var response = send("POST", "/company-invoices", token, "application/json", """
                {
                    "number": "%s",
                    "billing_month": "%s",
                    "company": "%s"
                }
                """.formatted(number, billingMonth, company).getBytes(StandardCharsets.UTF_8), Map.of());

        assertThat(response.statusCode()).isEqualTo(201);

        var location = response.headers().firstValue(HttpHeaders.LOCATION).orElseThrow();
        return location.substring(location.lastIndexOf('/') + 1);
    }

    private void putDocument(String token, String invoiceId, String filename, byte[] content) throws Exception {
        var response = send("PUT", "/company-invoices/%s/document".formatted(invoiceId), token,
                "application/pdf", content,
                Map.of(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"%s\"".formatted(filename)));

        assertThat(response.statusCode()).isEqualTo(204);
    }

    private void transferCompanyInvoice(String token, String invoiceId, String company) throws Exception {
        var response = send("PATCH", "/company-invoices/%s".formatted(invoiceId), token, "application/json", """
                {
                    "company": "%s"
                }
                """.formatted(company).getBytes(StandardCharsets.UTF_8), Map.of());

        assertThat(response.statusCode()).isEqualTo(204);
    }

    private JsonNode historyOf(String token, String invoiceId) throws Exception {
        var response = send("GET", historyUrl(invoiceId), token, null, null, Map.of());
        assertThat(response.statusCode()).isEqualTo(200);
        return JSON.readTree(response.body());
    }

    private static List<Long> revisionNumbers(JsonNode history) {
        var versions = history.at("/_embedded/cg:version");
        if (versions.isMissingNode()) {
            return List.of();
        }
        return StreamSupport.stream(versions.spliterator(), false)
                .map(version -> version.get("revisionNumber").asLong())
                .toList();
    }

    private static List<String> labels(JsonNode history) {
        var versions = history.at("/_embedded/cg:version");
        if (versions.isMissingNode()) {
            return List.of();
        }
        return StreamSupport.stream(versions.spliterator(), false)
                .map(version -> version.get("label").asText())
                .toList();
    }

    private HttpResponse<byte[]> send(String method, String path, String token, String contentType, byte[] body,
            Map<String, String> headers) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://localhost:%d%s".formatted(port, path)))
                .header(HttpHeaders.ACCEPT, "application/hal+json")
                .method(method, body == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofByteArray(body));

        if (token != null) {
            builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        if (contentType != null) {
            builder.header(HttpHeaders.CONTENT_TYPE, contentType);
        }
        headers.forEach(builder::header);

        return httpClient.send(builder.build(), BodyHandlers.ofByteArray());
    }

    private static boolean bundlesAreActivated(HttpClient client) {
        try {
            return client.send(HttpRequest.newBuilder()
                    .uri(URI.create("http://%s:%d%s".formatted(opa.getHost(), opa.getMappedPort(8181),
                            "/health?bundles=true")))
                    .build(), BodyHandlers.discarding()).statusCode() == 200;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (IOException e) {
            return false;
        }
    }

    private static int freePort() {
        try (var socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException("no free port for the management server", e);
        }
    }

    /**
     * A resource server that accepts the HMAC-signed tokens that this test mints, so the test can make real HTTP
     * requests through the normal security filter chain.
     */
    @TestConfiguration(proxyBeanMethods = false)
    static class JwtConfiguration {

        private static final String SECRET = "entity-version-integration-test-signing-key";

        @Bean
        SecretKey jwtSecretKey() {
            return new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        }

        @Bean
        JwtEncoder jwtEncoder(SecretKey jwtSecretKey) {
            var jwk = new OctetSequenceKey.Builder(jwtSecretKey).algorithm(JWSAlgorithm.HS256).build();
            return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(jwk)));
        }

        @Bean
        JwtDecoder jwtDecoder(SecretKey jwtSecretKey) {
            return NimbusJwtDecoder.withSecretKey(jwtSecretKey).build();
        }
    }
}
