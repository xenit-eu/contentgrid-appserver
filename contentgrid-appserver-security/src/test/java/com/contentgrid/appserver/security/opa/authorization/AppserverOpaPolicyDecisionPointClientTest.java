package com.contentgrid.appserver.security.opa.authorization;

import static java.util.concurrent.CompletableFuture.completedFuture;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.contentgrid.appserver.security.authority.Actor;
import com.contentgrid.appserver.security.authority.Actor.ActorType;
import com.contentgrid.appserver.security.authority.PrincipalAuthenticationDetailsGrantedAuthority;
import com.contentgrid.thunx.pdp.PolicyDecisionPointClient;
import com.contentgrid.thunx.pdp.PolicyDecisions;
import com.contentgrid.thunx.pdp.opa.OpaInputProvider;
import com.contentgrid.thunx.pdp.opa.OpaQueryProvider;
import com.contentgrid.thunx.predicates.model.Comparison;
import com.contentgrid.thunx.predicates.model.Scalar;
import com.contentgrid.thunx.predicates.model.SymbolicReference;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;

/**
 * The batch compile only replaces the standard sidecar authorization for requests that can render HAL-FORMS
 * item templates of a configured entity; every other request keeps the standard authorization untouched.
 */
class AppserverOpaPolicyDecisionPointClientTest {

    private static final String STANDARD_QUERY = "data.contentgrid.appserver.allow == true";
    private static final String HAL_FORMS = "application/prs.hal-forms+json";

    private final PolicyDecisionPointClient<Authentication, HttpServletRequest> standardClient = standardClient();
    private final AppserverOpaBatchCompileClient batchCompileClient = mock(AppserverOpaBatchCompileClient.class);
    private final OpaQueryProvider<HttpServletRequest> queryProvider = request -> STANDARD_QUERY;
    private final OpaInputProvider<Authentication, HttpServletRequest> inputProvider = new AppserverOpaInputProvider();
    private final EntityPathSegments entityPathSegments = request -> Set.of("invoices", "persons");

    private AppserverOpaPolicyDecisionPointClient client;

    @BeforeEach
    void createClient() {
        client = new AppserverOpaPolicyDecisionPointClient(
                standardClient, batchCompileClient, queryProvider, inputProvider, entityPathSegments);
    }

    @Test
    void compilesTheBatchQueryOnceForAnItemGetThatNegotiatesHalForms() {
        var request = request("GET", "/invoices/" + UUID.randomUUID(), HAL_FORMS);
        var authentication = authentication("user-1");
        var decision = new BatchDecision(PolicyDecisions.allowed(), Map.of("item:update", Scalar.of(true)));
        when(batchCompileClient.compile(any())).thenReturn(completedFuture(decision));

        assertThat(client.conditional(authentication, request)).isCompletedWithValue(decision.request());

        verify(batchCompileClient, times(1)).compile(inputProvider.createInput(authentication, request));
        verifyNoInteractions(standardClient);
        assertThat(BatchTemplatePermissions.publishedOn(request)).contains(decision.templates());
    }

    @Test
    void compilesTheBatchQueryOnceForACollectionGetThatNegotiatesHalForms() {
        var request = request("GET", "/invoices", HAL_FORMS);
        var authentication = authentication("user-1");
        var decision = new BatchDecision(PolicyDecisions.allowed(), Map.of());
        when(batchCompileClient.compile(any())).thenReturn(completedFuture(decision));

        assertThat(client.conditional(authentication, request)).isCompletedWithValue(decision.request());

        verify(batchCompileClient, times(1)).compile(inputProvider.createInput(authentication, request));
        verifyNoInteractions(standardClient);
    }

