package com.contentgrid.appserver.query.engine.jooq;

import com.contentgrid.appserver.application.model.values.FilterName;
import com.contentgrid.appserver.query.engine.api.data.HighlightData;
import com.contentgrid.appserver.query.engine.api.data.HighlightResult;
import com.contentgrid.appserver.query.engine.api.data.MatchContext;
import com.contentgrid.appserver.query.engine.api.data.Range;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.experimental.UtilityClass;

@UtilityClass
public class EntityHighlightMapper {

    private static final String HIGHLIGHT_COLUMN_ALIAS_BASE = "_hl_";

    static final int MAX_CONTEXTS = 5;
    static final int CONTEXT_SIZE = 250;
    // Text kept in front of the first match of a context window
    static final int CONTEXT_LEAD = 50;

    public String highlightAlias(int index) {
        return HIGHLIGHT_COLUMN_ALIAS_BASE + index;
    }

    /**
     * Returns a result for every requested highlight whose column in {@code data} marks at least one match.
     * {@code highlights} must be the list the {@link #highlightAlias(int) highlight columns} were numbered from.
     */
    public List<HighlightResult> from(List<HighlightData> highlights, Map<String, Object> data) {
        var results = new ArrayList<HighlightResult>();
        for (int i = 0; i < highlights.size(); i++) {
            // null when the attribute value is null, or when the highlight was not supported by the query
            if (data.get(highlightAlias(i)) instanceof String marked) {
                var filter = highlights.get(i).filter();
                parse(marked).ifPresent(text -> results.add(toResult(filter, text)));
            }
        }
        return results;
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

    private HighlightResult toResult(FilterName filter, MarkedText marked) {
        var text = marked.text();
        var matches = marked.matches();

        if (text.length() <= CONTEXT_SIZE) {
            // When the text is short, the entire text can be the context window.
            return new HighlightResult(filter, false, List.of(new MatchContext(text, 0, null, matches)));
        }

        var contexts = new ArrayList<MatchContext>();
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
            contexts.add(new MatchContext(text.substring(start, end), start, end == text.length() ? null : end, ranges));

            next = last + 1;
            previousEnd = end;
        }

        return new HighlightResult(filter, next < matches.size(), List.copyOf(contexts));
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
