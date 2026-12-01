package com.contentgrid.appserver.rest.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.contentgrid.appserver.application.model.Application;
import com.contentgrid.appserver.application.model.Constraint;
import com.contentgrid.appserver.application.model.Entity;
import com.contentgrid.appserver.application.model.attributes.ContentAttribute;
import com.contentgrid.appserver.application.model.attributes.SimpleAttribute;
import com.contentgrid.appserver.application.model.attributes.SimpleAttribute.Type;
import com.contentgrid.appserver.application.model.attributes.flags.ETagFlag;
import com.contentgrid.appserver.application.model.attributes.flags.ReadOnlyFlag;
import com.contentgrid.appserver.application.model.values.ApplicationName;
import com.contentgrid.appserver.application.model.values.AttributeName;
import com.contentgrid.appserver.application.model.values.ColumnName;
import com.contentgrid.appserver.application.model.values.EntityName;
import com.contentgrid.appserver.application.model.values.LinkName;
import com.contentgrid.appserver.application.model.values.PathSegmentName;
import com.contentgrid.appserver.application.model.values.TableName;
import com.contentgrid.appserver.contentstore.api.ContentStore;
import com.contentgrid.appserver.contentstore.impl.utils.testing.MockContentStore;
import com.contentgrid.appserver.domain.content.ContentStoreResolver;
import com.contentgrid.appserver.query.engine.api.TableCreator;
import com.contentgrid.appserver.registry.ApplicationResolver;
import com.contentgrid.appserver.registry.SingleApplicationResolver;
import com.contentgrid.appserver.rest.test.ProblemDetailsMockMvcMatchers;
import com.contentgrid.appserver.rest.test.TestApplication;
import com.contentgrid.appserver.rest.test.WithMockJwt;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Serves the version history and the historical binaries of an opted-in entity over HAL.
 * <p>
 * The revisions are created through the real write paths (entity creation, metadata update, and the standalone file
 * update endpoint) against a real PostgreSQL database. Authorization of the historical state is covered by
 * {@code EntityVersionIntegrationTest}, which runs against a real OPA policy.
 */
@SpringBootTest(classes = {TestApplication.class, EntityVersionRestControllerTest.VersionedApplicationConfiguration.class},
        properties = "spring.servlet.encoding.enabled=false")
@AutoConfigureMockMvc
@WithMockJwt
class EntityVersionRestControllerTest {

    private static final byte[] DOCUMENT_A = "content of invoice document A".getBytes(StandardCharsets.UTF_8);
    private static final byte[] DOCUMENT_B = "content of invoice document B".getBytes(StandardCharsets.UTF_8);
    private static final byte[] ATTACHMENT_C = "content of invoice attachment C".getBytes(StandardCharsets.UTF_8);

    private static final SimpleAttribute INVOICE_ID = SimpleAttribute.builder()
            .name(AttributeName.of("invoice_id"))
            .column(ColumnName.of("invoice_id"))
            .type(Type.UUID)
            .flag(ReadOnlyFlag.INSTANCE)
            .build();

    private static final SimpleAttribute INVOICE_VERSION = SimpleAttribute.builder()
            .name(AttributeName.of("_version"))
            .column(ColumnName.of("_version"))
            .type(Type.LONG)
            .flag(ETagFlag.INSTANCE)
            .build();

    private static final SimpleAttribute INVOICE_NUMBER = SimpleAttribute.builder()
            .name(AttributeName.of("number"))
            .column(ColumnName.of("number"))
            .type(Type.TEXT)
            .constraint(Constraint.required())
            .build();

    private static final SimpleAttribute INVOICE_BILLING_MONTH = SimpleAttribute.builder()
            .name(AttributeName.of("billing_month"))
            .column(ColumnName.of("billing_month"))
            .type(Type.TEXT)
            .build();

    private static final ContentAttribute INVOICE_DOCUMENT = ContentAttribute.builder()
            .name(AttributeName.of("document"))
            .pathSegment(PathSegmentName.of("document"))
            .linkName(LinkName.of("document"))
            .idColumn(ColumnName.of("document__id"))
            .filenameColumn(ColumnName.of("document__filename"))
            .mimetypeColumn(ColumnName.of("document__mimetype"))
            .lengthColumn(ColumnName.of("document__length"))
            .build();

