package com.contentgrid.appserver.rest;

import static org.assertj.core.api.Assertions.assertThat;

import com.contentgrid.appserver.domain.authorization.AuthorizationContext;
import com.contentgrid.appserver.security.opa.authorization.BatchTemplatePermissions;
import com.contentgrid.thunx.predicates.model.Comparison;
import com.contentgrid.thunx.predicates.model.Scalar;
import com.contentgrid.thunx.predicates.model.SymbolicReference;
import com.contentgrid.thunx.predicates.model.ThunkExpression;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.ServletWebRequest;

/**
 * Outside the OPA sidecar the authorization context is unchanged; inside it, the template permissions are
 * restricted to what the batch compile verified, and missing batch data is no permission at all.
 */
class AuthorizationContextArgumentResolverTest {

    private static final ThunkExpression<Boolean> ROW_PREDICATE = Comparison.areEqual(
            SymbolicReference.parse("entity.owner"),
            Scalar.of("user-1"));

    private static final Map<String, ThunkExpression<Boolean>> VERIFIED_TEMPLATES = Map.of(
            "item:update", Comparison.areEqual(SymbolicReference.parse("entity.locked"), Scalar.of(false)));

    @Test
    void keepsTemplatesUnrestrictedWithoutAnOpaSidecar() {
        var context = resolve("", ROW_PREDICATE, null);

        assertThat(context.predicate()).isEqualTo(ROW_PREDICATE);
        assertThat(context.restrictTemplates()).isFalse();
        assertThat(context.templatePredicates()).isEmpty();
    }

    @Test
    void keepsTemplatesUnrestrictedWhenTheAbacContextIsAbsentWithoutAnOpaSidecar() {
        var context = resolve("header", null, null);

        assertThat(context).isEqualTo(AuthorizationContext.allowAll());
        assertThat(context.restrictTemplates()).isFalse();
    }

    @Test
    void restrictsTemplatesToThePermissionsVerifiedByTheBatchCompile() {
        var context = resolve("opa", ROW_PREDICATE, VERIFIED_TEMPLATES);

        assertThat(context.predicate()).isEqualTo(ROW_PREDICATE);
        assertThat(context.restrictTemplates()).isTrue();
        assertThat(context.templatePredicates()).isEqualTo(VERIFIED_TEMPLATES);
    }

    @Test
    void restrictsTemplatesToNoPermissionsWhenTheBatchCompileVerifiedNothing() {
        var context = resolve("opa", ROW_PREDICATE, null);

        assertThat(context.predicate())
                .as("the row predicate keeps the result of the actual request authorization")
                .isEqualTo(ROW_PREDICATE);
        assertThat(context.restrictTemplates()).isTrue();
        assertThat(context.templatePredicates()).isEmpty();
    }

    @Test
    void restrictsTemplatesInSidecarModeEvenWhenTheAbacContextIsAbsent() {
        var context = resolve("opa", null, Map.of());

        assertThat(context.predicate())
                .as("row filtering behaves as before, but forms are not unrestricted")
                .isEqualTo(Scalar.of(true));
        assertThat(context.restrictTemplates()).isTrue();
        assertThat(context.templatePredicates()).isEmpty();
    }

    private static AuthorizationContext resolve(String abacSource, ThunkExpression<Boolean> rowPredicate,
            Map<String, ThunkExpression<Boolean>> verifiedTemplates) {
        var request = new MockHttpServletRequest();
        if (verifiedTemplates != null) {
            BatchTemplatePermissions.publish(request, verifiedTemplates);
        }
        var resolver = new AuthorizationContextArgumentResolver(() -> rowPredicate, abacSource);
        return resolver.resolveArgument(null, null, new ServletWebRequest(request), null);
    }
}
