package com.contentgrid.appserver.rest.entity;

import static com.contentgrid.appserver.application.model.fixtures.ModelTestFixtures.APPLICATION;
import static com.contentgrid.appserver.application.model.fixtures.ModelTestFixtures.PERSON;
import static com.contentgrid.appserver.application.model.fixtures.ModelTestFixtures.PERSON_PORTRAIT_LINK;
import static com.contentgrid.appserver.application.model.fixtures.ModelTestFixtures.PERSON_SUMMARY_LINK;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.contentgrid.appserver.contentstore.api.ContentStore;
import com.contentgrid.appserver.contentstore.impl.utils.testing.MockContentStore;
import com.contentgrid.appserver.domain.DatamodelApiImpl;
import com.contentgrid.appserver.domain.StoredLinkValue;
import com.contentgrid.appserver.domain.StoredLinkValue.ContentValue;
import com.contentgrid.appserver.domain.StoredLinkValue.TextValue;
import com.contentgrid.appserver.domain.authorization.AuthorizationContext;
import com.contentgrid.appserver.domain.content.ContentStoreResolver;
import com.contentgrid.appserver.domain.data.DataEntry.FileDataEntry;
import com.contentgrid.appserver.domain.data.DataEntry.StringDataEntry;
import com.contentgrid.appserver.domain.data.InvalidPropertyDataException;
import com.contentgrid.appserver.domain.values.EntityId;
import com.contentgrid.appserver.domain.values.LinkRequest;
import com.contentgrid.appserver.query.engine.api.TableCreator;
import com.contentgrid.appserver.rest.entity.EntityRestControllerTest.TestConfig;
import com.contentgrid.appserver.rest.test.ProblemDetailsMockMvcMatchers;
import com.contentgrid.appserver.rest.test.TestApplication;
import com.contentgrid.appserver.rest.test.WithMockJwt;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.assertj.core.api.ThrowingConsumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultMatcher;

@SpringBootTest(classes = {TestApplication.class, TestConfig.class}, properties = {
        "spring.servlet.encoding.enabled=false", // disables mock-mvc enforcing charset in request
})
@AutoConfigureMockMvc
@WithMockJwt
public class LinkRestControllerTest {

    private static final String PORTRAIT_LINK_PATH = "/_links/16-9-hash123/portrait";
    private static final byte[] PORTRAIT_CONTENT_BYTES = "portrait data".getBytes(StandardCharsets.UTF_8);
    private static final MockMultipartFile PORTRAIT_CONTENT_FILE = new MockMultipartFile(
            "content",
            "portrait.png",
            MediaType.IMAGE_PNG_VALUE,
            PORTRAIT_CONTENT_BYTES
    );
    private static final String SUMMARY_LINK_PATH = "/_links/summary-hash123";
    private static final byte[] SUMMARY_BYTES = "person summary".getBytes(StandardCharsets.UTF_8);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DatamodelApiImpl datamodelApi;

    @MockitoBean
    private ContentStoreResolver contentStoreResolverMock;

    @AutoClose
    private final ContentStore mockContentStore = new MockContentStore();
    private ContentStore contentStoreSpy;

    @TestConfiguration
    static class TestConfig {

        @Bean
        Clock fixedClock() {
            return Clock.fixed(Instant.ofEpochSecond(1234567890), ZoneOffset.UTC);
        }
    }

    @Autowired
    TableCreator tableCreator;

    @BeforeEach
    void setup() {
        tableCreator.createTables(APPLICATION);
        contentStoreSpy = Mockito.spy(mockContentStore);
        Mockito.when(contentStoreResolverMock.resolve(any())).thenReturn(contentStoreSpy);
    }

    @AfterEach
    void tearDown() {
        tableCreator.dropTables(APPLICATION);
    }

    private String createPerson() throws Exception {
        return mockMvc.perform(post("/persons")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("name", "test")
                        .param("vat", UUID.randomUUID().toString())
                )
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getHeader(HttpHeaders.LOCATION);
    }

    private static EntityId personId(String personUrl) {
        return EntityId.of(UUID.fromString(personUrl.substring(personUrl.lastIndexOf('/') + 1)));
    }

    private LinkRequest portraitLinkRequest(String personUrl) {
        return LinkRequest.forLink(PERSON.getName(), personId(personUrl), PERSON_PORTRAIT_LINK.getIdentity());
    }

    private LinkRequest summaryLinkRequest(String personUrl) {
        return LinkRequest.forLink(PERSON.getName(), personId(personUrl), PERSON_SUMMARY_LINK.getIdentity());
    }