    private static final ContentAttribute INVOICE_ATTACHMENT = ContentAttribute.builder()
            .name(AttributeName.of("attachment"))
            .pathSegment(PathSegmentName.of("attachment"))
            .linkName(LinkName.of("attachment"))
            .idColumn(ColumnName.of("attachment__id"))
            .filenameColumn(ColumnName.of("attachment__filename"))
            .mimetypeColumn(ColumnName.of("attachment__mimetype"))
            .lengthColumn(ColumnName.of("attachment__length"))
            .build();

    private static final Entity COMPANY_INVOICE = Entity.builder()
            .name(EntityName.of("company_invoice"))
            .table(TableName.of("company_invoice"))
            .pathSegment(PathSegmentName.of("company-invoices"))
            .linkName(LinkName.of("company-invoices"))
            .versioningEnabled(true)
            .primaryKey(INVOICE_ID)
            .attribute(INVOICE_NUMBER)
            .attribute(INVOICE_BILLING_MONTH)
            .attribute(INVOICE_VERSION)
            .attribute(INVOICE_DOCUMENT)
            .attribute(INVOICE_ATTACHMENT)
            .build();

    private static final SimpleAttribute NOTE_ID = SimpleAttribute.builder()
            .name(AttributeName.of("note_id"))
            .column(ColumnName.of("note_id"))
            .type(Type.UUID)
            .flag(ReadOnlyFlag.INSTANCE)
            .build();

    private static final SimpleAttribute NOTE_TEXT = SimpleAttribute.builder()
            .name(AttributeName.of("text"))
            .column(ColumnName.of("text"))
            .type(Type.TEXT)
            .build();

    private static final Entity EXPENSE_NOTE = Entity.builder()
            .name(EntityName.of("expense_note"))
            .table(TableName.of("expense_note"))
            .pathSegment(PathSegmentName.of("expense-notes"))
            .linkName(LinkName.of("expense-note"))
            .primaryKey(NOTE_ID)
            .attribute(NOTE_TEXT)
            .build();

    private static final Application APPLICATION = Application.builder()
            .name(ApplicationName.of("entity-version-application"))
            .entity(COMPANY_INVOICE)
            .entity(EXPENSE_NOTE)
            .build();

    @TestConfiguration(proxyBeanMethods = false)
    static class VersionedApplicationConfiguration {

