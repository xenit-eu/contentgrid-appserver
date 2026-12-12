package com.contentgrid.appserver.security.opa.authorization;

import com.contentgrid.opa.rego.ast.Query;
import com.contentgrid.opa.rego.ast.QuerySet;
import com.contentgrid.thunx.pdp.PolicyDecision;
import com.contentgrid.thunx.pdp.PolicyDecisions;
import com.contentgrid.thunx.pdp.opa.QuerySetToThunkExpressionConverter;
import com.contentgrid.thunx.predicates.model.ThunkExpression;
import com.contentgrid.thunx.visitor.reducer.ThunkReducerVisitor;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Decodes one {@code /v1/compile} response of the HAL-FORMS batch query into the decision for the actual
 * request and the template predicates that policy permits for the row.
 * <p>
 * The wire contract is owned by the bundled {@code hal-form-decisions.rego} adapter: the policy optionally
 * exposes a {@code hal_form_permissions} set of form action labels ({@code item:update}, {@code item:delete},
 * {@code relation:add:<path>}, {@code relation:set:<path>}, {@code relation:clear:<path>}), and the adapter
 * combines it with {@code allow} in the {@code hal_form_batch.v1} set. Querying that set with the output
 * variable {@link #DECISION_VARIABLE} returns, per label, the disjunction of the branches that bind that
 * variable with a positive {@code eq} against the label.
 * <p>
 * Only the unwrapped string {@code "request"} is the actual request decision; every form action is wrapped as
 * {@code ["form", <action>]} so that an action named {@code request} cannot authorize a request.
 * <p>
 * OPA residuals can carry evaluation context that this decoder does not model: {@code negated} expressions,
 * {@code with} overrides, policy {@code data} references and anything but an {@code input.entity} row
 * reference. Nothing is approximated: an unsupported actual branch raises an
 * {@link UnusablePolicyDecisionException} instead of granting, and an unsupported form action branch is left
 * out of the result instead of being advertised.
 */
public class OpaBatchDecisionDecoder {

    /**
     * The output variable of the batch query that each branch binds to its decision label.
     */
    static final String DECISION_VARIABLE = "decision";

    /**
     * The unwrapped label that carries the actual request decision.
     */
    private static final String REQUEST_LABEL = "request";

    /**
     * The leading element of a wrapped form action label; the second element is the action.
     */
    private static final String FORM_LABEL = "form";

    /**
     * An expression that holds any other field than these carries evaluation context this decoder does not
     * model, such as {@code negated} or {@code with}.
     */
    private static final List<String> SUPPORTED_EXPRESSION_FIELDS = List.of("index", "terms");

    private static final String EQUALS_FUNCTION = "eq";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final QuerySetToThunkExpressionConverter converter = new QuerySetToThunkExpressionConverter();

    /**
     * @param compileResponse the raw OPA {@code /v1/compile} response of the batch query
     */
    public BatchDecision decode(JsonNode compileResponse) {
        Objects.requireNonNull(compileResponse, "compileResponse");

        var queries = querySetOf(compileResponse);
        if (queries.isEmpty()) {
            // OPA leaves the query set out when no branch can satisfy the query, which is a deny
            return new BatchDecision(PolicyDecisions.denied(), Map.of());
        }

        var requestBranches = new ArrayList<Query>();
        var templateBranches = new LinkedHashMap<String, List<Query>>();

        for (var branch : queries.get()) {
            var expressions = expressionsOf(branch);
            var label = labelOf(expressions);
            var residual = residualQuery(expressions, label);

            if (label.request()) {
                requestBranches.add(residual.orElseThrow(() -> new UnusablePolicyDecisionException(
                        "the policy decision for the actual request is not supported")));
            } else {
                residual.ifPresent(query -> templateBranches
                        .computeIfAbsent(label.action(), action -> new ArrayList<>())
                        .add(query));
            }
        }

        return new BatchDecision(requestDecision(requestBranches), templatePredicates(templateBranches));
    }

    private static Optional<ArrayNode> querySetOf(JsonNode compileResponse) {
        var queries = compileResponse.path("result").path("queries");
        if (queries.isMissingNode() || queries.isNull()) {
            return Optional.empty();
        }
        if (!(queries instanceof ArrayNode array)) {
            throw new UnusablePolicyDecisionException("the compile response does not hold a list of queries");
        }
        return Optional.of(array);
    }

    private static List<JsonNode> expressionsOf(JsonNode branch) {
        if (!(branch instanceof ArrayNode array) || array.isEmpty()) {
            throw new UnusablePolicyDecisionException("a policy decision branch holds no expressions");
        }
        var expressions = new ArrayList<JsonNode>(array.size());
        array.forEach(expressions::add);
        return List.copyOf(expressions);
    }

    private static Label labelOf(List<JsonNode> expressions) {
        Label label = null;
        for (int index = 0; index < expressions.size(); index++) {
            var terms = termsOf(expressions.get(index));
            if (!isDecisionLabel(terms)) {
                continue;
            }
            if (label != null) {
                throw new UnusablePolicyDecisionException(
                        "a policy decision branch binds more than one decision label");
            }
            label = decisionLabel(index, terms.get(2));
        }
        if (label == null) {
            throw new UnusablePolicyDecisionException("a policy decision branch binds no decision label");
        }
        return label;
    }

    private static boolean isDecisionLabel(List<JsonNode> terms) {
        return terms.size() == 3
                && isEqualsFunction(terms.get(0))
                && isDecisionVariable(terms.get(1));
    }

    private static boolean isEqualsFunction(JsonNode term) {
        if (!"ref".equals(term.path("type").asText())) {
            return false;
        }
        var path = term.path("value");
        return path.size() == 1
                && "var".equals(path.get(0).path("type").asText())
                && EQUALS_FUNCTION.equals(path.get(0).path("value").asText());
    }

    private static boolean isDecisionVariable(JsonNode term) {
        return "var".equals(term.path("type").asText())
                && DECISION_VARIABLE.equals(term.path("value").asText());
    }

    private static Label decisionLabel(int index, JsonNode value) {
        if ("string".equals(value.path("type").asText())) {
            if (REQUEST_LABEL.equals(value.path("value").asText())) {
                return new Label(index, true, null);
            }
            throw new UnusablePolicyDecisionException("a policy decision branch holds an unknown label");
        }

        var elements = value.path("value");
        if ("array".equals(value.path("type").asText())
                && elements.size() == 2
                && isText(elements.get(0), FORM_LABEL)
                && "string".equals(elements.get(1).path("type").asText())) {
            return new Label(index, false, elements.get(1).path("value").asText());
        }

        throw new UnusablePolicyDecisionException("a policy decision branch holds an unknown label");
    }

    private static boolean isText(JsonNode term, String value) {
        return "string".equals(term.path("type").asText()) && value.equals(term.path("value").asText());
    }

    /**
     * Turns the branch into the residual that is left after stripping the label binding, unless the branch
     * carries anything this decoder cannot represent as a row predicate.
     */
    private Optional<Query> residualQuery(List<JsonNode> expressions, Label label) {
        if (hasUnsupportedMetadata(expressions)) {
            return Optional.empty();
        }

        var residual = objectMapper.createArrayNode();
        for (int index = 0; index < expressions.size(); index++) {
            if (index == label.index()) {
                continue;
            }
            var terms = termsOf(expressions.get(index));
            if (terms.isEmpty() || !terms.stream().allMatch(OpaBatchDecisionDecoder::isSupportedTerm)) {
                return Optional.empty();
            }
            residual.add(expressions.get(index));
        }

        try {
            return Optional.of(objectMapper.treeToValue(residual, Query.class));
        } catch (JsonProcessingException e) {
            return Optional.empty();
        }
    }

    private static List<JsonNode> termsOf(JsonNode expression) {
        var terms = expression.path("terms");
        if (terms.isObject()) {
            // OPA writes the single term of a negated expression as an object instead of an array
            return List.of(terms);
        }
        if (!(terms instanceof ArrayNode array)) {
            return List.of();
        }
        var elements = new ArrayList<JsonNode>(array.size());
        array.forEach(elements::add);
        return List.copyOf(elements);
    }

    private static boolean hasUnsupportedMetadata(List<JsonNode> expressions) {
        return expressions.stream()
                .map(JsonNode::fieldNames)
                .anyMatch(OpaBatchDecisionDecoder::holdsUnsupportedField);
    }

    private static boolean holdsUnsupportedField(Iterator<String> fieldNames) {
        while (fieldNames.hasNext()) {
            if (!SUPPORTED_EXPRESSION_FIELDS.contains(fieldNames.next())) {
                return true;
            }
        }
        return false;
    }

    private static boolean isSupportedTerm(JsonNode term) {
        return switch (term.path("type").asText()) {
            case "string", "number", "boolean", "null" -> true;
            case "ref" -> isSupportedReference(term.path("value"));
            case "array", "set" -> allAreSupportedTerms(term.path("value"));
            // a bare variable, an object or a call cannot be related to a row predicate
            default -> false;
        };
    }

    private static boolean allAreSupportedTerms(JsonNode terms) {
        if (!(terms instanceof ArrayNode array)) {
            return false;
        }
        for (var term : array) {
            if (!isSupportedTerm(term)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isSupportedReference(JsonNode path) {
        if (!(path instanceof ArrayNode elements) || elements.isEmpty()) {
            return false;
        }
        if (!"var".equals(elements.get(0).path("type").asText())) {
            return false;
        }

        return switch (elements.get(0).path("value").asText()) {
            // policy data is not a row predicate; using it as a predicate would grant on policy internals
            case "data" -> false;
            case "input" -> elements.size() > 1
                    && isText(elements.get(1), "entity")
                    && allPathElementsAreSupported(elements, 2);
            default -> allPathElementsAreSupported(elements, 1);
        };
    }

    private static boolean allPathElementsAreSupported(ArrayNode elements, int from) {
        for (int index = from; index < elements.size(); index++) {
            var type = elements.get(index).path("type").asText();
            if (!type.equals("string") && !type.equals("number") && !type.equals("var")) {
                return false;
            }
        }
        return true;
    }

    private PolicyDecision requestDecision(List<Query> branches) {
        var predicate = predicateOf(branches).orElseThrow(() -> new UnusablePolicyDecisionException(
                "the policy decision for the actual request cannot be represented"));
        return ThunkExpression.maybeValue(predicate)
                .map(allowed -> allowed ? PolicyDecisions.allowed() : PolicyDecisions.denied())
                .orElseGet(() -> PolicyDecisions.conditional(predicate));
    }

    private Map<String, ThunkExpression<Boolean>> templatePredicates(Map<String, List<Query>> branchesByAction) {
        var predicates = new LinkedHashMap<String, ThunkExpression<Boolean>>();
        branchesByAction.forEach((action, branches) -> predicateOf(branches)
                // a template that can never be satisfied is not a template
                .filter(predicate -> ThunkExpression.maybeValue(predicate).orElse(true))
                .ifPresent(predicate -> predicates.put(action, predicate)));
        return predicates;
    }

    private Optional<ThunkExpression<Boolean>> predicateOf(List<Query> branches) {
        try {
            var expression = converter.convert(new QuerySet(branches));
            var reduced = expression.accept(ThunkReducerVisitor.DEFAULT_INSTANCE, null)
                    .assertResultType(Boolean.class);
            return Optional.of(reduced);
        } catch (UnsupportedOperationException | IllegalArgumentException e) {
            // an unsupported operation or a non-boolean residual is not a predicate the appserver can evaluate
            return Optional.empty();
        }
    }

    private record Label(int index, boolean request, String action) {

    }
}
