package com.contentgrid.appserver.integration.test.opa;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import org.awaitility.Awaitility;
import org.slf4j.LoggerFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.output.Slf4jLogConsumer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;

/**
 * The OPA sidecar used by the integration tests: it pulls the policy bundle from the appserver management port and
 * exposes the standard OPA HTTP API. The image can be selected with the {@code opa.test.image} system property or the
 * {@code OPA_TEST_IMAGE} environment variable, so the same tests can run against every supported OPA version.
 */
final class OpaSidecar {

    private static final String DEFAULT_IMAGE = "openpolicyagent/opa:1.15.2-static";

    private OpaSidecar() {
    }

    static String image() {
        return System.getProperty("opa.test.image",
                System.getenv().getOrDefault("OPA_TEST_IMAGE", DEFAULT_IMAGE));
    }

    static GenericContainer<?> container(int managementPort) {
        return new GenericContainer<>(image())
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
                        """.formatted(managementPort)), "/config.yaml")
                .withCommand("run", "--server", "--log-format=json-pretty",
                        "--set=decision_logs.console=true",
                        "--config-file=/config.yaml", "--addr", "0.0.0.0:8181")
                .withExposedPorts(8181)
                .withLogConsumer(new Slf4jLogConsumer(LoggerFactory.getLogger(OpaSidecar.class)))
                // Only wait for health, not bundles since bundles requires the appserver application
                .waitingFor(Wait.forHttp("/health").forPort(8181));
    }

    /**
     * Waits until OPA reports every configured bundle as activated, which it can only do once it has pulled the
     * bundle from {@code /actuator/policybundle}. This cannot be the container's wait strategy: the application only
     * starts after the container does, so the container would never become ready.
     */
    static void awaitBundlesActivated(GenericContainer<?> opa) {
        try (var client = HttpClient.newHttpClient()) {
            Awaitility.await("OPA to activate the bundle pulled from the policy bundle endpoint")
                    .atMost(Duration.ofSeconds(10))
                    .pollInterval(Duration.ofMillis(800))
                    .until(() -> bundlesAreActivated(opa, client));
        }
    }

    private static boolean bundlesAreActivated(GenericContainer<?> opa, HttpClient client) {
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

    static int freePort() {
        try (var socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException("no free port for the management server", e);
        }
    }
}
