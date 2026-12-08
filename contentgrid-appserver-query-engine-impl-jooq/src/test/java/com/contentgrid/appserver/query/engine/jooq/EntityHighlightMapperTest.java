package com.contentgrid.appserver.query.engine.jooq;

import static com.contentgrid.appserver.query.engine.jooq.JOOQUtils.HIGHLIGHT_START;
import static com.contentgrid.appserver.query.engine.jooq.JOOQUtils.HIGHLIGHT_STOP;
import static org.assertj.core.api.Assertions.assertThat;

import com.contentgrid.appserver.application.model.values.FilterName;
import com.contentgrid.appserver.query.engine.api.data.HighlightData;
import com.contentgrid.appserver.query.engine.api.data.HighlightResult;
import com.contentgrid.appserver.query.engine.api.data.MatchContext;
import com.contentgrid.appserver.query.engine.api.data.Range;
import com.contentgrid.thunx.predicates.model.Scalar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EntityHighlightMapperTest {

    private static final FilterName NAME_FTS = FilterName.of("name~fts");
    private static final FilterName DESCRIPTION_FTS = FilterName.of("description~fts");
    private static final List<HighlightData> HIGHLIGHTS = List.of(
            new HighlightData(NAME_FTS, Scalar.of(true)),
            new HighlightData(DESCRIPTION_FTS, Scalar.of(true))
    );

    private static String mark(String word) {
        return HIGHLIGHT_START + word + HIGHLIGHT_STOP;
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
                        new MatchContext("The quick brown fox", 0, null, List.of(new Range(4, 9), new Range(16, 19)))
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
}
