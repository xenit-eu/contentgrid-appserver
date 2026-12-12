package com.contentgrid.appserver.integration.test.opa;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.contentgrid.appserver.integration.test.fixture.invoicing.InvoicingApi;
import com.contentgrid.appserver.integration.test.fixture.invoicing.InvoicingApiApplication;
import com.contentgrid.appserver.security.authority.GatewayAuthClaimNames;
import com.contentgrid.appserver.security.authority.GatewayJwtAuthenticationDetailsConverter;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.util.UriTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "contentgrid.events.rabbitmq.enabled=false",
        "contentgrid.thunx.abac.source=opa",
        "opa.query=data.contentgrid.appserver.allow == true",
        "management.endpoints.web.exposure.include=*",
})
@ContextConfiguration(classes = {InvoicingApiApplication.class, OpaNoOpJwtDecoderConfiguration.class})
@AutoConfigureMockMvc(printOnlyOnFailure = false)
class OpaResidualAuthorizationTest {

    private static final String JWT_ISSUER = "https://tenant.example.com";

    /**
     * Fixed so it can be handed to OPA before the application binds it. OPA retries its bundle poll, so it
     * tolerates the port not listening yet when the container starts.
     */
    private static final int MANAGEMENT_PORT = OpaSidecar.freePort();

    static {
        // Makes the host's management port reachable from inside the OPA container as host.testcontainers.internal.
        org.testcontainers.Testcontainers.exposeHostPorts(MANAGEMENT_PORT);
    }

    @Container
    static GenericContainer<?> opa = OpaSidecar.container(MANAGEMENT_PORT);

    @DynamicPropertySource
    static void opaProperties(DynamicPropertyRegistry registry) {
        registry.add("opa.service.url",
                () -> "http://%s:%d".formatted(opa.getHost(), opa.getMappedPort(8181)));
        registry.add("management.server.port", () -> MANAGEMENT_PORT);
    }

    /**
     * Waits until OPA reports every configured bundle as activated, which it can only do once it has pulled
     * the bundle from {@code /actuator/policybundle}. This cannot be the container's wait strategy: the
     * application only starts after the container does, so the container would never become ready.
     * <p>
     * This is {@code @BeforeEach} rather than {@code @BeforeAll} because the spring context is created during
     * test instance post-processing, which runs after {@code @BeforeAll}. Only the first call actually waits.
     */
    @BeforeEach
    void awaitBundleActivation() {
        OpaSidecar.awaitBundlesActivated(opa);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private InvoicingApi invoicingApi;

    @AfterEach
    void cleanupTestData() {
        invoicingApi.deleteAll();
    }

    private JwtRequestPostProcessor jwtRequestProcessor(String subject) {
        return SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(builder -> builder
                        .subject(subject)
                        .issuer(JWT_ISSUER)
                        .claim(GatewayAuthClaimNames.AUTH_KIND, GatewayAuthClaimNames.AUTH_KIND_USER)
                        .claim(GatewayAuthClaimNames.AUTH_PRINCIPAL, Map.of(
                                GatewayAuthClaimNames.KIND, GatewayAuthClaimNames.KIND_USER,
                                "iss", JWT_ISSUER,
                                "sub", subject
                        )))
                .authorities(new GatewayJwtAuthenticationDetailsConverter());
    }

    private UUID createCustomer(String vat, long totalSpend) throws Exception {
        var response = mockMvc.perform(post("/customers")
                        .with(jwtRequestProcessor("creator"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "vat": "%s",
                                    "total_spend": %d
                                }
                                """.formatted(vat, totalSpend)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse();

        var location = Objects.requireNonNull(response.getHeader(HttpHeaders.LOCATION));
        var matches = new UriTemplate("{scheme}://{host}/customers/{id}").match(location);
        return UUID.fromString(matches.get("id"));
    }

    @Test
    void listCustomers_returnsOnlyRowsMatchingResidualPredicate() throws Exception {
        var matchingVat = "BE0000000001";
        var nonMatchingVat = "BE0000000002";
        createCustomer(matchingVat, 50);
        createCustomer(nonMatchingVat, 500);

        mockMvc.perform(get("/customers").with(jwtRequestProcessor("reader")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.total_items_exact").value(1))
                .andExpect(jsonPath("$._embedded.['item'].length()").value(1))
                .andExpect(jsonPath("$._embedded.['item'][0].vat").value(matchingVat));
    }

    @Test
    void getCustomerById_matchingResidualPredicate_returnsHttp200() throws Exception {
        var matchingId = createCustomer("BE0000000003", 100);

        mockMvc.perform(get("/customers/{id}", matchingId).with(jwtRequestProcessor("reader")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vat").value("BE0000000003"));
    }

    @Test
    void getCustomerById_notMatchingResidualPredicate_returnsHttp403() throws Exception {
        // The row exists (unlike a genuinely unknown id, which the query engine reports as 404), but the
        // residual predicate excludes it: JOOQQueryEngine#findById fetches by primary key regardless of the
        // predicate and evaluates it as a computed "_allow_read" select column, throwing
        // PermissionDeniedException (-> 403) rather than treating it as not-found when that column is false.
        var nonMatchingId = createCustomer("BE0000000004", 500);

        mockMvc.perform(get("/customers/{id}", nonMatchingId).with(jwtRequestProcessor("reader")))
                .andExpect(status().isForbidden());
    }

    @Test
    void listCustomers_withoutAuthentication_isRejected() throws Exception {
        createCustomer("BE0000000005", 50);

        mockMvc.perform(get("/customers"))
                .andExpect(status().isUnauthorized());
    }

}
