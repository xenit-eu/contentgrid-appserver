package com.contentgrid.appserver.security.opa.authorization;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Exercises the sidecar transport against a real HTTP server: the batch query has to reach
 * {@code /v1/compile} with the unchanged policy input, and a sidecar that cannot answer it must fail closed.
 */
class AppserverOpaBatchCompileClientTest {

    private static final String BATCH_QUERY = "data.contentgrid.appserver.hal_form_batch.v1[decision]";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final List<RecordedRequest> requests = new CopyOnWriteArrayList<>();

    private HttpServer server;
    private Response response;
    private AppserverOpaBatchCompileClient client;

    record RecordedRequest(String method, String path, String body) {

    }

    record Response(int status, String body) {

    }

    @BeforeEach
    void startSidecar() throws IOException {
        this.response = new Response(200, """
                {"result": {"queries": []}}
                """);
        this.server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        this.server.createContext("/", exchange -> {
            requests.add(new RecordedRequest(
                    exchange.getRequestMethod(),
                    exchange.getRequestURI().getPath(),
                    new String(exchange.getRequestBody().readAllBytes(), UTF_8)));
            var body = response.body().getBytes(UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(response.status(), body.length);
            try (var responseBody = exchange.getResponseBody()) {
                responseBody.write(body);
            }
        });
        this.server.start();
        this.client = new AppserverOpaBatchCompileClient(
                URI.create("http://localhost:%d".formatted(server.getAddress().getPort())));
    }

    @AfterEach
    void stopSidecar() {
        server.stop(0);
    }

    @Test
    void postsTheBatchQueryWithTheUnchangedPolicyInput() {
        response = new Response(200, fixture("batch-decisions.json"));
        var input = Map.<String, Object>of(
                "auth", Map.of("authenticated", true),
                "request", Map.of("method", "GET", "path", List.of("invoices"))
        );

        var decision = client.compile(input).join();

        assertThat(requests).singleElement().satisfies(request -> {
            assertThat(request.method()).isEqualTo("POST");
            assertThat(request.path()).isEqualTo("/v1/compile");
        });
        var body = readJson(requests.getFirst().body());
        assertThat(body.path("query").asText()).isEqualTo(BATCH_QUERY);
        assertThat(body.path("unknowns").toString())
                .as("only the row is unknown, exactly like the standard authorization query")
                .isEqualTo("[\"input.entity\"]");
        assertThat(body.path("input")).isEqualTo(objectMapper.valueToTree(input));
        assertThat(decision.request().isAllowed()).isTrue();
        assertThat(decision.templates()).containsOnlyKeys("item:update", "relation:add:contacts");
    }

    @Test
    void resolvesTheCompileEndpointRelativeToTheConfiguredSidecar() throws IOException {
        var serviceUrl = "http://localhost:%d/".formatted(server.getAddress().getPort());

        var decision = new AppserverOpaBatchCompileClient(URI.create(serviceUrl))
                .compile(Map.of("auth", Map.of(), "request", Map.of()))
                .join();

        assertThat(requests).singleElement()
                .extracting(RecordedRequest::path)
                .isEqualTo("/v1/compile");
        assertThat(decision.request().isAllowed()).isFalse();
    }

    @Test
    void failsClosedWhenTheSidecarRejectsTheCompile() {
        response = new Response(503, "");

        assertThatThrownBy(() -> client.compile(Map.of("auth", Map.of(), "request", Map.of())).join())
                .hasRootCauseInstanceOf(UnusablePolicyDecisionException.class)
                .hasMessageContaining("503");
    }

    @Test
    void failsClosedWhenTheSidecarAnswersWithSomethingElseThanJson() {
        response = new Response(200, "<html>not json</html>");

        assertThatThrownBy(() -> client.compile(Map.of("auth", Map.of(), "request", Map.of())).join())
                .hasRootCauseInstanceOf(UnusablePolicyDecisionException.class);
    }

    private JsonNode readJson(String json) {
        try {
            return objectMapper.readTree(json);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String fixture(String name) {
        try (InputStream stream = AppserverOpaBatchCompileClientTest.class.getResourceAsStream("/opa/" + name)) {
            return new String(stream.readAllBytes(), UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
