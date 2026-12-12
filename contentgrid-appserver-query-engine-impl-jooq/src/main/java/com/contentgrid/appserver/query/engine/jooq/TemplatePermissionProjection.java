package com.contentgrid.appserver.query.engine.jooq;

import com.contentgrid.appserver.application.model.Application;
import com.contentgrid.appserver.application.model.Entity;
import com.contentgrid.appserver.query.engine.api.exception.InvalidThunkExpressionException;
import com.contentgrid.appserver.query.engine.jooq.thunk.JOOQThunkExpressionResolver;
import com.contentgrid.appserver.query.engine.jooq.thunk.JOOQThunkExpressionResolver.JOOQContext;
import com.contentgrid.thunx.predicates.model.BooleanOperation;
import com.contentgrid.thunx.predicates.model.Comparison;
import com.contentgrid.thunx.predicates.model.FunctionExpression;
import com.contentgrid.thunx.predicates.model.FunctionExpression.Operator;
import com.contentgrid.thunx.predicates.model.LogicalOperation;
import com.contentgrid.thunx.predicates.model.Scalar;
import com.contentgrid.thunx.predicates.model.SymbolicReference;
import com.contentgrid.thunx.predicates.model.SymbolicReference.StringPathElement;
import com.contentgrid.thunx.predicates.model.ThunkExpression;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.NonNull;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.impl.DSL;

/**
 * The template permissions of one request, translated to boolean select fields so that a single row read also
 * carries the per-row permission result.
 * <p>
 * A label with a constant {@code true} predicate needs no SQL and is allowed on every row; a constant
 * {@code false} label is omitted. Every distinct nonconstant predicate becomes one typed select field, shared by
 * all labels that require it, under an alias that cannot collide with a model column. A predicate that the SQL
 * translation does not support is omitted, so its labels are never advertised. Only translation failures are
 * omitted: errors while executing the query are not permissions and propagate as usual.
 */
final class TemplatePermissionProjection {

    private static final String ALIAS_PREFIX = "_template_permission_";

    private static final JOOQThunkExpressionResolver RESOLVER = new JOOQThunkExpressionResolver();

    private static final TemplatePermissionProjection EMPTY =
            new TemplatePermissionProjection(List.of(), Map.of(), Set.of());

    private final List<Field<?>> fields;
    private final Map<String, Field<Boolean>> fieldsByAction;
    private final Set<String> constantActions;

    private TemplatePermissionProjection(List<Field<?>> fields, Map<String, Field<Boolean>> fieldsByAction,
            Set<String> constantActions) {
        this.fields = fields;
        this.fieldsByAction = fieldsByAction;
        this.constantActions = constantActions;
    }

    static TemplatePermissionProjection forPredicates(@NonNull Application application, @NonNull Entity entity,
            @NonNull Map<String, ThunkExpression<Boolean>> templatePredicates) {
        if (templatePredicates.isEmpty()) {
            return EMPTY;
        }

        var usedAliases = usedColumnNames(entity);
        var fieldByPredicate = new LinkedHashMap<ThunkExpression<Boolean>, Field<Boolean>>();
        var fieldsByAction = new LinkedHashMap<String, Field<Boolean>>();
        var constantActions = new LinkedHashSet<String>();
        var aliasIndex = 0;

        for (var entry : templatePredicates.entrySet()) {
            var action = entry.getKey();
            var predicate = entry.getValue();

            var maybeValue = ThunkExpression.maybeValue(predicate);
            if (maybeValue.isPresent()) {
                if (Boolean.TRUE.equals(maybeValue.get())) {
                    constantActions.add(action);
                }
                continue;
            }

            var translatable = rewriteUuidPrimaryKeyLiterals(predicate, entity);
            var field = fieldByPredicate.get(translatable);
            if (field == null) {
                try {
                    // The symbolic reference resolver remembers the relation variables it has used, so every
                    // predicate translates against its own context and cannot invalidate another predicate.
                    var condition = RESOLVER.resolveExpression(translatable, new JOOQContext(application, entity));
                    var alias = nextAlias(usedAliases, aliasIndex);
                    field = DSL.field(condition).as(alias);
                    usedAliases.add(alias);
                } catch (InvalidThunkExpressionException e) {
                    // Unsupported by the SQL translation: the labels of this predicate are not advertised
                    continue;
                }
                aliasIndex += 1;
                fieldByPredicate.put(translatable, field);
            }
            fieldsByAction.put(action, field);
        }

        if (fieldByPredicate.isEmpty() && constantActions.isEmpty()) {
            return EMPTY;
        }

        return new TemplatePermissionProjection(
                List.copyOf(fieldByPredicate.values()),
                Collections.unmodifiableMap(fieldsByAction),
                Collections.unmodifiableSet(constantActions)
        );
    }