    private StoredLinkValue seedSummary(String personUrl) throws InvalidPropertyDataException {
        return datamodelApi.updateLink(
                APPLICATION,
                summaryLinkRequest(personUrl),
                new StringDataEntry(new String(SUMMARY_BYTES, StandardCharsets.UTF_8)),
                AuthorizationContext.allowAll()
        ).orElseThrow();
    }

    private Optional<StoredLinkValue> findSummary(String personUrl) {
        return datamodelApi.findLink(APPLICATION, summaryLinkRequest(personUrl), AuthorizationContext.allowAll());
    }

    private StoredLinkValue seedPortrait(String personUrl) throws InvalidPropertyDataException {
        return datamodelApi.updateLink(
                APPLICATION,
                portraitLinkRequest(personUrl),
                new FileDataEntry(
                        PORTRAIT_CONTENT_FILE.getOriginalFilename(),
                        PORTRAIT_CONTENT_FILE.getContentType(),
                        () -> new ByteArrayInputStream(PORTRAIT_CONTENT_BYTES)),
                AuthorizationContext.allowAll()
        ).orElseThrow();
    }

    private Optional<ContentValue> findPortrait(String personUrl) {
        return datamodelApi.findLink(APPLICATION, portraitLinkRequest(personUrl), AuthorizationContext.allowAll())
                .map(ContentValue.class::cast);
    }

    @FunctionalInterface
    interface LinkSeeding {
        StoredLinkValue seed(LinkRestControllerTest test, String personUrl) throws InvalidPropertyDataException;
    }

    @FunctionalInterface
    interface LinkLookup {
        Optional<? extends StoredLinkValue> find(LinkRestControllerTest test, String personUrl);
    }

    @FunctionalInterface
    interface DomainExpectation extends ThrowingConsumer<Optional<? extends StoredLinkValue>> {}

    @Nested
    class HeadLink {

        @ParameterizedTest
        @MethodSource
        void test_withoutIfMatch_respond204_withoutContentstore(String endpoint, LinkSeeding linkSeeding, List<ResultMatcher> expectations)
                throws Exception {
            var personUrl = createPerson();
            linkSeeding.seed(LinkRestControllerTest.this, personUrl);
            mockMvc.perform(head(personUrl + endpoint))
                    .andExpect(status().isOk())
                    .andExpect(header().exists(HttpHeaders.ETAG))
                    .andExpectAll(expectations.toArray(new ResultMatcher[0]));
            Mockito.verify(contentStoreSpy, Mockito.never()).getReader(any(), any());
        }

        static Stream<Arguments> test_withoutIfMatch_respond204_withoutContentstore() {
            return Stream.of(
                    Arguments.argumentSet(
                            "textLinkReturnsWithoutContent",
                            SUMMARY_LINK_PATH,
                            (LinkSeeding) LinkRestControllerTest::seedSummary,
                            List.of(header().string(HttpHeaders.CONTENT_LENGTH, String.valueOf(SUMMARY_BYTES.length)),
                                    content().contentType(MediaType.TEXT_PLAIN),
                                    content().bytes(new byte[SUMMARY_BYTES.length]))
                    ),
                    Arguments.argumentSet(
                            "contentLinkReturnsWithoutContent",
                            PORTRAIT_LINK_PATH,
                            (LinkSeeding) LinkRestControllerTest::seedPortrait,
                            List.of(header().string(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(PORTRAIT_CONTENT_FILE.getOriginalFilename(), StandardCharsets.UTF_8).build().toString()),
                                    header().string(HttpHeaders.CONTENT_LENGTH, String.valueOf(PORTRAIT_CONTENT_BYTES.length)),
                                    content().contentType(PORTRAIT_CONTENT_FILE.getContentType()),
                                    content().bytes(new byte[PORTRAIT_CONTENT_BYTES.length]))
                    )
            );
        }

        @ParameterizedTest
        @MethodSource
        void test_onLinkWithoutContent_respond404_withoutContentstore(String endpoint)
                throws Exception {
            var personUrl = createPerson();
            mockMvc.perform(head(personUrl + endpoint))
                    .andExpect(ProblemDetailsMockMvcMatchers.problemDetails()
                            .withStatusCode(HttpStatus.NOT_FOUND)
                            .withType("https://contentgrid.cloud/problems/not-found/content")
                            .withTitle("Content not found"));
            Mockito.verify(contentStoreSpy, Mockito.never()).getReader(any(), any());
        }

        static Stream<Arguments> test_onLinkWithoutContent_respond404_withoutContentstore() {
            return Stream.of(
                    Arguments.argumentSet(
                            "textLinkEmptyReturns404",
                            SUMMARY_LINK_PATH
                    ),
                    Arguments.argumentSet(
                            "contentLinkEmptyReturns404",
                            PORTRAIT_LINK_PATH
                    )
            );
        }

