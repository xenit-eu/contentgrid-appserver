package com.contentgrid.appserver.query.engine.jooq;

import com.contentgrid.appserver.application.model.Application;
import com.contentgrid.appserver.application.model.Constraint.RequiredConstraint;
import com.contentgrid.appserver.application.model.Entity;
import com.contentgrid.appserver.application.model.attributes.CompositeAttribute;
import com.contentgrid.appserver.application.model.attributes.MultivalueAttribute;
import com.contentgrid.appserver.application.model.attributes.SimpleAttribute;
import com.contentgrid.appserver.application.model.attributes.flags.ETagFlag;
import com.contentgrid.appserver.application.model.relations.Relation;
import com.contentgrid.appserver.application.model.values.ColumnName;
import com.contentgrid.appserver.application.model.values.TableName;
import com.contentgrid.appserver.query.engine.jooq.strategy.HasSourceTableColumnRef;
import com.contentgrid.appserver.query.engine.jooq.strategy.JOOQRelationStrategyFactory;
import java.lang.reflect.Array;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.NonNull;
import lombok.experimental.UtilityClass;
import org.jooq.Allow;
import org.jooq.Condition;
import org.jooq.DataType;
import org.jooq.Field;
import org.jooq.SQLDialect;
import org.jooq.Table;
import org.jooq.impl.DSL;
import org.jooq.impl.DefaultDataType;
import org.jooq.impl.SQLDataType;

@UtilityClass
public class JOOQUtils {

    private static final DataType<String[]> TEXT_ARRAY = SQLDataType.CLOB.getArrayDataType();

    private static final DataType<Object> TSQUERY = SQLDataType.OTHER;

    private static final DataType<Object> REGCONFIG = new DefaultDataType<>(SQLDialect.POSTGRES, SQLDataType.OTHER, "regconfig");

    private static final DataType<Object> REGNAMESPACE = new DefaultDataType<>(SQLDialect.POSTGRES, SQLDataType.OTHER, "regnamespace");

    private static final String EXTENSIONS_SCHEMA = "extensions";

    public static final char HIGHLIGHT_START = '\u0002';
    public static final char HIGHLIGHT_STOP = '\u0003';

    private static final String HEADLINE_OPTIONS = "HighlightAll=true, StartSel=%c, StopSel=%c".formatted(HIGHLIGHT_START, HIGHLIGHT_STOP);

    public static Table<?> resolveTable(Entity entity) {
        return resolveTable(entity.getTable());
    }

    public static Table<?> resolveTable(TableName tableName) {
        return DSL.table(DSL.name(tableName.getValue()));
    }

    public static Table<?> resolveTable(Entity entity, TableName alias) {
        return resolveTable(entity.getTable(), alias);
    }

    public static Table<?> resolveTable(TableName tableName, TableName alias) {
        return DSL.table(DSL.name(tableName.getValue())).as(alias.getValue());
    }

    public static Field<?> resolveField(TableName alias, SimpleAttribute attribute) {
        return resolveField(alias, attribute.getColumn(), attribute.getType(), attribute.hasConstraint(RequiredConstraint.class));
    }

    public static Field<?> resolveField(SimpleAttribute attribute) {
        return resolveField(attribute.getColumn(), attribute.getType(), attribute.hasConstraint(RequiredConstraint.class));
    }

    public static Field<?> resolveField(MultivalueAttribute attribute) {
        return DSL.field(DSL.name(attribute.getColumn().getValue()), arrayDataType(attribute.getItemType()));
    }

    public static Field<?> resolveField(TableName alias, MultivalueAttribute attribute) {
        return DSL.field(DSL.name(alias.getValue(), attribute.getColumn().getValue()),
                arrayDataType(attribute.getItemType()));
    }

    public static Field<?> resolveField(ColumnName column, SimpleAttribute.Type type, boolean required) {
        return DSL.field(DSL.name(column.getValue()), resolveType(type, required));
    }

    public static Field<?> resolveField(TableName alias, ColumnName column, SimpleAttribute.Type type, boolean required) {
        return DSL.field(DSL.name(alias.getValue(), column.getValue()), resolveType(type, required));
    }

    public static Field<UUID> resolvePrimaryKey(Entity entity) {
        return resolvePrimaryKey(entity.getPrimaryKey());
    }

    public static Field<UUID> resolvePrimaryKey(SimpleAttribute primaryKey) {
        return (Field<UUID>) resolveField(primaryKey.getColumn(), primaryKey.getType(), true);
    }

