package com.contentgrid.appserver.query.engine.jooq;

import com.contentgrid.appserver.application.model.Application;
import com.contentgrid.appserver.application.model.Entity;
import com.contentgrid.appserver.application.model.attributes.Attribute;
import com.contentgrid.appserver.application.model.attributes.CompositeAttribute;
import com.contentgrid.appserver.application.model.attributes.ContentAttribute;
import com.contentgrid.appserver.application.model.attributes.MultivalueAttribute;
import com.contentgrid.appserver.application.model.attributes.SimpleAttribute;
import com.contentgrid.appserver.application.model.attributes.flags.CreatedDateFlag;
import com.contentgrid.appserver.application.model.attributes.flags.CreatorFlag;
import com.contentgrid.appserver.application.model.attributes.flags.ETagFlag;
import com.contentgrid.appserver.application.model.attributes.flags.ModifiedDateFlag;
import com.contentgrid.appserver.application.model.attributes.flags.ModifierFlag;
import com.contentgrid.appserver.application.model.exceptions.InvalidArgumentModelException;
import com.contentgrid.appserver.application.model.values.ColumnName;
import com.contentgrid.appserver.application.model.values.TableName;
import com.contentgrid.appserver.domain.values.EntityId;
import com.contentgrid.appserver.domain.values.ItemCount;
import com.contentgrid.appserver.query.engine.api.data.AttributeData;
import com.contentgrid.appserver.query.engine.api.data.CompositeAttributeData;
import com.contentgrid.appserver.query.engine.api.data.EntityData;
import com.contentgrid.appserver.query.engine.api.data.EntityRevisionData;
import com.contentgrid.appserver.query.engine.api.data.OffsetData;
import com.contentgrid.appserver.query.engine.api.data.QueryPageData;
import com.contentgrid.appserver.query.engine.api.data.RevisionSliceData;
import com.contentgrid.appserver.query.engine.api.exception.EntityHistoryUnavailableException;
import com.contentgrid.appserver.query.engine.jooq.count.JOOQCountStrategy;
import com.contentgrid.appserver.query.engine.jooq.resolver.DSLContextResolver;
import com.contentgrid.appserver.query.engine.jooq.thunk.JOOQThunkExpressionResolver;
import com.contentgrid.appserver.query.engine.jooq.thunk.JOOQThunkExpressionResolver.JOOQContext;
import com.contentgrid.thunx.predicates.model.ThunkExpression;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.DataType;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.SelectConditionStep;
import org.jooq.Table;
import org.jooq.exception.DataAccessException;
import org.jooq.impl.DSL;
import org.jooq.impl.SQLDataType;

/**
 * Maintains the typed revision history table of an opted-in entity.
 * <p>
 * Every committed change of the current row is copied into the history table in the same transaction. History rows are
 * immutable: a revision is inserted, never updated. The table is created by bootstrap mode, or by a deployment
 * migration for deployments that bootstrap elsewhere; writes fail with {@link EntityHistoryUnavailableException} when
 * neither provided it.
 */
@RequiredArgsConstructor
public class EntityHistoryStore {

    static final String TABLE_SUFFIX = "_history";

    /**
     * PostgreSQL silently truncates identifiers that are longer than this, which would make history tables or their
     * constraints collide without warning.
     */
    static final int POSTGRES_IDENTIFIER_MAX_LENGTH = 63;

    /**
     * Prefix of the revision metadata columns that the history table adds to a copy of the current row. An opted-in
     * entity may not use it for any of its own physical columns.
     */
    static final String RESERVED_COLUMN_PREFIX = "_revision_";

    static final ColumnName REVISION_NUMBER_COLUMN = ColumnName.of(RESERVED_COLUMN_PREFIX + "number");
    static final ColumnName REVISION_LABEL_COLUMN = ColumnName.of(RESERVED_COLUMN_PREFIX + "label");
    static final ColumnName REVISION_CREATED_AT_COLUMN = ColumnName.of(RESERVED_COLUMN_PREFIX + "created_at");

