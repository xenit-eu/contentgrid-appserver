package com.contentgrid.appserver.security.opa.authorization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.contentgrid.thunx.predicates.model.Comparison;
import com.contentgrid.thunx.predicates.model.Scalar;
import com.contentgrid.thunx.predicates.model.SymbolicReference;
import com.contentgrid.thunx.predicates.model.ThunkExpression;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/**
 * The fixtures are captured from a real OPA 1.15.2 {@code /v1/compile} response for
 * {@code data.contentgrid.appserver.hal_form_batch.v1[decision]} with only {@code input.entity} unknown, so the
 * decoding is exercised against the shapes OPA actually produces: the label is an {@code eq(decision, label)}
 * expression, a negated expression carries a single term object, and a {@code with} expression carries locals.
 */
class OpaBatchDecisionDecoderTest {

    private final OpaBatchDecisionDecoder decoder = new OpaBatchDecisionDecoder();

    @Test
    void decodesTheRequestDecisionAndOnlyPermittedFormCapabilities() {
        var decision = decode("batch-decisions.json");

        assertThat(decision.request().isAllowed()).isTrue();
        assertThat(decision.request().getPredicate())
                .as("the label expression is stripped from the row residual")
                .isEqualTo(Comparison.lessOrEquals(entity("total_spend"), Scalar.of(new BigDecimal("500"))));
        assertThat(decision.templates())
                .as("a capability without any branch is not permitted and is not advertised")
                .containsOnlyKeys("item:update", "relation:add:contacts");
        assertThat(decision.templates().get("item:update"))
                .isEqualTo(Comparison.less(entity("total_spend"), Scalar.of(new BigDecimal("100"))));
        assertThat(ThunkExpression.maybeValue(decision.templates().get("relation:add:contacts")))
                .as("a capability without a residual is unconditionally permitted")
                .contains(true);
    }

    @Test
    void capabilityNamedRequestIsNotRequestAuthorization() {
        var decision = decode("form-capability-named-request.json");

        assertThat(decision.request().isAllowed())
                .as("only the unwrapped 'request' label authorizes the actual request")
                .isFalse();
        assertThat(decision.templates()).containsOnlyKeys("request");
        assertThat(ThunkExpression.maybeValue(decision.templates().get("request"))).contains(true);
    }

    @Test
    void negatedOrWithResidualsAreNotAdvertised() {
        var decision = decode("unsupported-form-capabilities.json");

        assertThat(decision.request().hasPredicate()).isTrue();
        assertThat(decision.templates())
                .as("a negated or with residual cannot be represented as a row predicate")
                .containsOnlyKeys("item:update");
    }

    @Test
    void supportedDisjunctOfACapabilitySurvivesAnUnsupportedOne() {
        var decision = decode("disjuncted-form-capability.json");

        assertThat(decision.templates())
                .as("only the branch that is a row predicate is left")
                .containsOnlyKeys("item:update");
        assertThat(decision.templates().get("item:update"))
                .isEqualTo(Comparison.less(entity("total_spend"), Scalar.of(new BigDecimal("100"))));
    }

    @Test
    void unresolvableCapabilityResidualIsNotAdvertised() {
        var decision = decode("unresolvable-form-capability.json");

        assertThat(decision.request().hasPredicate()).isTrue();
        assertThat(decision.templates())
                .as("'startswith' cannot be translated to a row predicate")
                .containsOnlyKeys("item:delete");
    }

    @Test
    void supportModuleReferenceOnlyInvalidatesItsOwnCapability() {
        var decision = decode("support-module-reference.json");

        assertThat(decision.request().isAllowed()).isTrue();
        assertThat(decision.templates())
                .as("a reference to policy data is not a row predicate and not a grant")
                .containsOnlyKeys("relation:add:contacts");
    }

    @Test
    void unsupportedRequestDecisionIsRejected() {
        assertThatThrownBy(() -> decode("unsupported-request-decision.json"))
                .as("a residual with a negated term cannot authorize the actual request")
                .isInstanceOf(UnusablePolicyDecisionException.class);
    }

    @Test
    void unknownDecisionLabelIsRejected() {
        var response = json("""
                {"result": {"queries": [[
                  {"index": 0, "terms": [
                    {"type": "ref", "value": [{"type": "var", "value": "eq"}]},
                    {"type": "var", "value": "decision"},
                    {"type": "string", "value": "custom"}
                  ]}
                ]]}}
                """);

        assertThatThrownBy(() -> decoder.decode(response))
                .isInstanceOf(UnusablePolicyDecisionException.class);
    }

    @Test
    void missingQuerySetIsADeny() {
        var decision = decoder.decode(json("""
                {"result": {"queries": null}}
                """));

        assertThat(decision.request().isAllowed()).isFalse();
        assertThat(decision.templates()).isEmpty();
    }

    @Test
    void unconditionalDecisionsCarryNoPredicate() {
        var decision = decode("unconditional-decisions.json");

        assertThat(decision.request().isAllowed()).isTrue();
        assertThat(decision.request().hasPredicate()).isFalse();
        assertThat(ThunkExpression.maybeValue(decision.templates().get("item:delete"))).contains(true);
    }

    private static SymbolicReference entity(String attribute) {
        return SymbolicReference.of("entity", SymbolicReference.path(attribute));
    }

    private BatchDecision decode(String fixture) {
        return decoder.decode(fixture(fixture));
    }

    private static JsonNode fixture(String name) {
        try (InputStream stream = OpaBatchDecisionDecoderTest.class.getResourceAsStream("/opa/" + name)) {
            assertThat(stream).as("fixture %s", name).isNotNull();
            return new ObjectMapper().readTree(stream);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static JsonNode json(String value) {
        try {
            return new ObjectMapper().readTree(value);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