    public static Field<UUID> resolvePrimaryKey(TableName alias, Entity entity) {
        return resolvePrimaryKey(alias, entity.getPrimaryKey());
    }

    public static Field<UUID> resolvePrimaryKey(TableName alias, SimpleAttribute primaryKey) {
        return (Field<UUID>) resolveField(alias, primaryKey.getColumn(), primaryKey.getType(), true);
    }

    public static Optional<Field<Long>> resolveVersionField(Entity entity) {
        return entity.getAttributes()
                .stream()
                .filter(attr -> attr.hasFlag(ETagFlag.class))
                .findFirst()
                .map(SimpleAttribute.class::cast)
                .map(attr -> (Field<Long>) resolveField(entity.getTable(), attr));
    }

    public static Field<?>[] resolveAttributeFields(Entity entity) {
        return Stream.concat(
                Stream.of(resolvePrimaryKey(entity)),
                entity.nestedAttributes()
                        .flatMap(entry -> switch (entry.getAttribute()) {
                            case SimpleAttribute simpleAttribute -> Stream.of(resolveField(simpleAttribute));
                            case MultivalueAttribute multivalueAttribute -> Stream.of(resolveField(multivalueAttribute));
                            case CompositeAttribute ignored -> Stream.of();
                        })
        ).toArray(Field[]::new);
    }

    private static DataType<?> resolveType(SimpleAttribute.Type type, boolean required) {
        var dataType = switch (type) {
            case UUID -> SQLDataType.UUID;
            case TEXT -> SQLDataType.CLOB;
            case LONG -> SQLDataType.BIGINT;
            case DOUBLE -> SQLDataType.DECIMAL;
            case BOOLEAN -> SQLDataType.BOOLEAN;
            case DATE -> SQLDataType.LOCALDATE;
            case DATETIME -> SQLDataType.INSTANT;
        };
        return dataType.nullable(!required);
    }

    @SuppressWarnings("unchecked")
    private static <T> DataType<T[]> arrayDataType(SimpleAttribute.Type itemType) {
        var arrayType = (DataType<T[]>) (DataType<?>) resolveType(itemType, true).getArrayDataType();
        var empty = (T[]) Array.newInstance(arrayType.getType().getComponentType(), 0);
        // The column is never null; an absent value is the empty set
        return arrayType.nullable(false).defaultValue(DSL.inline(empty, arrayType));
    }

    public static Condition generateFTSCondition(@NonNull Field<?> left, @NonNull Field<String> right, @NonNull String language) {
        return matchesTsquery(left, websearchToTsquery(language, right), language);
    }

    /**
     * Matches when the column matches any of the values, compared like the FTS condition.
     */
    public static Condition fullTextMatchesAny(@NonNull Field<?> column, @NonNull List<Field<String>> values,
            @NonNull String language) {
        return matchesTsquery(prefixSearchNormalize(column), anyOfTsquery(values, language), language);
    }

    @Allow.PlainSQL
    private static Condition matchesTsquery(Field<?> left, Field<Object> query, String language) {
        return DSL.condition("to_tsvector(?, ?) @@ ?", DSL.inline(language), left, query);
    }

    private static Field<Object> anyOfTsquery(List<Field<String>> values, String language) {
        return values.stream()
                // Normalized, just like in the FTS condition
                .map(v -> websearchToTsquery(language, prefixSearchNormalize(v)))
                .reduce(JOOQUtils::tsqueryOr)
                .orElseThrow(() -> new IllegalArgumentException("Needs at least one search value"));
    }

    public static Field<Object> websearchToTsquery(@NonNull String language, @NonNull Field<String> query) {
        return DSL.function(DSL.name("websearch_to_tsquery"), TSQUERY, DSL.inline(language), query);
    }

    @Allow.PlainSQL
    private static Field<Object> tsqueryOr(Field<Object> left, Field<Object> right) {
        return DSL.field("(? || ?)", TSQUERY, left, right);
    }

    public static @NonNull String ftsLanguage(@NonNull Locale locale) {
        return locale.getDisplayLanguage(Locale.ENGLISH);
    }

    /**
     * Marks every match of the given values in the requested column with HIGHLIGHT_START/HIGHLIGHT_STOP.
     */
    public static Field<String> headline(@NonNull Field<?> column,
                                         @NonNull List<Field<String>> values,
                                         @NonNull String language) {
        return DSL.function(DSL.name("ts_headline"), SQLDataType.CLOB,
                headlineConfig(language), column, anyOfTsquery(values, language), DSL.inline(HEADLINE_OPTIONS));
    }