    static final String CREATED_LABEL = "Created";
    static final String BASELINE_LABEL = "Baseline";
    static final String METADATA_UPDATED_LABEL = "Metadata updated";
    static final String FILE_REPLACED_LABEL = "File replaced";
    static final String DOCUMENT_UPDATED_LABEL = "Document updated";

    // A foreign key creates no index, and constraint names only have to be unique inside their own table
    private static final String FOREIGN_KEY_CONSTRAINT_SUFFIX = "_fkey";

    private static final TableName CURRENT_ITEM_ALIAS = TableName.of("current_item");
    private static final TableName HISTORY_ITEM_ALIAS = TableName.of("history_item");

    private static final JOOQThunkExpressionResolver RESOLVER = new JOOQThunkExpressionResolver();

    @NonNull
    private final DSLContextResolver resolver;

    @NonNull
    private final JOOQCountStrategy countStrategy;

    /**
     * The layout of the history table of one versioned entity.
     * <p>
     * The history key column reuses the physical primary-key column name of the current table, so the history primary
     * key is that column together with the revision number and the foreign key references the current primary key.
     */
    record HistoryTable(
            Table<?> table,
            Field<UUID> primaryKey,
            Field<Long> revisionNumber,
            Field<String> revisionLabel,
            Field<Instant> revisionCreatedAt,
            List<Field<?>> snapshotFields
    ) {

        Field<?>[] insertFields() {
            return Stream.concat(
                    Stream.of(primaryKey, revisionNumber, revisionLabel, revisionCreatedAt),
                    snapshotFields.stream()
            ).toArray(Field[]::new);
        }
    }

    static HistoryTable historyTable(@NonNull Entity entity) {
        if (!entity.isVersioningEnabled()) {
            throw new IllegalArgumentException("Entity %s does not have versioning enabled".formatted(entity.getName()));
        }
        validateRevisionColumnPrefix(entity);
        var tableName = historyTableName(entity);
        var primaryKeyColumn = entity.getPrimaryKey().getColumn();
        var snapshotFields = snapshotFields(entity);
        return new HistoryTable(
                DSL.table(DSL.name(tableName)),
                DSL.field(DSL.name(primaryKeyColumn.getValue()), SQLDataType.UUID),
                DSL.field(DSL.name(REVISION_NUMBER_COLUMN.getValue()), SQLDataType.BIGINT),
                DSL.field(DSL.name(REVISION_LABEL_COLUMN.getValue()), SQLDataType.CLOB),
                DSL.field(DSL.name(REVISION_CREATED_AT_COLUMN.getValue()), SQLDataType.INSTANT),
                snapshotFields
        );
    }

    /**
     * Rejects a versioned entity that uses the revision prefix for one of its own physical columns.
     * <p>
     * The history table adds the revision metadata columns next to a copy of the current columns, so a model column
     * with that prefix would make the projection ambiguous. Every model-supplied physical column is checked, including
     * nested attributes and the ETag, before any DDL is executed or a lookup is resolved.
     */
    private static void validateRevisionColumnPrefix(@NonNull Entity entity) {
        entity.getAllAttributes().stream()
                .flatMap(attribute -> attribute.getColumns().stream())
                .filter(column -> column.getValue().startsWith(RESERVED_COLUMN_PREFIX))
                .findFirst()
                .ifPresent(column -> {
                    throw new InvalidArgumentModelException(
                            "Column '%s' of entity %s uses the prefix %s that is reserved for the revision columns of a versioned entity; rename the column to enable versioning"
                                    .formatted(column, entity.getName(), RESERVED_COLUMN_PREFIX));
                });
    }

    private static String historyTableName(@NonNull Entity entity) {
        var tableName = entity.getTable().getValue();
        var historyTableName = tableName + TABLE_SUFFIX;
        if (historyTableName.getBytes(StandardCharsets.UTF_8).length > POSTGRES_IDENTIFIER_MAX_LENGTH) {
            throw new InvalidArgumentModelException(
                    "History table '%s' of entity %s is longer than the PostgreSQL identifier limit of %d bytes; shorten the table name"
                            .formatted(historyTableName, entity.getName(), POSTGRES_IDENTIFIER_MAX_LENGTH));
        }
        return historyTableName;
    }

