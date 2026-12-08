package com.contentgrid.appserver.query.engine.api.data;

import com.contentgrid.appserver.application.model.searchfilters.BaseAttributeSearchFilter;
import com.contentgrid.appserver.application.model.values.FilterName;
import com.contentgrid.thunx.predicates.model.ThunkExpression;

import java.util.List;
import java.util.Locale;

/**
 * Represents a request to the query engine to include match highlights in the results for the given search filter.
 */
public record HighlightData(FilterName filter, ThunkExpression<Boolean> match) {
}
