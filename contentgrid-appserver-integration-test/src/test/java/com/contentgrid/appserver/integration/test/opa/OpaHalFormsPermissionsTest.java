package com.contentgrid.appserver.integration.test.opa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.contentgrid.appserver.domain.values.EntityId;
import com.contentgrid.appserver.integration.test.fixture.invoicing.InvoicingApi;
import com.contentgrid.appserver.integration.test.fixture.invoicing.InvoicingApiApplication;
import com.contentgrid.appserver.security.authority.GatewayAuthClaimNames;
import com.contentgrid.appserver.security.authority.GatewayJwtAuthenticationDetailsConverter;
import com.contentgrid.appserver.security.opa.authorization.AppserverOpaBatchCompileClient;
import com.contentgrid.appserver.security.opa.authorization.BatchDecision;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import org.jooq.ExecuteContext;
import org.jooq.ExecuteListener;
import org.jooq.ExecuteListenerProvider;
import org.jooq.impl.DefaultExecuteListenerProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.hateoas.MediaTypes;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.util.UriTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Exercises Tasks 1-5 against a real OPA sidecar, the real policy bundle endpoint, MockMvc and PostgreSQL.
 * <p>
 * The policy fixture makes the important capabilities independent: an item delete that compares the row id to a
 * caller claim, an item update that is guarded by a tenant header, a relation whose clear action is not granted, and
 * relation-dependent item update for create responses. The batch client counts compiles and a jOOQ listener counts
 * statements, so the tests can prove one compile per request and no permission-only SQL work.
 */
@Testcontainers
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "contentgrid.events.rabbitmq.enabled=false",
        "contentgrid.thunx.abac.source=opa",
        "opa.query=data.contentgrid.appserver.allow == true",
        "management.endpoints.web.exposure.include=*",
})
@ContextConfiguration(classes = {
        InvoicingApiApplication.class,
        OpaNoOpJwtDecoderConfiguration.class,
        OpaHalFormsPermissionsTest.CountingConfiguration.class,
})
@AutoConfigureMockMvc(printOnlyOnFailure = false)
class OpaHalFormsPermissionsTest {

    private static final String JWT_ISSUER = "https://tenant.example.com";