        @ParameterizedTest
        @MethodSource
        void test_Responds304_IfEtagUnchanged(String endpoint, LinkSeeding linkSeeding) throws Exception {
            var personUrl = createPerson();
            linkSeeding.seed(LinkRestControllerTest.this, personUrl);

            var etag = mockMvc.perform(get(personUrl + endpoint))
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getHeader(HttpHeaders.ETAG);

            mockMvc.perform(get(personUrl + endpoint).header(HttpHeaders.IF_NONE_MATCH, etag))
                    .andExpect(status().isNotModified());
        }

        static Stream<Arguments> test_Responds304_IfEtagUnchanged() {
            return Stream.of(
                    Arguments.argumentSet("getTextLink_ifNoneMatch",
                            SUMMARY_LINK_PATH,
                            (LinkSeeding) LinkRestControllerTest::seedSummary
                    ),
                    Arguments.argumentSet("getContentLink_ifNoneMatch",
                            PORTRAIT_LINK_PATH,
                            (LinkSeeding) LinkRestControllerTest::seedPortrait
                    )
            );
        }

    }

    @Nested
    class GetLink {

        @Test
        void test_onNonExistingLink_returns404EndpointNotFound() throws Exception {
            var personUrl = createPerson();

            mockMvc.perform(get(personUrl + "/_links/does-not-exist/portrait"))
                    .andExpect(ProblemDetailsMockMvcMatchers.problemDetails()
                            .withStatusCode(HttpStatus.NOT_FOUND)
                            .withType("https://contentgrid.cloud/problems/not-found/endpoint")
                            .withTitle("Endpoint not found")
                    );
        }

        @Test
        void test_onNonExistingEntity_returns404EntityNotFound() throws Exception {
            mockMvc.perform(get("/persons/" + UUID.randomUUID() + PORTRAIT_LINK_PATH))
                    .andExpect(ProblemDetailsMockMvcMatchers.problemDetails()
                            .withStatusCode(HttpStatus.NOT_FOUND)
                            .withType("https://contentgrid.cloud/problems/not-found/entity-item")
                            .withTitle("Entity item not found")
                    );
        }

        @ParameterizedTest
        @MethodSource
        void test_withoutIfMatch_success_returns200Ok(String endpoint, LinkSeeding linkSeeding, String contentType, String contents) throws Exception {
            var personUrl = createPerson();
            linkSeeding.seed(LinkRestControllerTest.this, personUrl);

            mockMvc.perform(get(personUrl + endpoint))
                    .andExpect(status().isOk())
                    .andExpect(header().exists(HttpHeaders.ETAG))
                    .andExpect(header().string(HttpHeaders.CONTENT_TYPE, contentType))
                    .andExpect(content().string(contents));
        }

        static Stream<Arguments> test_withoutIfMatch_success_returns200Ok() {
            return Stream.of(
                    Arguments.argumentSet("getTextLink",
                            SUMMARY_LINK_PATH,
                            (LinkSeeding) LinkRestControllerTest::seedSummary,
                            "text/plain",
                            "person summary"),
                    Arguments.argumentSet("getContentLink",
                            PORTRAIT_LINK_PATH,
                            (LinkSeeding) LinkRestControllerTest::seedPortrait,
                            "image/png",
                            "portrait data")
            );
        }

        @ParameterizedTest
        @MethodSource("path_linkSeeding_arguments")
        void test_withoutContent_returns404ProblemDetails(String endpoint, LinkSeeding linkSeeding) throws Exception {
            var personUrl = createPerson();
            mockMvc.perform(get(personUrl + endpoint))
                    .andExpect(ProblemDetailsMockMvcMatchers.problemDetails()
                            .withStatusCode(HttpStatus.NOT_FOUND)
                            .withType("https://contentgrid.cloud/problems/not-found/content")
                            .withTitle("Content not found"));
        }

        @ParameterizedTest
        @MethodSource("path_linkSeeding_arguments")
        void test_withIfMatchAndIncorrectEtag_returns412PreconditionFailedProblemDetails(
                String endpoint,
                LinkSeeding linkSeeding
        ) throws Exception {
            var personUrl = createPerson();
            linkSeeding.seed(LinkRestControllerTest.this, personUrl);

            mockMvc.perform(get(personUrl + endpoint)
                            .header(HttpHeaders.IF_MATCH, "\"some-other-etag\""))
                    .andExpect(ProblemDetailsMockMvcMatchers.problemDetails()
                            .withStatusCode(HttpStatus.PRECONDITION_FAILED)
                            .withType("https://contentgrid.cloud/problems/unsatisfied-version")
                            .withTitle("Object has changed")
                    );
        }

