package com.contentgrid.appserver.domain.authorization;

import com.contentgrid.appserver.domain.values.User;
import com.contentgrid.thunx.predicates.model.Scalar;
import com.contentgrid.thunx.predicates.model.ThunkExpression;
import java.util.Map;
import lombok.NonNull;

/**
 * The authorization context of a request: the row predicate the query engine applies, and the HAL-FORMS
 * template permissions the response may advertise.
 * <p>
 * {@code restrictTemplates} tells the representation assemblers that the template permissions were verified
 * by policy: only a template whose action label is in {@code templatePredicates} is advertised. Without a
 * restriction the templates are not policy-gated, which is how every non-sidecar caller keeps working.
 */
public record AuthorizationContext(
        @NonNull ThunkExpression<Boolean> predicate,
        User user,
        boolean restrictTemplates,
        @NonNull Map<String, ThunkExpression<Boolean>> templatePredicates
) {

    public AuthorizationContext {
        templatePredicates = Map.copyOf(templatePredicates);
    }

    /**
     * An unrestricted context: the row predicate applies, but templates are not policy-gated.
     */
    public AuthorizationContext(@NonNull ThunkExpression<Boolean> predicate, User user) {
        this(predicate, user, false, Map.of());
    }

    public static AuthorizationContext allowAll() {
        return allowAll(null);
    }

    public static AuthorizationContext allowAll(User user) {
        return new AuthorizationContext(Scalar.of(true), user);
    }

}