    @Test
    void compilesTheBatchQueryOnceForACreatePostThatNegotiatesHalForms() {
        var request = request("POST", "/invoices", HAL_FORMS);
        var authentication = authentication("user-1");
        var decision = new BatchDecision(PolicyDecisions.allowed(), Map.of());
        when(batchCompileClient.compile(any())).thenReturn(completedFuture(decision));

        assertThat(client.conditional(authentication, request)).isCompletedWithValue(decision.request());

        verify(batchCompileClient, times(1)).compile(inputProvider.createInput(authentication, request));
        verifyNoInteractions(standardClient);
    }

    @Test
    void compilesTheBatchQueryForAWildcardAcceptThatCanNegotiateHalForms() {
        var request = request("GET", "/invoices", "*/*");
        var decision = new BatchDecision(PolicyDecisions.allowed(), Map.of());
        when(batchCompileClient.compile(any())).thenReturn(completedFuture(decision));

        assertThat(client.conditional(authentication("user-1"), request)).isCompletedWithValue(decision.request());

        verify(batchCompileClient, times(1)).compile(any());
    }

    @Test
    void compilesTheBatchQueryForAHeadRequestThatNegotiatesHalForms() {
        var request = request("HEAD", "/invoices/" + UUID.randomUUID(), HAL_FORMS);
        var decision = new BatchDecision(PolicyDecisions.allowed(), Map.of());
        when(batchCompileClient.compile(any())).thenReturn(completedFuture(decision));

        assertThat(client.conditional(authentication("user-1"), request)).isCompletedWithValue(decision.request());

        verify(batchCompileClient, times(1)).compile(any());
    }

    @Test
    void usesTheStandardAuthorizationForAnAcceptThatExcludesHalForms() {
        assertStandardAuthorization("GET", "/invoices", "application/hal+json");
        assertStandardAuthorization("GET", "/invoices/" + UUID.randomUUID(), "application/json");
    }

    @Test
    void usesTheStandardAuthorizationWhenHalFormsIsExplicitlyRefused() {
        assertStandardAuthorization("GET", "/invoices", "application/hal+json, " + HAL_FORMS + ";q=0");
        assertStandardAuthorization("GET", "/invoices", "*/*;q=0");
    }

    @Test
    void usesTheStandardAuthorizationForAProfile() {
        assertStandardAuthorization("GET", "/profile/invoices", HAL_FORMS);
    }

    @Test
    void usesTheStandardAuthorizationForARelationResource() {
        assertStandardAuthorization("GET", "/invoices/" + UUID.randomUUID() + "/products", HAL_FORMS);
    }

    @Test
    void usesTheStandardAuthorizationForANormalMutation() {
        assertStandardAuthorization("PUT", "/invoices/" + UUID.randomUUID(), HAL_FORMS);
        assertStandardAuthorization("PATCH", "/invoices/" + UUID.randomUUID(), HAL_FORMS);
        assertStandardAuthorization("DELETE", "/invoices/" + UUID.randomUUID(), HAL_FORMS);
    }

    @Test
    void usesTheStandardAuthorizationForAnUnknownEntity() {
        assertStandardAuthorization("GET", "/unknown", HAL_FORMS);
    }

    @Test
    void usesTheStandardAuthorizationForACustomQuery() {
        client = new AppserverOpaPolicyDecisionPointClient(standardClient, batchCompileClient,
                request -> "data.contentgrid.appserver.custom_allow == true", inputProvider, entityPathSegments);

        assertStandardAuthorization("GET", "/invoices", HAL_FORMS);
    }

    @Test
    void keepsTheRowPredicateOfTheBatchRequestDecisionInPlace() {
        var request = request("GET", "/invoices", HAL_FORMS);
        var predicate = Comparison.lessOrEquals(SymbolicReference.parse("entity.total_spend"), Scalar.of(500));
        var decision = new BatchDecision(PolicyDecisions.conditional(predicate), Map.of());
        when(batchCompileClient.compile(any())).thenReturn(completedFuture(decision));

        assertThat(client.conditional(authentication("user-1"), request))
                .as("the batch decision for the actual request is used as-is, never recomputed")
                .isCompletedWithValue(decision.request());
        assertThat(decision.request().getPredicate()).isEqualTo(predicate);
    }