    /**
     * Fixed so it can be handed to OPA before the application binds it. OPA retries its bundle poll, so it tolerates
     * the port not listening yet when the container starts.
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

    @BeforeEach
    void awaitBundleActivation() {
        OpaSidecar.awaitBundlesActivated(opa);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private InvoicingApi invoicingApi;

    @Autowired
    private CountingBatchCompileClient batchCompileClient;

    @Autowired
    private SqlStatements sqlStatements;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @AfterEach
    void cleanupTestData() {
        invoicingApi.deleteAll();
    }

    @Test
    void itemFormsFollowTheRowIdAndRelationCapabilities() throws Exception {
        var deletable = createCustomer("BE-DELETE", 50);
        var other = createCustomer("BE-OTHER", 50);
        resetCounters();

        var deletableItem = itemJson("customers", deletable, jwt("alice", deletable), Map.of("x-tenant", "acme"));
        assertThat(templateKeys(deletableItem))
                .as("update is allowed, delete is bound to this row id, and clear is not granted")
                .containsExactlyInAnyOrder("default", "delete", "add-invoices");
        assertThat(batchCompileClient.compileCount()).isEqualTo(1);

        var otherItem = itemJson("customers", other, jwt("alice", deletable), Map.of("x-tenant", "acme"));
        assertThat(templateKeys(otherItem))
                .as("the same caller may not delete a different row")
                .containsExactlyInAnyOrder("default", "add-invoices");
    }

    @Test
    void listFormsAreRestrictedPerRowInOneCompile() throws Exception {
        var deletable = createCustomer("BE-LIST-DELETE", 50);
        var other = createCustomer("BE-LIST-OTHER", 50);
        resetCounters();

        var result = mockMvc.perform(get("/customers")
                        .accept(MediaTypes.HAL_FORMS_JSON)
                        .header("x-tenant", "acme")
                        .param("_size", "100")
                        .with(jwt("alice", deletable)))
                .andExpect(status().isOk())
                .andReturn();

        var templatesByVat = templatesByVat(result);
        assertThat(templatesByVat.get("BE-LIST-DELETE"))
                .containsExactlyInAnyOrder("default", "delete", "add-invoices");
        assertThat(templatesByVat.get("BE-LIST-OTHER"))
                .containsExactlyInAnyOrder("default", "add-invoices");
        assertThat(batchCompileClient.compileCount())
                .as("one compile answers every embedded item of the page")
                .isEqualTo(1);
    }

    @Test
    void tenantHeaderGuardsTheUpdateCapability() throws Exception {
        var customer = createCustomer("BE-TENANT", 50);
        resetCounters();

        var withoutTenant = itemJson("customers", customer, jwt("alice", customer), Map.of());
        assertThat(templateKeys(withoutTenant))
                .as("delete is verified by the row id, update needs the tenant header")
                .containsExactly("delete");

        var withoutDeleteClaim = itemJson("customers", customer, jwt("alice"), Map.of("x-tenant", "acme"));
        assertThat(templateKeys(withoutDeleteClaim))
                .containsExactlyInAnyOrder("default", "add-invoices");
    }

    @Test
    void unreadableAndMissingRowsKeepTheirOwnStatuses() throws Exception {
        var unreadable = createCustomer("BE-UNREADABLE", 500);
        resetCounters();

        mockMvc.perform(get("/customers/{id}", unreadable)
                        .accept(MediaTypes.HAL_FORMS_JSON)
                        .with(jwt("reader")))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/customers/{id}", UUID.randomUUID())
                        .accept(MediaTypes.HAL_FORMS_JSON)
                        .with(jwt("reader")))
                .andExpect(status().isNotFound());
    }

    @Test
    void unsupportedAndUnknownOptionalDecisionsDoNotLeakIntoFormsOrAccess() throws Exception {
        var customer = createCustomer("BE-OPTIONAL", 50);
        var order = invoicingApi.createOrder(EntityId.of(customer))
                .getIdentity().getEntityId().getValue();
        var invoice = invoicingApi.createInvoice("X-1", true, false,
                        EntityId.of(customer), Set.of())
                .getIdentity().getEntityId().getValue();
        resetCounters();

        var orderItem = itemJson("orders", order, jwt("alice", customer), Map.of());
        assertThat(templateKeys(orderItem))
                .as("the relation-dependent update is advertised; the SQL-unknown set action is not")
                .containsExactly("default");

        var invoiceItem = itemJson("invoices", invoice, jwt("alice", customer), Map.of());
        assertThat(templateKeys(invoiceItem))
                .as("an unsupported optional residual is not advertised, and the read itself still succeeds")
                .isEmpty();

        var customerItem = itemJson("customers", customer, jwt("alice", customer), Map.of("x-tenant", "acme"));
        assertThat(templateKeys(customerItem))
                .as("an action label no template consumes is ignored")
                .containsExactlyInAnyOrder("default", "delete", "add-invoices");
    }

    @Test
    void advertisedFormStillNeedsTheMutationItselfToBeAuthorized() throws Exception {
        var customer = createCustomer("BE-DENIED-WRITE", 50);
        resetCounters();

        var advertised = itemJson("customers", customer, jwt("alice", customer), Map.of());
        assertThat(templateKeys(advertised)).contains("delete");

        mockMvc.perform(delete("/customers/{id}", customer).with(jwt("alice", customer)))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/customers/{id}", customer)
                        .header("x-delete-token", "yes")
                        .with(jwt("alice", customer)))
                .andExpect(status().isNoContent());
    }

    @Test
    void createFormSeesFinalizedRelationsWithoutExtraStatements() throws Exception {
        var customer = createCustomer("BE-CREATE", 50);
        resetCounters();

        var withCustomer = createOrder(customer, MediaTypes.HAL_FORMS_JSON);
        assertThat(templateKeys(withCustomer))
                .as("the post-insert permission read sees the relation created after the insert")
                .containsExactly("default");
        assertThat(sqlStatements.statements())
                .as("the projection is part of the post-insert read")
                .anySatisfy(sql -> assertThat(sql).contains("_template_permission_"));
        assertThat(batchCompileClient.compileCount()).isEqualTo(1);

        var withoutCustomer = createOrder(null, MediaTypes.HAL_FORMS_JSON);
        assertThat(templateKeys(withoutCustomer))
                .as("without the relation, the relation-dependent update is not advertised")
                .isEmpty();

        resetCounters();
        createOrder(customer, MediaTypes.HAL_JSON);
        var legacyStatementCount = sqlStatements.statements().size();
        assertThat(batchCompileClient.compileCount())
                .as("plain HAL keeps the standard authorization path")
                .isZero();

        resetCounters();
        createOrder(customer, MediaTypes.HAL_FORMS_JSON);
        assertThat(sqlStatements.statements())
                .as("the create with permission projection runs the same statements as the legacy create")
                .hasSize(legacyStatementCount);
        assertThat(batchCompileClient.compileCount()).isEqualTo(1);
    }

    @Test
    void pageSizeDoesNotChangeTheCompileCountAndOnlyTheExistingCountQueryDiffers() throws Exception {
        var deletable = createCustomer("BE-BUDGET-1", 50);
        createCustomer("BE-BUDGET-2", 50);

        var singlePage = budget(get("/customers").param("_size", "1"), MediaTypes.HAL_FORMS_JSON, deletable);
        assertThat(singlePage.compiles()).isEqualTo(1);
        assertThat(singlePage.statements()).anySatisfy(sql -> assertThat(sql).startsWith("select count("));

        var singleLegacyPage = budget(get("/customers").param("_size", "1"), MediaTypes.HAL_JSON, deletable);
        assertThat(singleLegacyPage.compiles()).isZero();
        assertThat(singlePage.statements())
                .as("a page of one item has no permission-only SQL beyond the legacy count query")
                .hasSameSizeAs(singleLegacyPage.statements());

        var fullPage = budget(get("/customers").param("_size", "100"), MediaTypes.HAL_FORMS_JSON, deletable);
        assertThat(fullPage.compiles()).isEqualTo(1);
        assertThat(fullPage.statements()).noneMatch(sql -> sql.startsWith("select count("));
        assertThat(fullPage.statements())
                .as("the full page executes the same statements as plain HAL")
                .anySatisfy(sql -> assertThat(sql).contains("_template_permission_"));
        assertThat(fullPage.statements()).hasSize(1);

        var fullLegacyPage = budget(get("/customers").param("_size", "100"), MediaTypes.HAL_JSON, deletable);
        assertThat(fullLegacyPage.compiles()).isZero();
        assertThat(fullPage.statements()).hasSameSizeAs(fullLegacyPage.statements());
    }

    @Test
    void unchangedRowGetsAFreshRepresentationWhenTheVisibleTemplatesChange() throws Exception {
        var customer = createCustomer("BE-ETAG", 50);
        resetCounters();

        var first = mockMvc.perform(get("/customers/{id}", customer)
                        .accept(MediaTypes.HAL_FORMS_JSON)
                        .header("x-tenant", "acme")
                        .with(jwt("alice", customer)))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "private"))
                .andExpect(header().string(HttpHeaders.VARY, HttpHeaders.ACCEPT))
                .andReturn();
        var firstEtag = first.getResponse().getHeader(HttpHeaders.ETAG);
        assertThat(templateKeys(objectMapper.readTree(first.getResponse().getContentAsString())))
                .containsExactlyInAnyOrder("default", "delete", "add-invoices");

        var second = mockMvc.perform(get("/customers/{id}", customer)
                        .accept(MediaTypes.HAL_FORMS_JSON)
                        .header(HttpHeaders.IF_NONE_MATCH, firstEtag)
                        .with(jwt("bob")))
                .andExpect(status().isOk())
                .andReturn();
        var secondEtag = second.getResponse().getHeader(HttpHeaders.ETAG);
        assertThat(secondEtag)
                .as("the row is unchanged, but the visible templates are not")
                .isNotEqualTo(firstEtag);
        assertThat(templateKeys(objectMapper.readTree(second.getResponse().getContentAsString()))).isEmpty();

        mockMvc.perform(get("/customers/{id}", customer)
                        .accept(MediaTypes.HAL_FORMS_JSON)
                        .header(HttpHeaders.IF_NONE_MATCH, secondEtag)
                        .with(jwt("bob")))
                .andExpect(status().isNotModified())
                .andExpect(header().string(HttpHeaders.ETAG, secondEtag));
    }

    private JsonNode itemJson(String pathSegment, UUID id, JwtRequestPostProcessor jwt,
            Map<String, String> headers) throws Exception {
        var request = get("/" + pathSegment + "/{id}", id).accept(MediaTypes.HAL_FORMS_JSON).with(jwt);
        headers.forEach(request::header);
        var result = mockMvc.perform(request).andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private Map<String, Set<String>> templatesByVat(MvcResult result) throws Exception {
        var items = objectMapper.readTree(result.getResponse().getContentAsString())
                .path("_embedded").path("item");
        var templatesByVat = new LinkedHashMap<String, Set<String>>();
        items.forEach(item -> templatesByVat.put(item.path("vat").asText(), templateKeys(item)));
        return templatesByVat;
    }

    private static Set<String> templateKeys(JsonNode item) {
        var templates = item.path("_templates");
        var keys = new LinkedHashSet<String>();
        if (templates.isObject()) {
            templates.fieldNames().forEachRemaining(keys::add);
        }
        return Collections.unmodifiableSet(keys);
    }

    private UUID createCustomer(String vat, long totalSpend) throws Exception {
        var response = mockMvc.perform(post("/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "vat": "%s",
                                    "total_spend": %d
                                }
                                """.formatted(vat, totalSpend))
                        .with(jwt("seed")))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse();
        return idFromLocation(response.getHeader(HttpHeaders.LOCATION), "customers");
    }

    private JsonNode createOrder(UUID customer, MediaType accept) throws Exception {
        var body = customer == null
                ? "{}"
                : """
                        {
                            "customer": "http://localhost/customers/%s"
                        }
                        """.formatted(customer);
        var result = mockMvc.perform(post("/orders")
                        .accept(accept)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .with(jwt("alice")))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private record RequestBudget(int compiles, List<String> statements) {

    }

    private RequestBudget budget(MockHttpServletRequestBuilder request,
            MediaType accept, UUID deletable) throws Exception {
        resetCounters();
        mockMvc.perform(request.accept(accept)
                        .header("x-tenant", "acme")
                        .with(jwt("alice", deletable)))
                .andExpect(status().isOk());
        return new RequestBudget(batchCompileClient.compileCount(), sqlStatements.statements());
    }

    private void resetCounters() {
        batchCompileClient.reset();
        sqlStatements.reset();
    }

    private static UUID idFromLocation(String location, String pathSegment) {
        var matches = new UriTemplate("{scheme}://{host}/" + pathSegment + "/{id}")
                .match(Objects.requireNonNull(location));
        return UUID.fromString(matches.get("id"));
    }

    private static JwtRequestPostProcessor jwt(String subject) {
        return jwt(subject, null);
    }

    private static JwtRequestPostProcessor jwt(String subject, UUID deletableId) {
        var principalClaims = new LinkedHashMap<String, Object>();
        principalClaims.put(GatewayAuthClaimNames.KIND, GatewayAuthClaimNames.KIND_USER);
        principalClaims.put("iss", JWT_ISSUER);
        principalClaims.put("sub", subject);
        if (deletableId != null) {
            principalClaims.put("deletable_id", deletableId.toString());
        }
        return SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(builder -> builder
                        .subject(subject)
                        .issuer(JWT_ISSUER)
                        .claim(GatewayAuthClaimNames.AUTH_KIND, GatewayAuthClaimNames.AUTH_KIND_USER)
                        .claim(GatewayAuthClaimNames.AUTH_PRINCIPAL, principalClaims))
                .authorities(new GatewayJwtAuthenticationDetailsConverter());
    }

    /**
     * Replaces the batch client with a counting proxy and appends a jOOQ listener that records executed SQL.
     */
    @TestConfiguration(proxyBeanMethods = false)
    static class CountingConfiguration {