    /**
     * The name of the text search configuration, in the extensions schema, that highlights full-text matches in
     * the given language regardless of accents.
     */
    public static @NonNull String headlineConfigName(@NonNull String language) {
        return "contentgrid_" + language.toLowerCase(Locale.ROOT);
    }

    private static Field<Object> headlineConfig(String language) {
        var oid = DSL.field(DSL.name("oid"));
        var cfgNamespace = DSL.field(DSL.name("cfgnamespace"));
        var cfgName = DSL.field(DSL.name("cfgname"), String.class);
        var accentInsensitive = DSL.field(DSL.select(DSL.cast(oid, REGCONFIG))
                .from(DSL.table(DSL.name("pg_catalog", "pg_ts_config")))
                .where(cfgNamespace.eq(DSL.cast(DSL.inline(EXTENSIONS_SCHEMA), REGNAMESPACE)))
                .and(cfgName.eq(DSL.inline(headlineConfigName(language)))));
        // Without the accent-insensitive configuration, accented words are not highlighted
        return DSL.coalesce(accentInsensitive, DSL.cast(DSL.inline(language), REGCONFIG));
    }

    /**
     * Marks the whole value of the column with HIGHLIGHT_START/HIGHLIGHT_STOP.
     */
    public static Field<String> highlightAll(@NonNull Field<String> column) {
        return DSL.concat(DSL.inline(String.valueOf(HIGHLIGHT_START)), column,
                DSL.inline(String.valueOf(HIGHLIGHT_STOP)));
    }

    /**
     * Marks the longest of the given prefixes that the column starts with, compared like the prefix search condition.
     * Null when none of the prefixes match.
     */
    public static Field<String> prefixHighlight(@NonNull Field<String> column, @NonNull List<Field<String>> prefixes) {
        var normalizedColumn = prefixSearchNormalize(column);
        // Takes the length of the un-normalized prefix, assuming normalization keeps the length.
        // It doesn't for e.g. "æ" -> "ae", which shifts the highlight by a character.
        // This is something we'll just accept for now, but may want to fix eventually.
        var lengths = prefixes.stream()
                .<Field<Integer>>map(p -> DSL.when(normalizedColumn.startsWith(prefixSearchNormalize(p)), DSL.length(p)))
                .toList();
        // greatest() ignores nulls, so prefixes that don't match drop out
        var length = DSL.greatest(lengths.getFirst(), lengths.subList(1, lengths.size()).toArray(Field<?>[]::new));
        return DSL.concat(
                DSL.inline(String.valueOf(HIGHLIGHT_START)),
                DSL.left(column, length),
                DSL.inline(String.valueOf(HIGHLIGHT_STOP)),
                DSL.substring(column, length.plus(1)));
    }

    @Allow.PlainSQL
    public static Field<String> normalize(Field<?> field) {
        return DSL.field(DSL.sql("normalize(?, NFKC)", field), String.class);
    }

    @Allow.PlainSQL
    public static Field<String> prefixSearchNormalize(Field<?> field) {
        return DSL.field(DSL.sql("extensions.contentgrid_prefix_search_normalize(?)", field), String.class);
    }

    public static Field<String[]> arraySearchNormalize(Field<?> field) {
        return DSL.function(DSL.name("extensions", "contentgrid_array_search_normalize"), TEXT_ARRAY, field);
    }

    public static Field<?>[] resolveRelationFields(@NonNull Application application, @NonNull Entity entity) {
        return application.getRelationsForSourceEntity(entity)
                .stream()
                .flatMap(relation -> {
                    if (JOOQRelationStrategyFactory.forRelation(relation) instanceof HasSourceTableColumnRef<Relation> hasSourceTableColumnRef) {
                        return Stream.of(hasSourceTableColumnRef.getSourceTableColumnRef(application, relation));
                    }
                    return Stream.empty();
                })
                .toArray(Field[]::new);
    }

    public static Field<?>[] resolveAttributeAndRelationFields(@NonNull Application application, @NonNull Entity entity) {
        return Stream.concat(
                Arrays.stream(resolveAttributeFields(entity)),
                Arrays.stream(resolveRelationFields(application, entity))
        ).toArray(Field[]::new);
    }
}
