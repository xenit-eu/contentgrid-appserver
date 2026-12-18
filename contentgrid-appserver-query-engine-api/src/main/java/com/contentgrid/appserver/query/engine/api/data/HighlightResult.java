package com.contentgrid.appserver.query.engine.api.data;

import com.contentgrid.appserver.application.model.values.FilterName;

import java.util.List;

public record HighlightResult(
        FilterName searchParam,
        boolean truncated,
        List<MatchContext> contexts
) {
}