    @Test
    void publishesNoVerifiedTemplatePermissionsWhenTheBatchDecisionHasNone() {
        var request = request("GET", "/invoices", HAL_FORMS);
        when(batchCompileClient.compile(any()))
                .thenReturn(completedFuture(new BatchDecision(PolicyDecisions.allowed(), Map.of())));

        client.conditional(authentication("user-1"), request);

        assertThat(BatchTemplatePermissions.publishedOn(request))
                .as("sidecar mode treats verified-but-empty permissions as restricted to no templates")
                .contains(Map.of());
    }

    @Test
    void doesNotPublishVerifiedTemplatePermissionsForAStandardAuthorization() {
        var request = request("GET", "/invoices", "application/hal+json");
        when(standardClient.conditional(any(), any())).thenReturn(completedFuture(PolicyDecisions.allowed()));

        client.conditional(authentication("user-1"), request);

        assertThat(BatchTemplatePermissions.publishedOn(request)).isEmpty();
    }

    @Test
    void doesNotLeakTemplatePermissionsBetweenSequentialRequestsWithDifferentAuthentication() {
        var firstRequest = request("GET", "/invoices/" + UUID.randomUUID(), HAL_FORMS);
        var secondRequest = request("GET", "/invoices/" + UUID.randomUUID(), HAL_FORMS);
        var firstAuthentication = authentication("user-1");
        var secondAuthentication = authentication("user-2");
        var firstDecision = new BatchDecision(PolicyDecisions.allowed(), Map.of("item:update", Scalar.of(true)));
        var secondDecision = new BatchDecision(PolicyDecisions.allowed(), Map.of("item:delete", Scalar.of(true)));
        when(batchCompileClient.compile(inputProvider.createInput(firstAuthentication, firstRequest)))
                .thenReturn(completedFuture(firstDecision));
        when(batchCompileClient.compile(inputProvider.createInput(secondAuthentication, secondRequest)))
                .thenReturn(completedFuture(secondDecision));

        client.conditional(firstAuthentication, firstRequest);
        client.conditional(secondAuthentication, secondRequest);

        verify(batchCompileClient, times(1)).compile(inputProvider.createInput(firstAuthentication, firstRequest));
        verify(batchCompileClient, times(1)).compile(inputProvider.createInput(secondAuthentication, secondRequest));
        assertThat(BatchTemplatePermissions.publishedOn(firstRequest)).contains(firstDecision.templates());
        assertThat(BatchTemplatePermissions.publishedOn(secondRequest)).contains(secondDecision.templates());
    }

    private void assertStandardAuthorization(String method, String path, String accept) {
        var request = request(method, path, accept);
        var authentication = authentication("user-1");
        var decision = PolicyDecisions.allowed();
        when(standardClient.conditional(authentication, request)).thenReturn(completedFuture(decision));

        assertThat(client.conditional(authentication, request)).isCompletedWithValue(decision);

        verify(standardClient, times(1)).conditional(authentication, request);
        verifyNoInteractions(batchCompileClient);
    }

    private static MockHttpServletRequest request(String method, String path, String accept) {
        var request = new MockHttpServletRequest(method, path);
        request.addHeader("Accept", accept);
        return request;
    }

    private static Authentication authentication(String subject) {
        return new TestingAuthenticationToken(null, null, List.of(new PrincipalAuthenticationDetailsGrantedAuthority(
                new Actor(ActorType.USER, () -> Map.of(
                        "iss", "https://authentication.invalid/realms/test",
                        "sub", subject
                ), null))));
    }

    @SuppressWarnings("unchecked")
    private static PolicyDecisionPointClient<Authentication, HttpServletRequest> standardClient() {
        return mock(PolicyDecisionPointClient.class);
    }
}