        @Bean
        @Primary
        ApplicationResolver versionedApplicationResolver() {
            return new SingleApplicationResolver(APPLICATION);
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private TableCreator tableCreator;

    @MockitoBean
    private ContentStoreResolver contentStoreResolverMock;

    @AutoClose
    private final ContentStore realContentStore = new MockContentStore();

    @BeforeEach
    void setUp() {
        tableCreator.createTables(APPLICATION);
        var contentStoreSpy = Mockito.spy(realContentStore);
        Mockito.when(contentStoreResolverMock.resolve(Mockito.any())).thenReturn(contentStoreSpy);
    }

    @AfterEach
    void tearDown() {
        tableCreator.dropTables(APPLICATION);
    }

    private String createInvoice(String number, String billingMonth) throws Exception {
        var response = mockMvc.perform(post("/company-invoices")
                        .contentType("application/json")
                        .content("""
                                {
                                    "number": "%s",
                                    "billing_month": "%s"
                                }
                                """.formatted(number, billingMonth)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse();

        return jsonMapper.readTree(response.getContentAsString()).get("id").asText();
    }

    private void putContent(String invoiceId, String propertyName, String filename, String mimeType, byte[] bytes)
            throws Exception {
        mockMvc.perform(multipart(HttpMethod.PUT, "/company-invoices/{id}/{propertyName}", invoiceId, propertyName)
                        .file(new MockMultipartFile("file", filename, mimeType, bytes)))
                .andExpect(status().isNoContent());
    }

    private void patchBillingMonth(String invoiceId, String billingMonth) throws Exception {
        mockMvc.perform(patch("/company-invoices/{id}", invoiceId)
                        .contentType("application/json")
                        .content("""
                                {
                                    "billing_month": "%s"
                                }
                                """.formatted(billingMonth)))
                .andExpect(status().isNoContent());
    }

    /**
     * Creates an invoice with five revisions, created through the entity write path and the standalone file write path:
     * v1 {@code Created}, v2 {@code File replaced}, v3 {@code Metadata updated}, v4 {@code File replaced} and
     * v5 {@code File replaced}. The optional attachment only exists from v5 onwards.
     */
    private String createInvoiceWithRevisions() throws Exception {
        var invoiceId = createInvoice("INV-1001", "2025-11");
        putContent(invoiceId, "document", "invoice-a.pdf", "application/pdf", DOCUMENT_A);
        patchBillingMonth(invoiceId, "2025-12");
        putContent(invoiceId, "document", "invoice-b.pdf", "application/pdf", DOCUMENT_B);
        putContent(invoiceId, "attachment", "attachment-c.txt", "text/plain", ATTACHMENT_C);
        return invoiceId;
    }

    private String versionHistoryUrl(String invoiceId) {
        return "http://localhost/company-invoices/" + invoiceId + "/.versions";
    }

    private String versionUrl(String invoiceId, long revisionNumber) {
        return versionHistoryUrl(invoiceId) + "/" + revisionNumber;
    }

    private JsonNode getJson(String url) throws Exception {
        var response = mockMvc.perform(get(url))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse();
        return jsonMapper.readTree(response.getContentAsString());
    }

    @Nested
    class CurrentItemLinks {

        @Test
        void currentItemAdvertisesItsHistoryAndCurrentVersion() throws Exception {
            var invoiceId = createInvoiceWithRevisions();

            mockMvc.perform(get("/company-invoices/{id}", invoiceId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$._links['cg:version-history'].href", Matchers.is(versionHistoryUrl(invoiceId))))
                    .andExpect(jsonPath("$._links['cg:current-version'].href", Matchers.is(versionUrl(invoiceId, 5))));
        }

        @Test
        void unversionedItemAdvertisesNoHistory() throws Exception {
            var response = mockMvc.perform(post("/expense-notes")
                            .contentType("application/json")
                            .content("""
                                    {
                                        "text": "no history here"
                                    }
                                    """))
                    .andExpect(status().isCreated())
                    .andReturn()
                    .getResponse();
            var noteId = jsonMapper.readTree(response.getContentAsString()).get("id").asText();

            mockMvc.perform(get("/expense-notes/{id}", noteId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$._links['cg:version-history']").doesNotExist())
                    .andExpect(jsonPath("$._links['cg:current-version']").doesNotExist());
        }
    }

    @Nested
    class HistoryCollection {

        @Test
        void listsRevisionsNewestFirst() throws Exception {
            var invoiceId = createInvoiceWithRevisions();

            mockMvc.perform(get(versionHistoryUrl(invoiceId)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$._embedded['cg:version'].length()", Matchers.is(5)))
                    .andExpect(jsonPath("$._embedded['cg:version'][*].revisionNumber", Matchers.contains(5, 4, 3, 2, 1)))
                    .andExpect(jsonPath("$._embedded['cg:version'][*].label", Matchers.contains(
                            "File replaced", "File replaced", "Metadata updated", "File replaced", "Created")))
                    .andExpect(jsonPath("$._embedded['cg:version'][0]._links.self.href",
                            Matchers.is(versionUrl(invoiceId, 5))))
                    .andExpect(jsonPath("$._embedded['cg:version'][4]._links.self.href",
                            Matchers.is(versionUrl(invoiceId, 1))))
                    .andExpect(jsonPath("$._links.self.href", Matchers.is(versionHistoryUrl(invoiceId))))
                    .andExpect(jsonPath("$._links['cg:current-version'].href", Matchers.is(versionUrl(invoiceId, 5))))
                    .andExpect(jsonPath("$.page.total_items_exact", Matchers.is(5)));
        }

        @Test
        void everyRevisionHasAServerGeneratedTimestamp() throws Exception {
            var invoiceId = createInvoiceWithRevisions();

            var previous = Instant.MAX;
            var revisions = getJson(versionHistoryUrl(invoiceId)).at("/_embedded/cg:version");

            assertThat(revisions).hasSize(5);
            for (var revision : revisions) {
                var createdAt = Instant.parse(revision.get("createdAt").asText());
                assertThat(createdAt).isBeforeOrEqualTo(previous);
                previous = createdAt;
            }
        }

        @Test
        void paginatesRevisionsWithNormalCursorLinks() throws Exception {
            var invoiceId = createInvoiceWithRevisions();

            var firstPage = getJson(versionHistoryUrl(invoiceId) + "?_size=2");
            assertThat(revisionNumbers(firstPage)).containsExactly(5L, 4L);
            assertThat(firstPage.at("/_links/next/href").asText()).contains("_cursor").contains("_size=2");
            assertThat(firstPage.at("/_links/prev/href").isMissingNode()).isTrue();
            assertThat(firstPage.at("/page/total_items_exact").asInt()).isEqualTo(5);

            var secondPage = getJson(firstPage.at("/_links/next/href").asText());
            assertThat(revisionNumbers(secondPage)).containsExactly(3L, 2L);
            assertThat(secondPage.at("/_links/prev/href").asText()).contains("_size=2");
            // The current revision is advertised on every page, not only on the page that contains it
            assertThat(secondPage.at("/_links/cg:current-version/href").asText())
                    .isEqualTo(versionUrl(invoiceId, 5));

            var lastPage = getJson(secondPage.at("/_links/next/href").asText());
            assertThat(revisionNumbers(lastPage)).containsExactly(1L);
            assertThat(lastPage.at("/_links/next/href").isMissingNode()).isTrue();
        }

        @Test
        void historyOfUnknownItemIsEmpty() throws Exception {
            mockMvc.perform(get(versionHistoryUrl(UUID.randomUUID().toString())))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$._embedded['cg:version']", Matchers.hasSize(0)))
                    .andExpect(jsonPath("$._links['cg:current-version']").doesNotExist())
                    .andExpect(jsonPath("$.page.total_items_exact", Matchers.is(0)));
        }

        @Test
        void historyOfUnversionedEntityIsNotFound() throws Exception {
            var response = mockMvc.perform(post("/expense-notes")
                            .contentType("application/json")
                            .content("""
                                    {
                                        "text": "no history here"
                                    }
                                    """))
                    .andExpect(status().isCreated())
                    .andReturn()
                    .getResponse();
            var noteId = jsonMapper.readTree(response.getContentAsString()).get("id").asText();

            mockMvc.perform(get("/expense-notes/{id}/.versions", noteId))
                    .andExpect(ProblemDetailsMockMvcMatchers.problemDetails()
                            .withStatusCode(HttpStatus.NOT_FOUND)
                            .withType("https://contentgrid.cloud/problems/not-found/entity-item"));
        }
    }

    @Nested
    class HistoricalItem {

        @Test
        void revisionExposesItsOwnMetadataAndRevisionFields() throws Exception {
            var invoiceId = createInvoiceWithRevisions();

            mockMvc.perform(get(versionUrl(invoiceId, 1)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id", Matchers.is(invoiceId)))
                    .andExpect(jsonPath("$.billing_month", Matchers.is("2025-11")))
                    .andExpect(jsonPath("$.revision.revisionNumber", Matchers.is(1)))
                    .andExpect(jsonPath("$.revision.label", Matchers.is("Created")))
                    .andExpect(jsonPath("$.revision.createdAt").exists())
                    .andExpect(jsonPath("$._links.self.href", Matchers.is(versionUrl(invoiceId, 1))))
                    .andExpect(jsonPath("$._links.profile.href",
                            Matchers.endsWith("/profile/company-invoices")))
                    .andExpect(jsonPath("$._links['cg:current-item'].href",
                            Matchers.is("http://localhost/company-invoices/" + invoiceId)));

            mockMvc.perform(get(versionUrl(invoiceId, 3)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.billing_month", Matchers.is("2025-12")))
                    .andExpect(jsonPath("$.revision.revisionNumber", Matchers.is(3)))
                    .andExpect(jsonPath("$.revision.label", Matchers.is("Metadata updated")));
        }

        @Test
        void historicalItemHasNoWriteTemplates() throws Exception {
            var invoiceId = createInvoiceWithRevisions();

            mockMvc.perform(get(versionUrl(invoiceId, 1)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$._templates.update").doesNotExist())
                    .andExpect(jsonPath("$._templates.delete").doesNotExist());
        }

        @Test
        void contentsAreLinkedAgainstTheSnapshot() throws Exception {
            var invoiceId = createInvoiceWithRevisions();

            var revision1 = getJson(versionUrl(invoiceId, 1));
            assertThat(contentLinks(revision1)).isEmpty();

            var revision2 = getJson(versionUrl(invoiceId, 2));
            assertThat(contentLinks(revision2))
                    .containsExactly(versionUrl(invoiceId, 2) + "/content/document");

            var revision4 = getJson(versionUrl(invoiceId, 4));
            assertThat(contentLinks(revision4))
                    .containsExactly(versionUrl(invoiceId, 4) + "/content/document");

            var revision5 = getJson(versionUrl(invoiceId, 5));
            assertThat(contentLinks(revision5))
                    .containsExactlyInAnyOrder(
                            versionUrl(invoiceId, 5) + "/content/document",
                            versionUrl(invoiceId, 5) + "/content/attachment"
                    );
        }

        @Test
        void unknownRevisionIsNotFound() throws Exception {
            var invoiceId = createInvoiceWithRevisions();

            mockMvc.perform(get(versionUrl(invoiceId, 99)))
                    .andExpect(ProblemDetailsMockMvcMatchers.problemDetails()
                            .withStatusCode(HttpStatus.NOT_FOUND)
                            .withType("https://contentgrid.cloud/problems/not-found/entity-item"));
        }

        @Test
        void revisionOfUnversionedEntityIsNotFound() throws Exception {
            var response = mockMvc.perform(post("/expense-notes")
                            .contentType("application/json")
                            .content("""
                                    {
                                        "text": "no history here"
                                    }
                                    """))
                    .andExpect(status().isCreated())
                    .andReturn()
                    .getResponse();
            var noteId = jsonMapper.readTree(response.getContentAsString()).get("id").asText();

            mockMvc.perform(get("/expense-notes/{id}/.versions/1", noteId))
                    .andExpect(ProblemDetailsMockMvcMatchers.problemDetails()
                            .withStatusCode(HttpStatus.NOT_FOUND)
                            .withType("https://contentgrid.cloud/problems/not-found/entity-item"));
        }
    }

    @Nested
    class HistoricalContent {

        @Test
        void revisionServesTheFileOfThatRevision() throws Exception {
            var invoiceId = createInvoiceWithRevisions();

            mockMvc.perform(get(versionUrl(invoiceId, 2) + "/content/document"))
                    .andExpect(status().isOk())
                    .andExpect(content().contentType("application/pdf"))
                    .andExpect(content().bytes(DOCUMENT_A))
                    .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, Matchers.containsString("invoice-a.pdf")))
                    .andExpect(header().doesNotExist(HttpHeaders.ETAG));

            // The current content is the replacement, it must not leak into the historical URL
            mockMvc.perform(get(versionUrl(invoiceId, 4) + "/content/document"))
                    .andExpect(status().isOk())
                    .andExpect(content().bytes(DOCUMENT_B))
                    .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, Matchers.containsString("invoice-b.pdf")));
        }

        @Test
        void headReportsTheFileOfThatRevisionWithoutABody() throws Exception {
            var invoiceId = createInvoiceWithRevisions();

            mockMvc.perform(head(versionUrl(invoiceId, 2) + "/content/document"))
                    .andExpect(status().isOk())
                    .andExpect(content().contentType("application/pdf"))
                    .andExpect(header().longValue(HttpHeaders.CONTENT_LENGTH, DOCUMENT_A.length))
                    .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, Matchers.containsString("invoice-a.pdf")));
        }

        @Test
        void rangeReturnsTheBytesOfThatRevision() throws Exception {
            var invoiceId = createInvoiceWithRevisions();

            var response = mockMvc.perform(get(versionUrl(invoiceId, 2) + "/content/document")
                            .header(HttpHeaders.RANGE, "bytes=2-9"))
                    .andExpect(status().isPartialContent())
                    .andExpect(header().string(HttpHeaders.CONTENT_RANGE, "bytes 2-9/" + DOCUMENT_A.length))
                    .andReturn()
                    .getResponse();

            assertThat(response.getContentAsByteArray()).isEqualTo(Arrays.copyOfRange(DOCUMENT_A, 2, 10));
        }

        @Test
        void retiredOptionalFileIsNotServedAtAnEarlierRevision() throws Exception {
            var invoiceId = createInvoiceWithRevisions();

            mockMvc.perform(get(versionUrl(invoiceId, 1) + "/content/attachment"))
                    .andExpect(ProblemDetailsMockMvcMatchers.problemDetails()
                            .withStatusCode(HttpStatus.NOT_FOUND)
                            .withType("https://contentgrid.cloud/problems/not-found/content"));

            mockMvc.perform(get(versionUrl(invoiceId, 5) + "/content/attachment"))
                    .andExpect(status().isOk())
                    .andExpect(content().bytes(ATTACHMENT_C))
                    .andExpect(content().contentType("text/plain"));
        }
    }

    @Nested
    class ReadOnly {

        @Test
        void revisionUrlsRejectMutations() throws Exception {
            var invoiceId = createInvoiceWithRevisions();

            for (var method : List.of(HttpMethod.PUT, HttpMethod.POST, HttpMethod.PATCH, HttpMethod.DELETE)) {
                mockMvc.perform(request(method, versionUrl(invoiceId, 1)))
                        .andExpect(status().isMethodNotAllowed());
                mockMvc.perform(request(method, versionUrl(invoiceId, 1) + "/content/document"))
                        .andExpect(status().isMethodNotAllowed());
            }

            // The rejected requests did not add a revision
            assertThat(revisionNumbers(getJson(versionHistoryUrl(invoiceId)))).hasSize(5);
        }
    }

    @Nested
    class RetiredPlatformScopedRoute {

        @Test
        void oldPlatformScopedHistoryRouteNoLongerServesHistory() throws Exception {
            var invoiceId = createInvoiceWithRevisions();

            mockMvc.perform(get("/.contentgrid/versions/company-invoices/{id}", invoiceId))
                    .andExpect(status().isNotFound());
            mockMvc.perform(get("/.contentgrid/versions/company-invoices/{id}/1", invoiceId))
                    .andExpect(status().isNotFound());
            mockMvc.perform(get("/.contentgrid/versions/company-invoices/{id}/1/content/document", invoiceId))
                    .andExpect(status().isNotFound());
        }
    }

    @Nested
    class CurrentBehavior {

        @Test
        void currentContentAndPreconditionsAreUnchanged() throws Exception {
            var invoiceId = createInvoiceWithRevisions();

            var current = mockMvc.perform(get("/company-invoices/{id}", invoiceId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.billing_month", Matchers.is("2025-12")))
                    .andReturn()
                    .getResponse();
            var etag = current.getHeader(HttpHeaders.ETAG);
            assertThat(etag).isNotBlank();

            mockMvc.perform(get("/company-invoices/{id}/document", invoiceId))
                    .andExpect(status().isOk())
                    .andExpect(content().bytes(DOCUMENT_B))
                    .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, Matchers.containsString("invoice-b.pdf")));

            // A stale precondition is rejected and does not add a revision
            mockMvc.perform(patch("/company-invoices/{id}", invoiceId)
                            .header(HttpHeaders.IF_MATCH, "\"stale\"")
                            .contentType("application/json")
                            .content("""
                                    {
                                        "billing_month": "2026-01"
                                    }
                                    """))
                    .andExpect(status().isPreconditionFailed());

            mockMvc.perform(get("/company-invoices/{id}", invoiceId))
                    .andExpect(jsonPath("$.billing_month", Matchers.is("2025-12")))
                    .andExpect(jsonPath("$._links['cg:current-version'].href", Matchers.is(versionUrl(invoiceId, 5))));
        }
    }

    private static List<Long> revisionNumbers(JsonNode history) {
        return StreamSupport.stream(history.at("/_embedded/cg:version").spliterator(), false)
                .map(revision -> revision.get("revisionNumber").asLong())
                .toList();
    }

    private static List<String> contentLinks(JsonNode version) {
        var links = version.at("/_links/cg:content");
        if (links.isMissingNode()) {
            return List.of();
        }
        assertThat(links.isArray()).as("cg:content renders as a list of links").isTrue();
        return StreamSupport.stream(links.spliterator(), false)
                .map(link -> link.get("href").asText())
                .toList();
    }
}
