package com.contentgrid.appserver.query.engine.jooq;

import static com.contentgrid.appserver.query.engine.jooq.JOOQUtils.HIGHLIGHT_START;
import static com.contentgrid.appserver.query.engine.jooq.JOOQUtils.HIGHLIGHT_STOP;
import static org.assertj.core.api.Assertions.assertThat;

import com.contentgrid.appserver.application.model.values.EntityName;
import com.contentgrid.appserver.application.model.values.FilterName;
import com.contentgrid.appserver.domain.values.EntityId;
import com.contentgrid.appserver.domain.values.EntityIdentity;
import com.contentgrid.appserver.query.engine.api.data.HighlightResult;
import com.contentgrid.appserver.query.engine.api.data.MatchContext;
import com.contentgrid.appserver.query.engine.api.data.Range;
import com.contentgrid.appserver.query.engine.jooq.EntityHighlightMapper.HighlightColumn;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SequencedMap;
import java.util.UUID;
import org.jooq.Field;
import org.jooq.JSONB;
import org.jooq.JSONFormat;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.jooq.impl.SQLDataType;
import org.junit.jupiter.api.Test;

class EntityHighlightMapperTest {

    private static final FilterName NAME_FTS = FilterName.of("name~fts");
    private static final FilterName DESCRIPTION_FTS = FilterName.of("description~fts");
    private static final List<HighlightColumn> HIGHLIGHTS = List.of(
            new HighlightColumn("_hl_0", NAME_FTS, null),
            new HighlightColumn("_hl_1", DESCRIPTION_FTS, null)
    );

    private static final FilterName PRODUCT_NAME_PREFIX = FilterName.of("products.name~prefix");
    private static final EntityName PRODUCT = EntityName.of("product");
    private static final List<HighlightColumn> RELATION_HIGHLIGHTS = List.of(
            new HighlightColumn("_hl_0", PRODUCT_NAME_PREFIX, PRODUCT)
    );
    private static final Field<UUID> ID = DSL.field(DSL.name("id"), SQLDataType.UUID);
    private static final Field<String> TEXT = DSL.field(DSL.name("text"), SQLDataType.CLOB);

    private static String mark(String word) {
        return HIGHLIGHT_START + word + HIGHLIGHT_STOP;
    }

    // Related rows, as the query sends them
    private static JSONB rows(SequencedMap<UUID, String> rows) {
        var dsl = DSL.using(SQLDialect.POSTGRES);
        var result = dsl.newResult(ID, TEXT);
        rows.forEach((id, text) -> result.add(dsl.newRecord(ID, TEXT).values(id, text)));
        return JSONB.valueOf(result.formatJSON(JSONFormat.DEFAULT_FOR_RESULTS.header(false)));
    }

    private static Map<String, Object> columns(Object first) {
        var data = new HashMap<String, Object>();
        data.put("_hl_0", first);
        return data;
    }

    private static Map<String, Object> columns(Object first, Object second) {
        var data = new HashMap<String, Object>();
        data.put("_hl_0", first);
        data.put("_hl_1", second);
        return data;
    }

    @Test
    void shortValueIsReturnedWhole() {
        var data = columns("The " + mark("quick") + " brown " + mark("fox"), null);

        assertThat(EntityHighlightMapper.from(HIGHLIGHTS, data)).containsExactly(
                new HighlightResult(NAME_FTS, false, List.of(
                        new MatchContext("The quick brown fox", 0, null, List.of(new Range(4, 9), new Range(16, 19)), null)
                ))
        );
    }

    @Test
    void columnsWithoutMatchesAreSkipped() {
        var data = columns("nothing matched here", "a " + mark("match"));

        assertThat(EntityHighlightMapper.from(HIGHLIGHTS, data))
                .extracting(HighlightResult::searchParam)
                .containsExactly(DESCRIPTION_FTS);
    }

    @Test
    void unbalancedMarkersAreSkipped() {
        var data = columns("value with a stray " + HIGHLIGHT_STOP + " and " + mark("match"), null);

        assertThat(EntityHighlightMapper.from(HIGHLIGHTS, data)).isEmpty();
    }