    private static List<Field<?>> snapshotFields(@NonNull Entity entity) {
        return entity.nestedAttributes()
                .flatMap(entry -> switch (entry.getAttribute()) {
                    // The ETag is not part of a revision; revisions are numbered separately
                    case SimpleAttribute simpleAttribute when simpleAttribute.hasFlag(ETagFlag.class) ->
                            Stream.empty();
                    case SimpleAttribute simpleAttribute ->
                            Stream.of(JOOQUtils.resolveField(simpleAttribute));
                    case MultivalueAttribute multivalueAttribute ->
                            Stream.of(JOOQUtils.resolveField(multivalueAttribute));
                    case CompositeAttribute ignored -> Stream.empty();
                })
                .toList();
    }

    /**
     * Fails when the history table of this entity cannot be addressed unambiguously in PostgreSQL.
     */
    void validateHistoryLayout(@NonNull Entity entity) {
        historyTable(entity);
    }

    /**
     * Reads a page of the revisions of one entity, in descending revision number order.
     * <p>
     * A revision is only returned when the predicate passes for the current row and for the historical state of that
     * revision. Both checks are part of the query, so hidden revisions are filtered before paging and counting, and a
     * historical content reference is never resolved before it is authorized.
     */
    RevisionSliceData findRevisions(@NonNull Application application, @NonNull Entity entity,
            @NonNull EntityId entityId, @NonNull ThunkExpression<Boolean> permitReadPredicate,
            @NonNull QueryPageData page) {
        var history = historyTable(entity);
        var offsetData = switch (page) {
            case OffsetData offset -> offset;
        };
        var revisions = visibleRevisions(application, entity, entityId, permitReadPredicate, history)
                .orderBy(qualified(history.revisionNumber()).desc())
                .offset(offsetData.getOffset())
                .limit(offsetData.getLimit())
                .fetch()
                .intoMaps()
                .stream()
                .map(row -> mapRevision(entity, row))
                .toList();
        return RevisionSliceData.builder()
                .revisions(revisions)
                .build();
    }

    /**
     * Reads a single revision of one entity, when the predicate passes for both the current row and the historical
     * state of that revision.
     *
     * @return the revision, or empty when it does not exist or is not readable
     */
    Optional<EntityRevisionData> findRevision(@NonNull Application application, @NonNull Entity entity,
            @NonNull EntityId entityId, long revisionNumber,
            @NonNull ThunkExpression<Boolean> permitReadPredicate) {
        var history = historyTable(entity);
        return visibleRevisions(application, entity, entityId, permitReadPredicate, history)
                .and(qualified(history.revisionNumber()).eq(revisionNumber))
                .fetchOptional()
                .map(Record::intoMap)
                .map(row -> mapRevision(entity, row));
    }

    /**
     * Counts the revisions of one entity that pass both read checks.
     */
    ItemCount countRevisions(@NonNull Application application, @NonNull Entity entity, @NonNull EntityId entityId,
            @NonNull ThunkExpression<Boolean> permitReadPredicate) {
        var history = historyTable(entity);
        return countStrategy.count(resolver.resolve(application),
                visibleRevisions(application, entity, entityId, permitReadPredicate, history));
    }