    /**
     * The typed fields to add to the row read, one per distinct nonconstant predicate.
     */
    List<Field<?>> getFields() {
        return fields;
    }

    /**
     * Whether this projection has any SQL field or constant permission to carry.
     */
    boolean isEmpty() {
        return fields.isEmpty() && constantActions.isEmpty();
    }

    /**
     * The action labels whose predicate evaluated to {@code true} for the given row. A {@code NULL} projection
     * result is not a grant.
     */
    Set<String> allowedActions(Record record) {
        if (isEmpty()) {
            return Set.of();
        }
        var allowed = new LinkedHashSet<>(constantActions);
        fieldsByAction.forEach((action, field) -> {
            if (Boolean.TRUE.equals(record.get(field))) {
                allowed.add(action);
            }
        });
        return Collections.unmodifiableSet(allowed);
    }

    private static Set<String> usedColumnNames(Entity entity) {
        return Arrays.stream(JOOQUtils.resolveAttributeFields(entity))
                .map(Field::getName)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static String nextAlias(Set<String> usedAliases, int startIndex) {
        var aliasIndex = startIndex;
        while (usedAliases.contains(ALIAS_PREFIX + aliasIndex)) {
            aliasIndex += 1;
        }
        return ALIAS_PREFIX + aliasIndex;
    }

    /**
     * OPA's JSON form can compare the UUID primary key to a string literal. That comparison is not translatable
     * as-is, so a canonical UUID string is translated to a typed UUID literal, which keeps the equality exact and
     * indexed. Noncanonical strings are left alone and simply do not match.
     */
    private static ThunkExpression<Boolean> rewriteUuidPrimaryKeyLiterals(ThunkExpression<Boolean> predicate,
            Entity entity) {
        if (!(predicate instanceof FunctionExpression<?> function)) {
            return predicate;
        }
        return switch (function.getOperator()) {
            case EQUALS, NOT_EQUAL_TO -> rewriteComparison((Comparison) function, entity);
            case AND -> LogicalOperation.uncheckedConjunction(rewriteTerms(function.getTerms(), entity));
            case OR -> LogicalOperation.uncheckedDisjunction(rewriteTerms(function.getTerms(), entity));
            default -> predicate;
        };
    }

    private static List<ThunkExpression<?>> rewriteTerms(List<? extends ThunkExpression<?>> terms, Entity entity) {
        return terms.stream()
                .map(term -> term instanceof BooleanOperation operation
                        ? (ThunkExpression<?>) rewriteUuidPrimaryKeyLiterals(operation, entity)
                        : term)
                .toList();
    }

    private static ThunkExpression<Boolean> rewriteComparison(Comparison comparison, Entity entity) {
        var left = comparison.getLeftTerm();
        var right = comparison.getRightTerm();

        var rightLiteral = primaryKeyLiteralFor(left, right, entity);
        if (rightLiteral.isPresent()) {
            return comparison(comparison.getOperator(), left, Scalar.of(rightLiteral.get()));
        }
        var leftLiteral = primaryKeyLiteralFor(right, left, entity);
        if (leftLiteral.isPresent()) {
            return comparison(comparison.getOperator(), Scalar.of(leftLiteral.get()), right);
        }
        return comparison;
    }

    private static Optional<UUID> primaryKeyLiteralFor(ThunkExpression<?> referenceTerm, ThunkExpression<?> scalarTerm,
            Entity entity) {
        if (!(referenceTerm instanceof SymbolicReference reference) || !referencesPrimaryKey(reference, entity)) {
            return Optional.empty();
        }
        if (!(scalarTerm instanceof Scalar<?> scalar) || !(scalar.getValue() instanceof String value)) {
            return Optional.empty();
        }
        return canonicalUuid(value);
    }

    private static boolean referencesPrimaryKey(SymbolicReference reference, Entity entity) {
        if (!reference.getSubject().getName().equals("entity")) {
            return false;
        }
        var path = reference.getPath();
        if (path.isEmpty()) {
            return false;
        }
        if (!(path.getLast() instanceof StringPathElement pathElement)) {
            return false;
        }
        var name = ((Scalar<String>) pathElement.getPath()).getValue();
        return entity.getPrimaryKey().getName().getValue().equals(name);
    }

    private static ThunkExpression<Boolean> comparison(Operator operator, ThunkExpression<?> left,
            ThunkExpression<?> right) {
        return switch (operator) {
            case EQUALS -> Comparison.areEqual(left, right);
            case NOT_EQUAL_TO -> Comparison.notEqual(left, right);
            default -> throw new IllegalArgumentException("Unsupported comparison operator '%s'".formatted(operator));
        };
    }

    private static Optional<UUID> canonicalUuid(String value) {
        try {
            var uuid = UUID.fromString(value);
            return uuid.toString().equals(value) ? Optional.of(uuid) : Optional.empty();
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