        @ParameterizedTest
        @MethodSource("path_linkSeeding_arguments")
        void test_withIfNoneMatchEtagHeaderAndCorrectEtag_returns304Unmodified(String endpoint, LinkSeeding linkSeeding) throws Exception {
            var personUrl = createPerson();
            linkSeeding.seed(LinkRestControllerTest.this, personUrl);

            var etag = mockMvc.perform(get(personUrl + endpoint))
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getHeader(HttpHeaders.ETAG);

            mockMvc.perform(get(personUrl + endpoint).header(HttpHeaders.IF_NONE_MATCH, etag))
                    .andExpect(status().isNotModified());
        }

        static Stream<Arguments> path_linkSeeding_arguments() {
            return Stream.of(
                    Arguments.argumentSet("getTextLink", SUMMARY_LINK_PATH, (LinkSeeding) LinkRestControllerTest::seedSummary),
                    Arguments.argumentSet("getContentLink", PORTRAIT_LINK_PATH, (LinkSeeding) LinkRestControllerTest::seedPortrait)
            );
        }

        @Test
        void test_onContentLink_withRangeHeader_returns206PartialContent() throws Exception {
            var personUrl = createPerson();
            seedPortrait(personUrl);

            mockMvc.perform(get(personUrl + PORTRAIT_LINK_PATH).header(HttpHeaders.RANGE, "bytes=0-4"))
                    .andExpect(status().isPartialContent())
                    .andExpect(header().exists(HttpHeaders.ETAG))
                    .andExpect(header().string(HttpHeaders.CONTENT_RANGE, "bytes 0-4/13"))
                    .andExpect(content().contentType(PORTRAIT_CONTENT_FILE.getContentType()))
                    .andExpect(content().bytes(Arrays.copyOf(PORTRAIT_CONTENT_BYTES, 5)));
        }
    }

    @Nested
    class UpdateLink {

        @ParameterizedTest
        @MethodSource
        void test_withoutIfMatch_returns204NoContent(
                String endpoint,
                Map<String, Object> headers,
                byte[] content,
                List<ResultMatcher> restExpectations,
                LinkLookup linkLookup,
                DomainExpectation domainExpectation
        ) throws Exception {
            var personUrl = createPerson();

            var requestBuilder = put(personUrl + endpoint);
            for(Entry<String, Object> headerKeyValue : headers.entrySet()) {
                requestBuilder.header(headerKeyValue.getKey(), headerKeyValue.getValue());
            }
            requestBuilder.content(content);

            mockMvc.perform(requestBuilder)
                    .andExpectAll(restExpectations.toArray(new ResultMatcher[0]));

            assertThat(linkLookup.find(LinkRestControllerTest.this, personUrl)).satisfies(domainExpectation);
        }

        static Stream<Arguments> test_withoutIfMatch_returns204NoContent() {
            return Stream.of(
                    Arguments.argumentSet(
                            "textLink",
                            SUMMARY_LINK_PATH,
                            Map.of(HttpHeaders.CONTENT_TYPE, MediaType.TEXT_PLAIN),
                            "updated summary".getBytes(StandardCharsets.UTF_8),
                            List.of(status().isNoContent(),
                                    header().exists(HttpHeaders.ETAG)),
                            (LinkLookup) LinkRestControllerTest::findSummary,
                            (DomainExpectation) maybe -> assertThat(maybe).get()
                                    .asInstanceOf(InstanceOfAssertFactories.type(TextValue.class))
                                    .satisfies(text -> assertThat(text.getValue()).isEqualTo("updated summary"))),
                    Arguments.argumentSet(
                            "contentLink",
                            PORTRAIT_LINK_PATH,
                            Map.of(HttpHeaders.CONTENT_TYPE, MediaType.IMAGE_JPEG,
                                    HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"new.jpg\""),
                            "new portrait data".getBytes(StandardCharsets.UTF_8),
                            List.of(status().isNoContent(),
                                    header().exists(HttpHeaders.ETAG)),
                            (LinkLookup) LinkRestControllerTest::findPortrait,
                            (DomainExpectation) maybe -> assertThat(maybe).get()
                                    .asInstanceOf(InstanceOfAssertFactories.type(ContentValue.class))
                                    .satisfies(contentValue -> {
                                        assertThat(contentValue.getContent().getFilename()).isEqualTo("new.jpg");
                                        assertThat(contentValue.getContent().getMimeType()).isEqualTo(MediaType.IMAGE_JPEG_VALUE);
                                        assertThat(contentValue.getContent().getInputStream()).hasContent("new portrait data");
                                    }))
            );
        }