    @Test
    void longValueIsSplitIntoWindowsAroundMatches() {
        var filler = "lorem ipsum ".repeat(50); // 600 characters
        var value = "start " + mark("fox") + " " + filler + mark("fox") + " end";

        var result = EntityHighlightMapper.from(HIGHLIGHTS, columns(value, null)).getFirst();

        assertThat(result.truncated()).isFalse();
        assertThat(result.contexts()).hasSize(2);

        var first = result.contexts().getFirst();
        assertThat(first.contextStart()).isZero();
        assertThat(first.contextEnd()).isNotNull();
        assertThat(first.context()).startsWith("start fox").doesNotEndWith(" ");
        assertThat(first.highlights()).containsExactly(new Range(6, 9));

        var second = result.contexts().getLast();
        var range = second.highlights().getFirst();
        assertThat(second.context().substring(range.start(), range.end())).isEqualTo("fox");
        assertThat(second.context()).endsWith("fox end");
        // Runs to the end of the value
        assertThat(second.contextEnd()).isNull();
        // Window starts at a word boundary, after the previous window
        assertThat(second.context()).startsWith("lorem ");
        assertThat(second.contextStart()).isGreaterThanOrEqualTo(first.contextEnd());
    }

    @Test
    void moreThanMaxContextsIsTruncated() {
        var filler = "x".repeat(EntityHighlightMapper.CONTEXT_SIZE);
        var value = (mark("fox") + " " + filler + " ").repeat(EntityHighlightMapper.MAX_CONTEXTS + 1);

        var result = EntityHighlightMapper.from(HIGHLIGHTS, columns(value, null)).getFirst();

        assertThat(result.truncated()).isTrue();
        assertThat(result.contexts()).hasSize(EntityHighlightMapper.MAX_CONTEXTS);
    }

    @Test
    void relatedRowsEachGetContextsPointingToTheirEntity() {
        var first = UUID.randomUUID();
        var second = UUID.randomUUID();
        var related = new LinkedHashMap<UUID, String>();
        related.put(first, mark("qu") + "ery book");
        related.put(second, mark("Qu") + "ick guide");
        var data = columns(rows(related));

        assertThat(EntityHighlightMapper.from(RELATION_HIGHLIGHTS, data)).containsExactly(
                new HighlightResult(PRODUCT_NAME_PREFIX, false, List.of(
                        new MatchContext("query book", 0, null, List.of(new Range(0, 2)),
                                EntityIdentity.forEntity(PRODUCT, EntityId.of(first))),
                        new MatchContext("Quick guide", 0, null, List.of(new Range(0, 2)),
                                EntityIdentity.forEntity(PRODUCT, EntityId.of(second)))
                ))
        );
    }

    @Test
    void moreRelatedRowsThanMaxContextsIsTruncated() {
        var related = new LinkedHashMap<UUID, String>();
        for (int i = 0; i < EntityHighlightMapper.MAX_RELATED_ROWS; i++) {
            related.put(UUID.randomUUID(), mark("qu") + "ery " + i);
        }

        var result = EntityHighlightMapper.from(RELATION_HIGHLIGHTS, columns(rows(related))).getFirst();

        assertThat(result.truncated()).isTrue();
        assertThat(result.contexts()).extracting(MatchContext::context)
                .containsExactly("query 0", "query 1", "query 2", "query 3", "query 4");
    }

    @Test
    void windowsOfRelatedRowsShareTheMaximum() {
        var filler = "x".repeat(EntityHighlightMapper.CONTEXT_SIZE);
        var related = new LinkedHashMap<UUID, String>();
        // One window short of the maximum
        related.put(UUID.randomUUID(), (mark("fox") + " " + filler + " ").repeat(EntityHighlightMapper.MAX_CONTEXTS - 1));
        related.put(UUID.randomUUID(), mark("fox") + " one");
        related.put(UUID.randomUUID(), mark("fox") + " two");

        var result = EntityHighlightMapper.from(RELATION_HIGHLIGHTS, columns(rows(related))).getFirst();

        assertThat(result.truncated()).isTrue();
        assertThat(result.contexts()).hasSize(EntityHighlightMapper.MAX_CONTEXTS);
        assertThat(result.contexts().getLast().context()).isEqualTo("fox one");
    }
}