    /**
     * Joins the history of an entity with its current row, requiring read access to both.
     */
    private SelectConditionStep<Record> visibleRevisions(@NonNull Application application, @NonNull Entity entity,
            @NonNull EntityId entityId, @NonNull ThunkExpression<Boolean> permitReadPredicate,
            @NonNull HistoryTable history) {
        var historyTable = JOOQUtils.resolveTable(TableName.of(history.table().getName()), HISTORY_ITEM_ALIAS);
        var currentTable = JOOQUtils.resolveTable(entity, CURRENT_ITEM_ALIAS);
        var revisionPrimaryKey = qualified(history.primaryKey());

        // The versioning opt-in is rejected for relation endpoints, so a read predicate cannot traverse relations,
        // and binding it to a separate alias for each side cannot generate colliding join aliases.
        var currentReadCheck = RESOLVER.resolveExpression(permitReadPredicate,
                new JOOQContext(application, entity, CURRENT_ITEM_ALIAS));
        var historicalReadCheck = RESOLVER.resolveExpression(permitReadPredicate,
                new JOOQContext(application, entity, HISTORY_ITEM_ALIAS));

        return resolver.resolve(application)
                .select(revisionFields(entity, history))
                .from(historyTable)
                .join(currentTable).on(JOOQUtils.resolvePrimaryKey(CURRENT_ITEM_ALIAS, entity).eq(revisionPrimaryKey))
                .where(revisionPrimaryKey.eq(entityId.getValue()))
                .and(currentReadCheck)
                .and(historicalReadCheck);
    }

    /**
     * The typed projection of a revision, qualified with the alias of the history table.
     * <p>
     * The history table has no separate column for the entity id and no ETag column: the entity id is read from the
     * column that reuses the physical primary-key name, and a revision has no version. There is no fallback to current
     * columns.
     */
    private static Field<?>[] revisionFields(@NonNull Entity entity, @NonNull HistoryTable history) {
        var primaryKeyName = entity.getPrimaryKey().getColumn().getValue();
        return Stream.concat(
                Stream.<Field<?>>of(
                        qualified(history.revisionNumber()),
                        qualified(history.revisionLabel()),
                        qualified(history.revisionCreatedAt()),
                        qualified(history.primaryKey()).as(primaryKeyName)
                ),
                history.snapshotFields().stream().map(EntityHistoryStore::qualified)
        ).toArray(Field[]::new);
    }

    private static EntityRevisionData mapRevision(@NonNull Entity entity, @NonNull Map<String, Object> row) {
        return new EntityRevisionData(
                EntityDataMapper.from(entity, row),
                ((Number) row.get(REVISION_NUMBER_COLUMN.getValue())).longValue(),
                (String) row.get(REVISION_LABEL_COLUMN.getValue()),
                (Instant) row.get(REVISION_CREATED_AT_COLUMN.getValue())
        );
    }

    private static <T> Field<T> qualified(@NonNull Field<T> field) {
        return DSL.field(DSL.name(HISTORY_ITEM_ALIAS.getValue(), field.getName()), field.getDataType());
    }

    void createHistoryTable(@NonNull Application application, @NonNull Entity entity) {
        var history = historyTable(entity);
        var primaryKeyColumn = entity.getPrimaryKey().getColumn().getValue();
        var step = resolver.resolve(application)
                .createTableIfNotExists(history.table())
                .column(history.primaryKey(), notNull(history.primaryKey()))
                .column(history.revisionNumber(), notNull(history.revisionNumber()))
                .column(history.revisionLabel(), notNull(history.revisionLabel()))
                .column(history.revisionCreatedAt(), notNull(history.revisionCreatedAt()));
        for (var field : history.snapshotFields()) {
            // A snapshot copies whatever the current row holds, including absent optional values
            step = step.column(field, field.getDataType().nullable(true));
        }
        // The primary key stays unnamed: PostgreSQL backs it with an index, and index names must be unique per schema,
        // so a fixed constraint name would collide as soon as a second entity is versioned. The generated name is
        // derived from the history table name and de-duplicated by PostgreSQL.
        step.primaryKey(history.primaryKey(), history.revisionNumber())
                .constraint(DSL.constraint(DSL.name(primaryKeyColumn + FOREIGN_KEY_CONSTRAINT_SUFFIX))
                        .foreignKey(history.primaryKey())
                        .references(JOOQUtils.resolveTable(entity), JOOQUtils.resolvePrimaryKey(entity))
                        .onDeleteCascade())
                .execute();
    }

    void dropHistoryTable(@NonNull Application application, @NonNull Entity entity) {
        resolver.resolve(application)
                .dropTableIfExists(historyTable(entity).table())
                .execute();
    }

