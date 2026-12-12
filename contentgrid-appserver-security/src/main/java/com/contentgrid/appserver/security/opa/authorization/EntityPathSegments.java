package com.contentgrid.appserver.security.opa.authorization;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;

/**
 * Resolves the path segments under which the application that serves a request exposes its entities.
 * <p>
 * The batch policy compile only replaces the standard sidecar authorization for requests that can render
 * HAL-FORMS templates of a configured entity, which is why the authorization path has to recognize entity
 * routes. This is a seam so the security module does not have to depend on the application model.
 */
@FunctionalInterface
public interface EntityPathSegments {

    /**
     * @return the entity path segments of the application that serves {@code request}; empty when no
     *         application model is available
     */
    Set<String> ofRequest(HttpServletRequest request);
}
