package com.contentgrid.appserver.security.opa.authorization;

import com.contentgrid.thunx.pdp.PolicyDecision;
import com.contentgrid.thunx.predicates.model.ThunkExpression;
import java.util.Map;

/**
 * The decisions of one batch compile: the decision for the incoming request itself, and the capability
 * predicates that policy permits for the row.
 *
 * @param request the decision for the actual request; a capability can never grant it
 * @param templates the capability action labels this policy permits, mapped to the predicate the row has to
 *         satisfy, or to a constant {@code true} when the capability has no residual
 */
public record BatchDecision(PolicyDecision request, Map<String, ThunkExpression<Boolean>> templates) {

    public BatchDecision {
        templates = Map.copyOf(templates);
    }
}
