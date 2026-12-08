package com.contentgrid.appserver.domain;

import com.contentgrid.appserver.application.model.propertypath.PropertyPath;
import com.contentgrid.appserver.application.model.values.FilterName;
import com.contentgrid.thunx.predicates.model.ThunkExpression;
import org.jspecify.annotations.NonNull;

/**
 * A fully resolved search parameter
 *
 * @param name The name of the filter that was used
 * @param expression The expression to filter on
 * @param highlightable Whether the match results of this filter can be highlighted
 */
public record ResolvedSearchParameter(
        @NonNull FilterName name,
        PropertyPath.ResolvesToAttribute attributePath,
        ThunkExpression<Boolean> expression,
        boolean highlightable
        ) {
}
