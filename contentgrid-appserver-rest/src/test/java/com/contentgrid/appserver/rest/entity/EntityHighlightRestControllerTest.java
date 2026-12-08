package com.contentgrid.appserver.rest.entity;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.contentgrid.appserver.application.model.Application;
import com.contentgrid.appserver.application.model.Entity;
import com.contentgrid.appserver.application.model.attributes.SimpleAttribute;
import com.contentgrid.appserver.application.model.attributes.SimpleAttribute.Type;
import com.contentgrid.appserver.application.model.attributes.flags.ReadOnlyFlag;
import com.contentgrid.appserver.application.model.searchfilters.AttributeSearchFilter;
import com.contentgrid.appserver.application.model.searchfilters.AttributeSearchFilter.Operation;
import com.contentgrid.appserver.application.model.searchfilters.FullTextSearchAttributeSearchFilter;
import com.contentgrid.appserver.application.model.values.ApplicationName;
import com.contentgrid.appserver.application.model.values.AttributeName;
import com.contentgrid.appserver.application.model.values.ColumnName;
import com.contentgrid.appserver.application.model.values.EntityName;
import com.contentgrid.appserver.application.model.values.FilterName;
import com.contentgrid.appserver.application.model.values.LinkName;
import com.contentgrid.appserver.application.model.values.PathSegmentName;
import com.contentgrid.appserver.application.model.values.TableName;
import com.contentgrid.appserver.query.engine.api.TableCreator;
import com.contentgrid.appserver.registry.SingleApplicationResolver;
import com.contentgrid.appserver.rest.entity.EntityHighlightRestControllerTest.TestConfig;
import com.contentgrid.appserver.rest.test.TestApplication;
import com.contentgrid.appserver.rest.test.WithMockJwt;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.hateoas.MediaTypes;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Uses its own application, because the shared test fixtures have no full-text search filter.
 */
@SpringBootTest(classes = {TestApplication.class, TestConfig.class})
@AutoConfigureMockMvc
@WithMockJwt
class EntityHighlightRestControllerTest {

    private static final SimpleAttribute DOCUMENT_ID = SimpleAttribute.builder()
            .name(AttributeName.of("id"))
            .column(ColumnName.of("id"))
            .type(Type.UUID)
            .flag(ReadOnlyFlag.INSTANCE)
            .build();

    private static final SimpleAttribute DOCUMENT_TITLE = SimpleAttribute.builder()
            .name(AttributeName.of("title"))
            .column(ColumnName.of("title"))
            .type(Type.TEXT)
            .build();

    private static final Entity DOCUMENT = Entity.builder()
            .name(EntityName.of("document"))
            .table(TableName.of("document"))
            .pathSegment(PathSegmentName.of("documents"))
            .linkName(LinkName.of("documents"))
            .primaryKey(DOCUMENT_ID)
            .attribute(DOCUMENT_TITLE)
            .searchFilter(FullTextSearchAttributeSearchFilter.builder()
                    .name(FilterName.of("title~fts"))
                    .attribute(DOCUMENT_TITLE)
                    .locale(Locale.ENGLISH)
                    .build())
            .searchFilter(AttributeSearchFilter.builder()
                    .operation(Operation.EXACT)
                    .name(FilterName.of("title"))
                    .attribute(DOCUMENT_TITLE)
                    .build())
            .searchFilter(AttributeSearchFilter.builder()
                    .operation(Operation.PREFIX)
                    .name(FilterName.of("title~prefix"))
                    .attribute(DOCUMENT_TITLE)
                    .build())
            .build();

    private static final Application APPLICATION = Application.builder()
            .name(ApplicationName.of("highlight-app"))
            .entity(DOCUMENT)
            .build();

    @TestConfiguration
    static class TestConfig {

