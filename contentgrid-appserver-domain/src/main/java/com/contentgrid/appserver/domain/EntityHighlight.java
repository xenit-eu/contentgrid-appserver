package com.contentgrid.appserver.domain;

import com.contentgrid.appserver.application.model.values.FilterName;
import com.contentgrid.appserver.query.engine.api.data.MatchContext;

import java.util.List;

public record EntityHighlight(FilterName searchParam,
                              HighlightProperty property,
                              boolean truncated,
                              List<MatchContext> contexts) {
}