    /**
     * Backfills revision 1 for every current row that has no revision yet.
     * <p>
     * This is repeatable: restarting the bootstrapping application does not create another baseline, and existing
     * revisions are never rewritten.
     */
    void insertBaselineRevisions(@NonNull Application application, @NonNull Entity entity) {
        var dslContext = resolver.resolve(application);
        var history = historyTable(entity);
        // Alias the current table and qualify the history column, so neither can be shadowed in the correlation
        var currentAlias = TableName.of("baseline_current");
        var current = JOOQUtils.resolveTable(entity, currentAlias);
        var currentId = JOOQUtils.resolvePrimaryKey(currentAlias, entity);
        // Both tables have a column with the physical primary-key name, so the history column must stay qualified
        var historyPrimaryKey = DSL.field(
                DSL.name(history.table().getName(), history.primaryKey().getName()), SQLDataType.UUID);
        var hasRevisions = DSL.exists(DSL.selectOne()
                .from(history.table())
                .where(historyPrimaryKey.eq(currentId)));

        dslContext.insertInto(history.table(), history.insertFields())
                .select(DSL.select(selectFields(history, currentId, 1L, BASELINE_LABEL))
                        .from(current)
                        .where(DSL.not(hasRevisions)))
                .execute();
    }

    /**
     * Locks the current row, so concurrent writers of the same entity serialize before taking a revision number.
     */
    void lockCurrentRow(@NonNull Application application, @NonNull Entity entity, @NonNull EntityId entityId) {
        var dslContext = resolver.resolve(application);
        var primaryKey = JOOQUtils.resolvePrimaryKey(entity);
        dslContext.select(primaryKey)
                .from(JOOQUtils.resolveTable(entity))
                .where(primaryKey.eq(entityId.getValue()))
                .forUpdate()
                .fetchOptional();
    }

    /**
     * Records revision 1 of a newly created entity.
     */
    void insertInitialRevision(@NonNull Application application, @NonNull Entity entity, @NonNull EntityId entityId) {
        var dslContext = resolver.resolve(application);
        var history = historyTable(entity);
        try {
            insertFromCurrentRow(dslContext, entity, history, entityId, 1L, CREATED_LABEL);
        } catch (DataAccessException e) {
            throw historyUnavailable(entity, e);
        }
    }

    /**
     * Records the resulting state of an update, unless the update did not change any versioned field.
     */
    void insertUpdateRevision(@NonNull Application application, @NonNull Entity entity, @NonNull EntityId entityId,
            @NonNull EntityData previous, @NonNull EntityData updated) {
        var label = labelForChange(entity, previous, updated);
        if (label == null) {
            // A metadata no-op, or a change that only touched generated audit fields or the ETag, is not a revision
            return;
        }
        var dslContext = resolver.resolve(application);
        var history = historyTable(entity);
        try {
            insertFromCurrentRow(dslContext, entity, history, entityId, nextRevisionNumber(dslContext, history, entityId), label);
        } catch (DataAccessException e) {
            throw historyUnavailable(entity, e);
        }
    }

    private void insertFromCurrentRow(@NonNull DSLContext dslContext, @NonNull Entity entity,
            @NonNull HistoryTable history, @NonNull EntityId entityId, long revisionNumber, @NonNull String label) {
        var current = JOOQUtils.resolveTable(entity);
        var currentId = JOOQUtils.resolvePrimaryKey(entity);
        dslContext.insertInto(history.table(), history.insertFields())
                .select(DSL.select(selectFields(history, currentId, revisionNumber, label))
                        .from(current)
                        .where(currentId.eq(entityId.getValue())))
                .execute();
    }

