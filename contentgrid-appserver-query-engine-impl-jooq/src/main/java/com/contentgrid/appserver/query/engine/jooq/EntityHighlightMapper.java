package com.contentgrid.appserver.query.engine.jooq;

import com.contentgrid.appserver.application.model.values.EntityName;
import com.contentgrid.appserver.application.model.values.FilterName;
import com.contentgrid.appserver.domain.values.EntityId;
import com.contentgrid.appserver.domain.values.EntityIdentity;
import com.contentgrid.appserver.query.engine.api.data.HighlightResult;
import com.contentgrid.appserver.query.engine.api.data.MatchContext;
import com.contentgrid.appserver.query.engine.api.data.Range;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.experimental.UtilityClass;
import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.jooq.Result;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;

@UtilityClass
public class EntityHighlightMapper {

    private static final String HIGHLIGHT_COLUMN_ALIAS_BASE = "_hl_";
    private static final DSLContext JSON_READER = DSL.using(SQLDialect.POSTGRES);

    static final int MAX_CONTEXTS = 5;
    // One more related row than can be shown, to know whether more matched
    static final int MAX_RELATED_ROWS = MAX_CONTEXTS + 1;
    static final int CONTEXT_SIZE = 250;
    // Text kept in front of the first match of a context window
    static final int CONTEXT_LEAD = 50;

    public String highlightAlias(int index) {
        return HIGHLIGHT_COLUMN_ALIAS_BASE + index;
    }

    /**
     * A highlight column in the query result.
     *
     * @param relatedEntity the entity at the end of the relation path, or {@code null} when the column holds the
     *         marked text of an attribute of the entity itself
     */
    public record HighlightColumn(String alias, FilterName filter, EntityName relatedEntity) {}

    /**
     * Returns a result for every highlight column in {@code data} that marks at least one match.
     */
    public List<HighlightResult> from(List<HighlightColumn> columns, Map<String, Object> data) {
        var results = new ArrayList<HighlightResult>();
        for (var column : columns) {
            var contexts = new ArrayList<MatchContext>();
            boolean truncated = switch (data.get(column.alias())) {
                case String marked -> parse(marked).map(text -> addWindows(contexts, text, null)).orElse(false);
                // The page is selected with *, so jOOQ reads the multiset as the JSONB it is sent as, not as a Result
                case JSONB rows -> addRelatedWindows(contexts, JSON_READER.fetchFromJSON(rows.data()),
                        column.relatedEntity());
                // The attribute value is null
                case null, default -> false;
            };
            if (!contexts.isEmpty()) {
                results.add(new HighlightResult(column.filter(), truncated, List.copyOf(contexts)));
            }
        }
        return results;
    }

    // rows are (id, marked text) of the matching related entities, in the order their windows are shown
    private boolean addRelatedWindows(List<MatchContext> contexts, Result<?> rows, EntityName relatedEntity) {
        for (var row : rows) {
            if (contexts.size() == MAX_CONTEXTS) {
                return true;
            }
            var item = EntityIdentity.forEntity(relatedEntity, EntityId.of(row.get(0, UUID.class)));
            var marked = parse(row.get(1, String.class));
            if (marked.isPresent() && addWindows(contexts, marked.get(), item)) {
                return true;
            }
        }
        return false;
    }

    private record MarkedText(String text, List<Range> matches) {}

    private Optional<MarkedText> parse(String marked) {
        var text = new StringBuilder(marked.length());
        var matches = new ArrayList<Range>();
        int matchStart = -1;
        for (int i = 0; i < marked.length(); i++) {
            char c = marked.charAt(i);
            if (c == JOOQUtils.HIGHLIGHT_START) {
                if (matchStart >= 0) {
                    // Only possible when the value itself contains a marker character: offsets are unreliable
                    return Optional.empty();
                }
                matchStart = text.length();
            } else if (c == JOOQUtils.HIGHLIGHT_STOP) {
                if (matchStart < 0) {
                    return Optional.empty();
                }
                matches.add(new Range(matchStart, text.length()));
                matchStart = -1;
            } else {
                text.append(c);
            }
        }
        if (matchStart >= 0 || matches.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new MarkedText(text.toString(), matches));
    }

    // Adds windows until there are MAX_CONTEXTS, and returns whether matches were left out
    private boolean addWindows(List<MatchContext> contexts, MarkedText marked, EntityIdentity contextItem) {
        var text = marked.text();
        var matches = marked.matches();

        if (text.length() <= CONTEXT_SIZE) {
            // When the text is short, the entire text can be the context window.
            contexts.add(new MatchContext(text, 0, null, matches, contextItem));
            return false;
        }

        int next = 0;
        int previousEnd = 0;
        while (next < matches.size() && contexts.size() < MAX_CONTEXTS) {
            var first = matches.get(next);
            // Never reach back into the previous window, so windows don't overlap
            int start = snapStart(text, Math.max(previousEnd, first.start() - CONTEXT_LEAD), first.start());
            int end = Math.max(first.end(), Math.min(text.length(), start + CONTEXT_SIZE));

            int last = next;
            // A match that starts inside the window is never split: the window grows to include it
            while (last + 1 < matches.size() && matches.get(last + 1).start() < end) {
                last++;
                end = Math.max(end, matches.get(last).end());
            }
            end = snapEnd(text, end, matches.get(last).end());

            var ranges = matches.subList(next, last + 1).stream()
                    .map(r -> new Range(r.start() - start, r.end() - start))
                    .toList();
            // context_end is omitted when the window runs to the end of the value
            contexts.add(new MatchContext(text.substring(start, end), start, end == text.length() ? null : end, ranges,
                    contextItem));

            next = last + 1;
            previousEnd = end;
        }

        return next < matches.size();
    }

    // Moves start forward to the start of a word, but not past limit
    private int snapStart(String text, int start, int limit) {
        for (int i = start; i < limit; i++) {
            if (i == 0 || Character.isWhitespace(text.charAt(i - 1))) {
                return i;
            }
        }
        return limit;
    }

    // Moves end back to the end of a word, but not before limit
    private int snapEnd(String text, int end, int limit) {
        for (int i = end; i > limit; i--) {
            if (i == text.length() || Character.isWhitespace(text.charAt(i))) {
                return i;
            }
        }
        return limit;
    }
}
