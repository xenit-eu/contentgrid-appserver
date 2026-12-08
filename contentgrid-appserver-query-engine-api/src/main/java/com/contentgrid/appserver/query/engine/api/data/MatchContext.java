package com.contentgrid.appserver.query.engine.api.data;

import java.util.List;

public record MatchContext(
        String context,
        int contextStart,
        Integer contextEnd,
        List<Range> highlights
) {
}
