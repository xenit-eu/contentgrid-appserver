package com.contentgrid.appserver.query.engine.jooq;

import com.contentgrid.appserver.application.model.Application;
import com.contentgrid.appserver.application.model.Constraint.UniqueConstraint;
import com.contentgrid.appserver.application.model.Entity;
import com.contentgrid.appserver.application.model.attributes.Attribute;
import com.contentgrid.appserver.application.model.attributes.CompositeAttribute;
import com.contentgrid.appserver.application.model.attributes.MultivalueAttribute;
import com.contentgrid.appserver.application.model.attributes.SimpleAttribute;
import com.contentgrid.appserver.application.model.searchfilters.LocaleAwareSearchFilter;
import com.contentgrid.appserver.query.engine.api.TableCreator;
import com.contentgrid.appserver.query.engine.jooq.resolver.DSLContextResolver;
import com.contentgrid.appserver.query.engine.jooq.strategy.JOOQRelationStrategyFactory;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.jooq.Allow;
import org.jooq.CreateTableElementListStep;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.transaction.annotation.Transactional;

@RequiredArgsConstructor
@Transactional
public class JOOQTableCreator implements TableCreator {

    private final DSLContextResolver resolver;

    @Override
    public void createTables(Application application) {
        var dslContext = resolver.resolve(application);
        for (var entity : application.getEntities()) {
            createTableForEntity(dslContext, entity);
        }
        // Create relations after tables are created, so that each table referenced in the foreign key constraint exists
        for (var relation : application.getRelations()) {
            var strategy = JOOQRelationStrategyFactory.forRelation(relation);
            strategy.make(dslContext, application, relation);
        }
        // Create extensions schema and functions
        createSearchNormalizeFunctions(dslContext);
        createHeadlineConfigs(dslContext, application);
    }

    private void createTableForEntity(DSLContext dslContext, Entity entity) {
        var step = dslContext.createTableIfNotExists(entity.getTable().getValue())
                .column(JOOQUtils.resolvePrimaryKey(entity))
                .primaryKey(entity.getPrimaryKey().getColumn().getValue());
        for (var attribute : entity.getAttributes()) {
            step = createColumnsForAttribute(step, attribute);
        }
        step.execute();
    }

    private CreateTableElementListStep createColumnsForAttribute(CreateTableElementListStep step, Attribute attribute) {
        switch (attribute) {
            case SimpleAttribute simpleAttribute -> {
                var result = step.column(JOOQUtils.resolveField(simpleAttribute));
                if (simpleAttribute.hasConstraint(UniqueConstraint.class)) {
                    result = result.constraint(DSL.unique(simpleAttribute.getColumn().getValue()));
                }
                return result;
            }
            case MultivalueAttribute multivalueAttribute -> {
                return step.column(JOOQUtils.resolveField(multivalueAttribute));
            }
            case CompositeAttribute compositeAttribute -> {
                for (var nestedAttribute : compositeAttribute.getAttributes()) {
                    step = createColumnsForAttribute(step, nestedAttribute);
                }
                return step;
            }
        }
    }

    @Override
    public void dropTables(Application application) {
        var dslContext = resolver.resolve(application);

        // drop relations first
        for (var relation : application.getRelations()) {
            var strategy = JOOQRelationStrategyFactory.forRelation(relation);
            strategy.destroy(dslContext, application, relation);
        }

        // Drop entity tables after relations are dropped
        for (var entity : application.getEntities()) {
            var table = JOOQUtils.resolveTable(entity);
            dslContext.dropTableIfExists(table).execute();
        }

        // Drop extensions schema and functions
        dropHeadlineConfigs(dslContext);
        dropSearchNormalizeFunctions(dslContext);
    }

    @Allow.PlainSQL
    private void createSearchNormalizeFunctions(DSLContext dslContext) {
        var schema = DSL.schema("extensions");
        dslContext.createSchemaIfNotExists(schema).execute();
        dslContext.execute(DSL.sql("CREATE EXTENSION IF NOT EXISTS unaccent SCHEMA ?;", schema));
        dslContext.execute(DSL.sql("""
                CREATE OR REPLACE FUNCTION ?.contentgrid_prefix_search_normalize(arg text)
                  RETURNS text
                  LANGUAGE sql IMMUTABLE PARALLEL SAFE STRICT
                RETURN ?.unaccent('extensions.unaccent', lower(normalize(arg, NFKC)));
                """, schema, schema));
        dslContext.execute(DSL.sql("""
                CREATE OR REPLACE FUNCTION ?.contentgrid_array_search_normalize(arr text[])
                  RETURNS text[]
                  LANGUAGE sql IMMUTABLE PARALLEL SAFE STRICT
                RETURN (SELECT ARRAY(SELECT normalize(e, NFKC) FROM unnest(arr) AS e));
                """, schema));
    }

    @Allow.PlainSQL
    private void createHeadlineConfigs(DSLContext dslContext, Application application) {
        var languages = application.getEntities().stream()
                .flatMap(entity -> entity.getSearchFilters().stream())
                .filter(LocaleAwareSearchFilter.class::isInstance)
                .map(filter -> JOOQUtils.ftsLanguage(((LocaleAwareSearchFilter) filter).getLocale()))
                .distinct()
                .toList();
        for (var language : languages) {
            var config = DSL.name("extensions", JOOQUtils.headlineConfigName(language));
            var builtIn = language.toLowerCase(Locale.ROOT);
            // Another application on the same database may have created it already
            dslContext.execute(DSL.sql("DROP TEXT SEARCH CONFIGURATION IF EXISTS {0};", config));
            dslContext.execute(DSL.sql("CREATE TEXT SEARCH CONFIGURATION {0} (COPY = {1});",
                    config, DSL.name("pg_catalog", builtIn)));
            dslContext.execute(DSL.sql("ALTER TEXT SEARCH CONFIGURATION {0} ALTER MAPPING FOR word, hword, hword_part WITH {1}, {2};",
                    config, DSL.name("extensions", "unaccent"), DSL.name("pg_catalog", builtIn + "_stem")));
        }
    }

    @Allow.PlainSQL
    private void dropHeadlineConfigs(DSLContext dslContext) {
        var configs = dslContext.select(DSL.field(DSL.name("c", "cfgname"), String.class))
                .from(DSL.table(DSL.name("pg_catalog", "pg_ts_config")).as("c"))
                .join(DSL.table(DSL.name("pg_catalog", "pg_namespace")).as("n"))
                .on(DSL.field(DSL.name("n", "oid")).eq(DSL.field(DSL.name("c", "cfgnamespace"))))
                .where(DSL.field(DSL.name("n", "nspname"), String.class).eq(DSL.inline("extensions")))
                .and(DSL.field(DSL.name("c", "cfgname"), String.class).startsWith(DSL.inline("contentgrid_")))
                .fetch(0, String.class);
        for (var config : configs) {
            dslContext.execute(DSL.sql("DROP TEXT SEARCH CONFIGURATION IF EXISTS {0};", DSL.name("extensions", config)));
        }
    }

    @Allow.PlainSQL
    private void dropSearchNormalizeFunctions(DSLContext dslContext) {
        var schema = DSL.schema("extensions");
        dslContext.execute(DSL.sql("DROP FUNCTION IF EXISTS ?.contentgrid_array_search_normalize(text[]);", schema));
        dslContext.execute(DSL.sql("DROP FUNCTION IF EXISTS ?.contentgrid_prefix_search_normalize(text);", schema));
        dslContext.execute(DSL.sql("DROP EXTENSION IF EXISTS unaccent;"));
        dslContext.dropSchemaIfExists(schema).execute();
    }

}
