package com.contentgrid.appserver.integration.test.opa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.contentgrid.appserver.integration.test.fixture.invoicing.InvoicingApiApplication;
import com.contentgrid.appserver.security.authority.GatewayAuthClaimNames;
import com.contentgrid.appserver.security.authority.GatewayJwtAuthenticationDetailsConverter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.hateoas.MediaTypes;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.util.UriTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * A policy bundle without {@code hal_form_permissions} still authorizes the actual request but must not advertise
 * item mutation forms: the adapter has no capability branch to answer, and missing permissions fail closed instead
 * of falling back to unrestricted templates. Profile forms are not policy-gated and stay unchanged.
 */
@Testcontainers
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "contentgrid.events.rabbitmq.enabled=false",
        "contentgrid.thunx.abac.source=opa",
        "opa.query=data.contentgrid.appserver.allow == true",
        "contentgrid.appserver.blueprint-artifact.location=classpath:legacy-blueprint",
        "management.endpoints.web.exposure.include=*",
})
@ContextConfiguration(classes = {
        InvoicingApiApplication.class,
        OpaNoOpJwtDecoderConfiguration.class,
})
@AutoConfigureMockMvc(printOnlyOnFailure = false)
class OpaLegacyPolicyBundleTest {

    private static final String JWT_ISSUER = "https://tenant.example.com";

    private static final int MANAGEMENT_PORT = OpaSidecar.freePort();

    static {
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

    @BeforeEach
    void awaitBundleActivation() {
        OpaSidecar.awaitBundlesActivated(opa);
    }

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void requestIsAuthorizedButItemFormsAreNotAdvertised() throws Exception {
        var customerId = createCustomer("BE-LEGACY");

        var item = getJson(get("/customers/{id}", customerId)
                .accept(MediaTypes.HAL_FORMS_JSON)
                .with(jwt("reader")));
        assertThat(templateKeys(item))
                .as("without capability rules there is no verified item mutation template")
                .isEmpty();
        assertThat(item.path("_links").path("self").path("href").asText()).isNotBlank();

        var list = getJson(get("/customers")
                .accept(MediaTypes.HAL_FORMS_JSON)
                .with(jwt("reader")));
        assertThat(templateKeys(list.path("_embedded").path("item").get(0))).isEmpty();
    }

    @Test
    void createSucceedsWithoutAdvertisingItemForms() throws Exception {
        var response = mockMvc.perform(post("/customers")
                        .accept(MediaTypes.HAL_FORMS_JSON)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "vat": "BE-LEGACY-CREATE"
                                }
                                """)
                        .with(jwt("writer")))
                .andExpect(status().isCreated())
                .andReturn();
        assertThat(templateKeys(objectMapper.readTree(response.getResponse().getContentAsString()))).isEmpty();
    }

    @Test
    void profileFormsAreNotPolicyGated() throws Exception {
        var profile = getJson(get("/profile/customers")
                .accept(MediaTypes.HAL_FORMS_JSON)
                .with(jwt("reader")));

        var templates = profile.path("_templates");
        assertThat(templates.has("create-form")).isTrue();
        assertThat(templates.has("search")).isTrue();
    }

    private JsonNode getJson(MockHttpServletRequestBuilder request)
            throws Exception {
        var result = mockMvc.perform(request).andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private UUID createCustomer(String vat) throws Exception {
        var response = mockMvc.perform(post("/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "vat": "%s"
                                }
                                """.formatted(vat))
                        .with(jwt("seed")))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse();
        var matches = new UriTemplate("{scheme}://{host}/customers/{id}")
                .match(Objects.requireNonNull(response.getHeader(HttpHeaders.LOCATION)));
        return UUID.fromString(matches.get("id"));
    }

    private static Set<String> templateKeys(JsonNode item) {
        var templates = item.path("_templates");
        var keys = new LinkedHashSet<String>();
        if (templates.isObject()) {
            templates.fieldNames().forEachRemaining(keys::add);
        }
        return keys;
    }

    private static JwtRequestPostProcessor jwt(String subject) {
        var principalClaims = new LinkedHashMap<String, Object>();
        principalClaims.put(GatewayAuthClaimNames.KIND, GatewayAuthClaimNames.KIND_USER);
        principalClaims.put("iss", JWT_ISSUER);
        principalClaims.put("sub", subject);
        return SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(builder -> builder
                        .subject(subject)
                        .issuer(JWT_ISSUER)
                        .claim(GatewayAuthClaimNames.AUTH_KIND, GatewayAuthClaimNames.AUTH_KIND_USER)
                        .claim(GatewayAuthClaimNames.AUTH_PRINCIPAL, principalClaims))
                .authorities(new GatewayJwtAuthenticationDetailsConverter());
    }
}