        @ParameterizedTest
        @MethodSource
        void test_withoutRequestBody_returns204NoContent(
                String endpoint,
                Map<String, Object> headers,
                LinkLookup linkLookup,
                DomainExpectation domainExpectation
        ) throws Exception {
            var personUrl = createPerson();
            var requestBuilder = put(personUrl + endpoint);
            for(Entry<String, Object> headerKeyValue : headers.entrySet()) {
                requestBuilder.header(headerKeyValue.getKey(), headerKeyValue.getValue());
            }

            mockMvc.perform(requestBuilder)
                    .andExpect(status().isNoContent())
                    .andExpect(header().exists(HttpHeaders.ETAG));

            assertThat(linkLookup.find(LinkRestControllerTest.this, personUrl)).satisfies(domainExpectation);
        }

        static Stream<Arguments> test_withoutRequestBody_returns204NoContent() {
            return Stream.of(
                    Arguments.argumentSet(
                            "textLink",
                            SUMMARY_LINK_PATH,
                            Map.of(HttpHeaders.CONTENT_TYPE, MediaType.TEXT_PLAIN),
                            (LinkLookup) LinkRestControllerTest::findSummary,
                            (DomainExpectation) maybe -> assertThat(maybe).get()
                                    .isInstanceOfSatisfying(TextValue.class, textValue ->
                                            assertThat(textValue.getValue()).isEqualTo(""))
                    ),
                    Arguments.argumentSet(
                            "contentLink",
                            PORTRAIT_LINK_PATH,
                            Map.of(HttpHeaders.CONTENT_TYPE, MediaType.IMAGE_JPEG,
                                    HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"new.jpg\""),
                            (LinkLookup) LinkRestControllerTest::findPortrait,
                            (DomainExpectation) maybe -> assertThat(maybe).get()
                                    .asInstanceOf(InstanceOfAssertFactories.type(ContentValue.class))
                                    .satisfies(contentValue -> {
                                        assertThat(contentValue.getContent().getFilename()).isEqualTo("new.jpg");
                                        assertThat(contentValue.getContent().getMimeType()).isEqualTo(
                                                MediaType.IMAGE_JPEG_VALUE);
                                        assertThat(contentValue.getContent().getInputStream()).hasSameContentAs(
                                                ByteArrayInputStream.nullInputStream());
                                    })
                    ),
                    Arguments.argumentSet(
                            "contentLink_withoutContentDispositionHeader",
                            PORTRAIT_LINK_PATH,
                            Map.of(HttpHeaders.CONTENT_TYPE, MediaType.IMAGE_JPEG),
                            (LinkLookup) LinkRestControllerTest::findPortrait,
                            (DomainExpectation) maybe -> assertThat(maybe).get()
                                    .asInstanceOf(InstanceOfAssertFactories.type(ContentValue.class))
                                    .satisfies(contentValue -> {
                                        assertThat(contentValue.getContent().getFilename()).isNull();
                                        assertThat(contentValue.getContent().getMimeType()).isEqualTo(
                                                MediaType.IMAGE_JPEG_VALUE);
                                        assertThat(contentValue.getContent().getInputStream()).hasSameContentAs(
                                                ByteArrayInputStream.nullInputStream());
                                    })
                    )
            );
        }

        @ParameterizedTest
        @MethodSource
        void test_withIfMatchAndCorrectEtag_returns204NoContent(
                String endpoint,
                Map<String, Object> headers,
                byte[] initialContent,
                byte[] updatedContent,
                LinkLookup linkLookup,
                DomainExpectation domainExpectation
        ) throws Exception {
            var personUrl = createPerson();
            var requestBuilder = put(personUrl + endpoint)
                    .content(initialContent);
            for (Entry<String, Object> header : headers.entrySet()) {
                requestBuilder.header(header.getKey(), header.getValue());
            }
            var etag = mockMvc.perform(requestBuilder)
                    .andExpect(status().isNoContent())
                    .andReturn()
                    .getResponse()
                    .getHeader(HttpHeaders.ETAG);

            requestBuilder = put(personUrl + endpoint)
                    .header(HttpHeaders.IF_MATCH, etag)
                    .content(updatedContent);
            for (Entry<String, Object> header : headers.entrySet()) {
                requestBuilder.header(header.getKey(), header.getValue());
            }
            var newEtag = mockMvc.perform(requestBuilder)
                    .andExpect(status().isNoContent())
                    .andReturn()
                    .getResponse()
                    .getHeader(HttpHeaders.ETAG);
            assertThat(newEtag).isNotEqualTo(etag);

            assertThat(linkLookup.find(LinkRestControllerTest.this, personUrl)).satisfies(domainExpectation);
        }

