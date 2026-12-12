package com.contentgrid.appserver.security.opa.authorization;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.time.Duration;

/**
 * Submits the batch query of the bundled HAL-FORMS adapter to the OPA sidecar.
 * <p>
 * The batch query answers the decision for the actual request and the template capabilities that policy
 * permits in one {@code /v1/compile}, so authorization and template permissions cost one policy evaluation.
 * The input is the unchanged policy input of the standard authorization and only {@code input.entity} is
 * unknown, exactly like the standard query.
 * <p>
 * The response is read as a raw JSON tree instead of through {@code OpaClient}: the pinned opa-java-client
 * deserializes into its own query AST, which drops the evaluation context ({@code negated}, {@code with}) that
 * {@link OpaBatchDecisionDecoder} has to reject explicitly instead of treating it as a grant.
 */
public class AppserverOpaBatchCompileClient {

    /**
     * The batch query the bundled {@code hal-form-decisions.rego} adapter answers in sidecar mode.
     */
    static final String BATCH_QUERY = "data.contentgrid.appserver.hal_form_batch.v1[decision]";

    private static final List<String> UNKNOWNS = List.of("input.entity");

    /**
     * Matches the connect timeout the OPA client of the standard authorization is built with.
     */
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);

    private final URI compileEndpoint;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final OpaBatchDecisionDecoder decoder = new OpaBatchDecisionDecoder();

    /**
     * @param serviceUrl the url of the OPA sidecar, as configured through {@code opa.service.url}
     */
    public AppserverOpaBatchCompileClient(URI serviceUrl) {
        Objects.requireNonNull(serviceUrl, "serviceUrl");
        var baseUrl = serviceUrl.toString().endsWith("/") ? serviceUrl : URI.create(serviceUrl + "/");
        this.compileEndpoint = baseUrl.resolve("v1/compile");
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .build();
    }

    /**
     * @param input the unchanged policy input of the standard authorization
     */
    public CompletableFuture<BatchDecision> compile(Map<String, Object> input) {
        Objects.requireNonNull(input, "input");

        var request = HttpRequest.newBuilder(compileEndpoint)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody(input)))
                .build();

        return httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenApply(this::decoded);
    }

    private String requestBody(Map<String, Object> input) {
        try {
            return objectMapper.writeValueAsString(Map.of(
                    "query", BATCH_QUERY,
                    "input", input,
                    "unknowns", UNKNOWNS
            ));
        } catch (JsonProcessingException e) {
            // the policy input holds caller data, so the parser message is not repeated in the reason
            throw new UnusablePolicyDecisionException("the policy input cannot be submitted to the batch compile");
        }
    }

    private BatchDecision decoded(HttpResponse<String> response) {
        if (response.statusCode() != 200) {
            throw new UnusablePolicyDecisionException(
                    "the policy batch compile failed with HTTP status " + response.statusCode());
        }
        try {
            return decoder.decode(objectMapper.readTree(response.body()));
        } catch (JsonProcessingException e) {
            throw new UnusablePolicyDecisionException("the policy batch compile response is not a JSON document");
        }
    }
}