        @Bean
        CountingBatchCompileClient appserverOpaBatchCompileClient(
                @Value("${opa.service.url}") String serviceUrl) {
            return new CountingBatchCompileClient(URI.create(serviceUrl));
        }

        @Bean
        SqlStatements sqlStatements() {
            return new SqlStatements();
        }

        @Bean
        ExecuteListenerProvider sqlStatementsExecuteListenerProvider(SqlStatements sqlStatements) {
            return new DefaultExecuteListenerProvider(new ExecuteListener() {
                @Override
                public void executeStart(ExecuteContext ctx) {
                    if (ctx.sql() != null) {
                        sqlStatements.record(ctx.sql());
                    }
                }
            });
        }
    }

    static final class CountingBatchCompileClient extends AppserverOpaBatchCompileClient {

        private final AtomicInteger compiles = new AtomicInteger();

        CountingBatchCompileClient(URI serviceUrl) {
            super(serviceUrl);
        }

        @Override
        public CompletableFuture<BatchDecision> compile(Map<String, Object> input) {
            compiles.incrementAndGet();
            return super.compile(input);
        }

        int compileCount() {
            return compiles.get();
        }

        void reset() {
            compiles.set(0);
        }
    }

    static final class SqlStatements {

        private final List<String> statements = Collections.synchronizedList(new ArrayList<>());

        void record(String sql) {
            statements.add(sql);
        }

        void reset() {
            statements.clear();
        }

        List<String> statements() {
            return List.copyOf(statements);
        }
    }
}