        static Stream<Arguments> test_withIfMatchAndCorrectEtag_returns204NoContent() {
            return Stream.of(
                    Arguments.argumentSet(
                            "textLink",
                            SUMMARY_LINK_PATH,
                            Map.of(HttpHeaders.CONTENT_TYPE, MediaType.TEXT_PLAIN),
                            "first summary".getBytes(StandardCharsets.UTF_8),
                            "second summary".getBytes(StandardCharsets.UTF_8),
                            (LinkLookup) LinkRestControllerTest::findSummary,
                            (DomainExpectation) maybe -> assertThat(maybe).get()
                                    .asInstanceOf(InstanceOfAssertFactories.type(TextValue.class))
                                    .satisfies(text -> assertThat(text.getValue()).isEqualTo("second summary"))
                    ),
                    Arguments.argumentSet(
                            "contentLink",
                            PORTRAIT_LINK_PATH,
                            Map.of(HttpHeaders.CONTENT_TYPE, MediaType.IMAGE_JPEG,
                                    HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"new.jpg\""),
                            "portrait data".getBytes(StandardCharsets.UTF_8),
                            "new portrait data".getBytes(StandardCharsets.UTF_8),
                            (LinkLookup) LinkRestControllerTest::findPortrait,
                            (DomainExpectation) maybe -> assertThat(maybe).get()
                                    .asInstanceOf(InstanceOfAssertFactories.type(ContentValue.class))
                                    .satisfies(contentValue -> {
                                        assertThat(contentValue.getContent().getFilename()).isEqualTo("new.jpg");
                                        assertThat(contentValue.getContent().getMimeType()).isEqualTo(MediaType.IMAGE_JPEG_VALUE);
                                        assertThat(contentValue.getContent().getInputStream()).hasSameContentAs(new ByteArrayInputStream("new portrait data".getBytes(StandardCharsets.UTF_8)));
                                    })
                    )
            );
        }

        @ParameterizedTest
        @MethodSource
        void test_withIfMatchAndIncorrectEtag_returns412PreconditionFailed_withUnsatisfiedVersionProblemDetails(
                String endpoint,
                Map<String, Object> headers,
                byte[] intialContent,
                LinkLookup linkLookup,
                DomainExpectation domainExpectation
        ) throws Exception {
            var personUrl = createPerson();

            var requestBuilder = put(personUrl + endpoint)
                    .content(intialContent);
            for (Entry<String, Object> header : headers.entrySet()) {
                requestBuilder.header(header.getKey(), header.getValue());
            }
            var etag = mockMvc.perform(requestBuilder)
                    .andExpect(status().isNoContent())
                    .andReturn()
                    .getResponse()
                    .getHeader(HttpHeaders.ETAG);

            requestBuilder = put(personUrl + endpoint)
                    .header(HttpHeaders.IF_MATCH, "\"ETAG_SHOULD_NOT_MATCH\"")
                    .content(intialContent);
            for (Entry<String, Object> header : headers.entrySet()) {
                requestBuilder.header(header.getKey(), header.getValue());
            }
            mockMvc.perform(requestBuilder)
                    .andExpect(ProblemDetailsMockMvcMatchers.problemDetails()
                            .withStatusCode(HttpStatus.PRECONDITION_FAILED)
                            .withType("https://contentgrid.cloud/problems/unsatisfied-version")
                            .withTitle("Object has changed")
                    );

            assertThat(linkLookup.find(LinkRestControllerTest.this, personUrl)).satisfies(domainExpectation);

        }

        static Stream<Arguments> test_withIfMatchAndIncorrectEtag_returns412PreconditionFailed_withUnsatisfiedVersionProblemDetails() {
            return Stream.of(
                    Arguments.argumentSet("textLink",
                            SUMMARY_LINK_PATH,
                            Map.of(HttpHeaders.CONTENT_TYPE, MediaType.TEXT_PLAIN),
                            "first summary".getBytes(StandardCharsets.UTF_8),
                            (LinkLookup) LinkRestControllerTest::findSummary,
                            (DomainExpectation) maybe -> assertThat(maybe).get()
                                    .asInstanceOf(InstanceOfAssertFactories.type(TextValue.class))
                                    .satisfies(text -> assertThat(text.getValue()).isEqualTo("first summary"))
                    ),
                    Arguments.argumentSet("contentLink",
                            PORTRAIT_LINK_PATH,
                            Map.of(HttpHeaders.CONTENT_TYPE, MediaType.IMAGE_JPEG,
                                    HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"new.jpg\""),
                            "portrait data".getBytes(StandardCharsets.UTF_8),
                            (LinkLookup) LinkRestControllerTest::findPortrait,
                            (DomainExpectation) maybe -> assertThat(maybe).get()
                                    .asInstanceOf(InstanceOfAssertFactories.type(ContentValue.class))
                                    .satisfies(contentValue -> {
                                        assertThat(contentValue.getContent().getFilename()).isEqualTo("new.jpg");
                                        assertThat(contentValue.getContent().getMimeType()).isEqualTo(MediaType.IMAGE_JPEG_VALUE);
                                        assertThat(contentValue.getContent().getInputStream()).hasSameContentAs(new ByteArrayInputStream("portrait data".getBytes(StandardCharsets.UTF_8)));
                                    })
                    )
            );
        }