        @Bean
        @Primary
        public SingleApplicationResolver singleApplicationResolver() {
            return new SingleApplicationResolver(APPLICATION);
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TableCreator tableCreator;

    @BeforeEach
    void setup() throws Exception {
        tableCreator.createTables(APPLICATION);
        createDocument("The quick brown fox");
        createDocument("Lazy dogs sleep all day");
    }

    @AfterEach
    void teardown() {
        tableCreator.dropTables(APPLICATION);
    }

    private void createDocument(String title) throws Exception {
        mockMvc.perform(post("/documents")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("title", title))
                .andExpect(status().isCreated());
    }

    @Test
    void fullTextSearchWithIncludeHighlight_embedsHighlights() throws Exception {
        // "foxes" only matches "fox" through stemming
        mockMvc.perform(get("/documents?title~fts=foxes&_include=highlight").accept(MediaTypes.HAL_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.item.length()", is(1)))
                .andExpect(jsonPath("$._embedded.item[0]._embedded['cg:highlight'].length()", is(1)))
                .andExpect(jsonPath("$._embedded.item[0]._embedded['cg:highlight'][0].search_param", is("title~fts")))
                .andExpect(jsonPath("$._embedded.item[0]._embedded['cg:highlight'][0].property.type", is("attribute")))
                .andExpect(jsonPath("$._embedded.item[0]._embedded['cg:highlight'][0].property.name", is("title")))
                .andExpect(jsonPath("$._embedded.item[0]._embedded['cg:highlight'][0].property.property").doesNotExist())
                .andExpect(jsonPath("$._embedded.item[0]._embedded['cg:highlight'][0].truncated", is(false)))
                .andExpect(jsonPath("$._embedded.item[0]._embedded['cg:highlight'][0]._embedded['cg:match-context'].length()", is(1)))
                .andExpect(jsonPath("$._embedded.item[0]._embedded['cg:highlight'][0]._embedded['cg:match-context'][0].context", is("The quick brown fox")))
                .andExpect(jsonPath("$._embedded.item[0]._embedded['cg:highlight'][0]._embedded['cg:match-context'][0].context_start", is(0)))
                // The whole value is returned, so context_end is omitted
                .andExpect(jsonPath("$._embedded.item[0]._embedded['cg:highlight'][0]._embedded['cg:match-context'][0].context_end").doesNotExist())
                .andExpect(jsonPath("$._embedded.item[0]._embedded['cg:highlight'][0]._embedded['cg:match-context'][0].highlights.length()", is(1)))
                .andExpect(jsonPath("$._embedded.item[0]._embedded['cg:highlight'][0]._embedded['cg:match-context'][0].highlights[0].start", is(16)))
                .andExpect(jsonPath("$._embedded.item[0]._embedded['cg:highlight'][0]._embedded['cg:match-context'][0].highlights[0].end", is(19)))
                .andExpect(jsonPath("$._links.curies[*].name", hasItem("cg")));
    }

    @Test
    void fullTextSearchWithoutIncludeHighlight_hasNoEmbeddedHighlights() throws Exception {
        mockMvc.perform(get("/documents?title~fts=foxes").accept(MediaTypes.HAL_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.item.length()", is(1)))
                .andExpect(jsonPath("$._embedded.item[0]._embedded").doesNotExist());
    }

    @ParameterizedTest
    @CsvSource({
            "title, The quick brown fox, 19",
            "title~prefix, the qu, 6",
    })
    void searchWithIncludeHighlight_highlightsMatchedPart(String param, String value, int end) throws Exception {
        mockMvc.perform(get("/documents").queryParam(param, value).queryParam("_include", "highlight")
                        .accept(MediaTypes.HAL_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.item.length()", is(1)))
                .andExpect(jsonPath("$._embedded.item[0]._embedded['cg:highlight'].length()", is(1)))
                .andExpect(jsonPath("$._embedded.item[0]._embedded['cg:highlight'][0].search_param", is(param)))
                .andExpect(jsonPath("$._embedded.item[0]._embedded['cg:highlight'][0]._embedded['cg:match-context'][0].context", is("The quick brown fox")))
                .andExpect(jsonPath("$._embedded.item[0]._embedded['cg:highlight'][0]._embedded['cg:match-context'][0].highlights.length()", is(1)))
                .andExpect(jsonPath("$._embedded.item[0]._embedded['cg:highlight'][0]._embedded['cg:match-context'][0].highlights[0].start", is(0)))
                .andExpect(jsonPath("$._embedded.item[0]._embedded['cg:highlight'][0]._embedded['cg:match-context'][0].highlights[0].end", is(end)));
    }
}