    /**
     * The fields selected from the current row, prefixed with the revision metadata.
     * <p>
     * The snapshot is copied from the committed current row, so it reuses the persisted content references instead of
     * copying file bytes.
     */
    private Field<?>[] selectFields(@NonNull HistoryTable history, @NonNull Field<UUID> currentId,
            long revisionNumber, @NonNull String label) {
        return Stream.concat(
                Stream.<Field<?>>of(
                        currentId,
                        DSL.val(revisionNumber, Long.class),
                        DSL.val(label, String.class),
                        DSL.currentTimestamp().cast(SQLDataType.INSTANT)),
                history.snapshotFields().stream()
        ).toArray(Field[]::new);
    }

    private long nextRevisionNumber(@NonNull DSLContext dslContext, @NonNull HistoryTable history,
            @NonNull EntityId entityId) {
        var highestRevision = dslContext.select(DSL.max(history.revisionNumber()))
                .from(history.table())
                .where(history.primaryKey().eq(entityId.getValue()))
                .fetchOne(0, Long.class);
        if (highestRevision == null) {
            throw new EntityHistoryUnavailableException(
                    "History table '%s' has no 'Baseline' revision for id %s; run the deployment migration that backfills revision 1 before writing"
                            .formatted(history.table().getName(), entityId.getValue()));
        }
        return highestRevision + 1;
    }

    private static EntityHistoryUnavailableException historyUnavailable(@NonNull Entity entity, @NonNull DataAccessException cause) {
        return new EntityHistoryUnavailableException(
                "History table '%s' of entity %s is not available; create it through the deployment migration or bootstrap mode before writing"
                        .formatted(entity.getTable().getValue() + TABLE_SUFFIX, entity.getName()), cause);
    }

    /**
     * The label describing what changed between two committed states.
     *
     * @return the label of the new revision, or {@code null} when nothing versioned changed
     */
    static String labelForChange(@NonNull Entity entity, @NonNull EntityData previous, @NonNull EntityData updated) {
        var change = Change.NONE;
        for (var attribute : entity.getAttributes()) {
            change = change.merge(detectChange(attribute,
                    previous.getAttributeByName(attribute.getName()).orElse(null),
                    updated.getAttributeByName(attribute.getName()).orElse(null)));
        }
        if (change.file() && change.metadata()) {
            return DOCUMENT_UPDATED_LABEL;
        }
        if (change.file()) {
            return FILE_REPLACED_LABEL;
        }
        if (change.metadata()) {
            return METADATA_UPDATED_LABEL;
        }
        return null;
    }

    private static Change detectChange(@NonNull Attribute attribute, AttributeData before, AttributeData after) {
        if (isGenerated(attribute)) {
            return Change.NONE;
        }
        if (Objects.equals(before, after)) {
            return Change.NONE;
        }
        return switch (attribute) {
            case ContentAttribute ignored -> Change.FILE;
            case CompositeAttribute compositeAttribute -> {
                var change = Change.NONE;
                for (var child : compositeAttribute.getAttributes()) {
                    change = change.merge(detectChange(child,
                            getAttribute(before, child),
                            getAttribute(after, child)));
                }
                yield change;
            }
            case MultivalueAttribute ignored -> Change.METADATA;
            case SimpleAttribute ignored -> Change.METADATA;
        };
    }

    private static AttributeData getAttribute(AttributeData data, Attribute attribute) {
        if (data instanceof CompositeAttributeData compositeAttributeData) {
            return compositeAttributeData.getAttributeByName(attribute.getName()).orElse(null);
        }
        return null;
    }

    private static boolean isGenerated(@NonNull Attribute attribute) {
        return attribute.hasFlag(ETagFlag.class)
                || attribute.hasFlag(CreatedDateFlag.class)
                || attribute.hasFlag(ModifiedDateFlag.class)
                || attribute.hasFlag(CreatorFlag.class)
                || attribute.hasFlag(ModifierFlag.class);
    }

    private record Change(boolean metadata, boolean file) {

        static final Change NONE = new Change(false, false);
        static final Change METADATA = new Change(true, false);
        static final Change FILE = new Change(false, true);

        Change merge(Change other) {
            return new Change(this.metadata || other.metadata, this.file || other.file);
        }
    }

    private static DataType<?> notNull(Field<?> field) {
        return field.getDataType().nullable(false);
    }

}