        @Test
        void test_onTextLink_withUnsupportedContentType_returns415UnsupportedMediaType() throws Exception {
            var personUrl = createPerson();

            mockMvc.perform(put(personUrl + SUMMARY_LINK_PATH)
                            .contentType(MediaType.IMAGE_JPEG)
                            .content("\"updated summary\""))
                    .andExpect(status().isUnsupportedMediaType());

            // Verify link value was not set
            assertThat(findSummary(personUrl)).isEmpty();
        }

        @Test
        void test_onNonExistingLink_returns404NotFound_withEndpointNotFoundProblemDetails() throws Exception {
            var personUrl = createPerson();

            mockMvc.perform(put(personUrl + "/_links/does-not-exist/portrait")
                            .contentType(MediaType.IMAGE_JPEG)
                            .content("new portrait data".getBytes(StandardCharsets.UTF_8)))
                    .andExpect(ProblemDetailsMockMvcMatchers.problemDetails()
                            .withStatusCode(HttpStatus.NOT_FOUND)
                            .withType("https://contentgrid.cloud/problems/not-found/endpoint")
                            .withTitle("Endpoint not found")
                    );
        }

        @Test
        void test_onNonExistingEntity_returns404NotFound_withEntityNotFoundProblemDetails() throws Exception {
            mockMvc.perform(put("/persons/" + UUID.randomUUID() + PORTRAIT_LINK_PATH)
                            .contentType(MediaType.IMAGE_JPEG)
                            .content("new portrait data".getBytes(StandardCharsets.UTF_8)))
                    .andExpect(ProblemDetailsMockMvcMatchers.problemDetails()
                            .withStatusCode(HttpStatus.NOT_FOUND)
                            .withType("https://contentgrid.cloud/problems/not-found/entity-item")
                            .withTitle("Entity item not found")
                    );
        }

        @ParameterizedTest
        @MethodSource
        void test_partialPutNotSupported_returns400BadRequest_withForbiddenHeaderProblemDetails(
                String endpoint,
                Map<String, Object> headers,
                byte[] initialContent
        ) throws Exception {
            var personUrl = createPerson();
            var requestBuilder = put(personUrl + endpoint)
                    .content(initialContent);
            for (Entry<String,Object> header : headers.entrySet()) {
                requestBuilder.header(header.getKey(), header.getValue());
            }
            mockMvc.perform(requestBuilder)
                    .andExpect(ProblemDetailsMockMvcMatchers.problemDetails()
                            .withStatusCode(HttpStatus.BAD_REQUEST)
                            .withType("https://contentgrid.cloud/problems/invalid-request/forbidden-header")
                            .withTitle("Forbidden request header")
                            .withDetail("Request header 'Content-Range' is not allowed")
                            .withField("header", "Content-Range")
                    );
            Mockito.verifyNoInteractions(contentStoreSpy);
        }

        static Stream<Arguments> test_partialPutNotSupported_returns400BadRequest_withForbiddenHeaderProblemDetails() {
            return Stream.of(
                    Arguments.argumentSet("textLink",
                            SUMMARY_LINK_PATH,
                            Map.of(HttpHeaders.CONTENT_TYPE, MediaType.TEXT_PLAIN,
                                    HttpHeaders.CONTENT_RANGE, "bytes 0-3"),
                            "first summary".getBytes(StandardCharsets.UTF_8)
                    ),
                    Arguments.argumentSet("contentLink",
                            PORTRAIT_LINK_PATH,
                            Map.of(HttpHeaders.CONTENT_TYPE, MediaType.IMAGE_JPEG,
                                    HttpHeaders.CONTENT_RANGE, "bytes 0-3"),
                            "portrait data".getBytes(StandardCharsets.UTF_8)
                    )
            );
        }
    }

    @Nested
    class DeleteLink {

