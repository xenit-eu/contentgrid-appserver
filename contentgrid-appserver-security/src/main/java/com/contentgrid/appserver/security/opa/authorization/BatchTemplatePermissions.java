package com.contentgrid.appserver.security.opa.authorization;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import java.util.Optional;
import com.contentgrid.thunx.predicates.model.ThunkExpression;

/**
 * The HAL-FORMS template permissions that one batch policy compile verified for a request.
 * <p>
 * The batch decision publishes them as a server-owned request attribute; they are never read from a header or
 * from thread-local state. Only the request that was authorized together with them can read them back, so
 * permissions of one request (or one caller) cannot leak into another.
 */
public final class BatchTemplatePermissions {

    /**
     * The request attribute that carries the verified permissions as a
     * {@code Map<String, ThunkExpression<Boolean>>}.
     */
    public static final String REQUEST_ATTRIBUTE = BatchTemplatePermissions.class.getName();

    private BatchTemplatePermissions() {

    }

    /**
     * Publishes the template permissions the batch compile verified for the request.
     */
    public static void publish(HttpServletRequest request, Map<String, ThunkExpression<Boolean>> templatePredicates) {
        request.setAttribute(REQUEST_ATTRIBUTE, templatePredicates);
    }

    /**
     * @return the template permissions the batch compile verified for the request, or empty when the request
     *         was authorized without the batch query
     */
    @SuppressWarnings("unchecked")
    public static Optional<Map<String, ThunkExpression<Boolean>>> publishedOn(HttpServletRequest request) {
        if (request.getAttribute(REQUEST_ATTRIBUTE) instanceof Map<?, ?> templatePredicates) {
            return Optional.of((Map<String, ThunkExpression<Boolean>>) templatePredicates);
        }
        return Optional.empty();
    }
}
