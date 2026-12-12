package com.contentgrid.appserver.security.opa.authorization;

import com.contentgrid.thunx.pdp.PolicyDecision;
import com.contentgrid.thunx.pdp.PolicyDecisionPointClient;
import com.contentgrid.thunx.pdp.opa.OpaInputProvider;
import com.contentgrid.thunx.pdp.opa.OpaQueryProvider;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;

/**
 * Authorizes sidecar requests through one batch compile when the request can render HAL-FORMS templates of a
 * configured entity, and through the standard OPA authorization for every other request.
 * <p>
 * The batch query keeps the input of the standard authorization unchanged and only adds the template
 * capabilities, so the decision for the actual request is the same decision the standard query produces. The
 * remaining authorization, including clearing the ABAC context, stays with Thunx because this client is
 * registered as the {@link PolicyDecisionPointClient} of the security filter chain.
 * <p>
 * Clearly ineligible requests (other routes, other media types, another {@code opa.query}) are not compiled
 * twice: they keep the standard authorization and verify no template permissions at all.
 */
public class AppserverOpaPolicyDecisionPointClient implements PolicyDecisionPointClient<Authentication, HttpServletRequest> {

    /**
     * The authorization query runtime-platform configures for sidecar mode; only for this query is the batch
     * contract of the bundled adapter known.
     */
    static final String STANDARD_QUERY = "data.contentgrid.appserver.allow == true";

    private static final String HAL_FORMS_MEDIA_TYPE = "application/prs.hal-forms+json";
    private static final MediaType HAL_FORMS = MediaType.parseMediaType(HAL_FORMS_MEDIA_TYPE);
    private static final String ACCEPT = "Accept";

    private final PolicyDecisionPointClient<Authentication, HttpServletRequest> standardClient;
    private final AppserverOpaBatchCompileClient batchCompileClient;
    private final OpaQueryProvider<HttpServletRequest> queryProvider;
    private final OpaInputProvider<Authentication, HttpServletRequest> inputProvider;
    private final EntityPathSegments entityPathSegments;

    public AppserverOpaPolicyDecisionPointClient(
            PolicyDecisionPointClient<Authentication, HttpServletRequest> standardClient,
            AppserverOpaBatchCompileClient batchCompileClient,
            OpaQueryProvider<HttpServletRequest> queryProvider,
            OpaInputProvider<Authentication, HttpServletRequest> inputProvider,
            EntityPathSegments entityPathSegments) {
        this.standardClient = standardClient;
        this.batchCompileClient = batchCompileClient;
        this.queryProvider = queryProvider;
        this.inputProvider = inputProvider;
        this.entityPathSegments = entityPathSegments;
    }

    @Override
    public CompletableFuture<PolicyDecision> conditional(Authentication authenticationContext,
            HttpServletRequest requestContext) {
        if (!isBatchEligible(requestContext)) {
            return this.standardClient.conditional(authenticationContext, requestContext);
        }

        return this.batchCompileClient.compile(this.inputProvider.createInput(authenticationContext, requestContext))
                .thenApply(decision -> {
                    BatchTemplatePermissions.publish(requestContext, decision.templates());
                    return decision.request();
                });
    }

    /**
     * A request is eligible when the sidecar runs the standard query, addresses an entity collection or item,
     * and its {@code Accept} header does not rule out HAL-FORMS: only such a response can advertise item
     * templates.
     */
    private boolean isBatchEligible(HttpServletRequest request) {
        if (!STANDARD_QUERY.equals(this.queryProvider.createQuery(request))) {
            return false;
        }

        var path = RequestModel.pathOf(request);
        if (!addressesAnEntityRoute(request.getMethod(), path)) {
            return false;
        }

        if (!negotiatesHalForms(request)) {
            return false;
        }

        return this.entityPathSegments.ofRequest(request).contains(path.getFirst());
    }

    private static boolean addressesAnEntityRoute(String method, List<String> path) {
        return switch (method) {
            case "POST" -> path.size() == 1;
            case "GET", "HEAD" -> path.size() == 1 || path.size() == 2;
            default -> false;
        };
    }

    private static boolean negotiatesHalForms(HttpServletRequest request) {
        var accept = Collections.list(request.getHeaders(ACCEPT));
        if (accept.isEmpty()) {
            // without an Accept header every media type, including HAL-FORMS, is acceptable
            return true;
        }

        try {
            return MediaType.parseMediaTypes(accept).stream()
                    .anyMatch(mediaType -> mediaType.getQualityValue() > 0 && mediaType.includes(HAL_FORMS));
        } catch (InvalidMediaTypeException e) {
            return false;
        }
    }
}