        @ParameterizedTest
        @MethodSource
        void test_withoutIfMatch_success_returns204NoContent(
                String endpoint,
                LinkSeeding linkSeeding,
                LinkLookup linkLookup
        ) throws Exception {
            var personUrl = createPerson();
            linkSeeding.seed(LinkRestControllerTest.this, personUrl);

            mockMvc.perform(delete(personUrl + endpoint))
                    .andExpect(status().isNoContent());
            assertThat(linkLookup.find(LinkRestControllerTest.this, personUrl)).isEmpty();
        }

        static Stream<Arguments> test_withoutIfMatch_success_returns204NoContent() {
            return Stream.of(
                    Arguments.argumentSet("textLink",
                            SUMMARY_LINK_PATH,
                            (LinkSeeding) LinkRestControllerTest::seedSummary,
                            (LinkLookup) LinkRestControllerTest::findSummary
                    ),
                    Arguments.argumentSet("contentLink",
                            PORTRAIT_LINK_PATH,
                            (LinkSeeding) LinkRestControllerTest::seedPortrait,
                            (LinkLookup) LinkRestControllerTest::findPortrait
                    )
            );
        }

        @ParameterizedTest
        @MethodSource
        void test_withIfMatchAndIncorrectEtag_returns412PreconditionFailed_withUnsatisfiedVersionProblemDetails(
                String endpoint,
                LinkSeeding linkSeeding,
                LinkLookup linkLookup,
                DomainExpectation domainExpectation
        ) throws Exception {
            var personUrl = createPerson();
            linkSeeding.seed(LinkRestControllerTest.this, personUrl);

            mockMvc.perform(delete(personUrl + endpoint)
                            .header(HttpHeaders.IF_MATCH, "\"some-other-etag\""))
                    .andExpect(ProblemDetailsMockMvcMatchers.problemDetails()
                            .withStatusCode(HttpStatus.PRECONDITION_FAILED)
                            .withType("https://contentgrid.cloud/problems/unsatisfied-version")
                            .withTitle("Object has changed")
                    );

            assertThat(linkLookup.find(LinkRestControllerTest.this, personUrl)).satisfies(domainExpectation);
        }

        static Stream<Arguments> test_withIfMatchAndIncorrectEtag_returns412PreconditionFailed_withUnsatisfiedVersionProblemDetails() {
            return Stream.of(
                    Arguments.argumentSet("textLink",
                            SUMMARY_LINK_PATH,
                            (LinkSeeding) LinkRestControllerTest::seedSummary,
                            (LinkLookup) LinkRestControllerTest::findSummary,
                            (DomainExpectation) maybe -> assertThat(maybe).get()
                                    .asInstanceOf(InstanceOfAssertFactories.type(TextValue.class))
                                    .satisfies(textValue -> assertThat(textValue.getValue().getBytes()).isEqualTo(SUMMARY_BYTES))
                    ),
                    Arguments.argumentSet("contentLink",
                            PORTRAIT_LINK_PATH,
                            (LinkSeeding) LinkRestControllerTest::seedPortrait,
                            (LinkLookup) LinkRestControllerTest::findPortrait,
                            (DomainExpectation) maybe -> assertThat(maybe).get()
                                    .asInstanceOf(InstanceOfAssertFactories.type(ContentValue.class))
                                    .satisfies(contentValue -> {
                                        assertThat(contentValue.getContent().getFilename()).isEqualTo("portrait.png");
                                        assertThat(contentValue.getContent().getMimeType()).isEqualTo("image/png");
                                        assertThat(contentValue.getContent().getInputStream()).hasBinaryContent(PORTRAIT_CONTENT_BYTES);
                                    })

                    )
            );
        }


        @Test
        void test_onNonExistingLink_returns404NotFound_withEndpointNotFoundProblemDetails() throws Exception {
            var personUrl = createPerson();

            mockMvc.perform(delete(personUrl + "/_links/does-not-exist/portrait"))
                    .andExpect(ProblemDetailsMockMvcMatchers.problemDetails()
                            .withStatusCode(HttpStatus.NOT_FOUND)
                            .withType("https://contentgrid.cloud/problems/not-found/endpoint")
                            .withTitle("Endpoint not found")
                    );
        }

        @Test
        void test_onNonExistingEntity_returns404NotFound_withEntityNotFoundProblemDetails() throws Exception {
            mockMvc.perform(delete("/persons/" + UUID.randomUUID() + PORTRAIT_LINK_PATH))
                    .andExpect(ProblemDetailsMockMvcMatchers.problemDetails()
                            .withStatusCode(HttpStatus.NOT_FOUND)
                            .withType("https://contentgrid.cloud/problems/not-found/entity-item")
                            .withTitle("Entity item not found")
                    );
        }
    }

}