package com.contentgrid.appserver.query.engine.jooq;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.contentgrid.appserver.application.model.Application;
import com.contentgrid.appserver.application.model.Constraint;
import com.contentgrid.appserver.application.model.Entity;
import com.contentgrid.appserver.application.model.attributes.Attribute;
import com.contentgrid.appserver.application.model.attributes.CompositeAttribute;
import com.contentgrid.appserver.application.model.attributes.CompositeAttributeImpl;
import com.contentgrid.appserver.application.model.attributes.ContentAttribute;
import com.contentgrid.appserver.application.model.attributes.MultivalueAttribute;
import com.contentgrid.appserver.application.model.attributes.SimpleAttribute;
import com.contentgrid.appserver.application.model.attributes.SimpleAttribute.Type;
import com.contentgrid.appserver.application.model.attributes.UserAttribute;
import com.contentgrid.appserver.application.model.attributes.flags.CreatedDateFlag;
import com.contentgrid.appserver.application.model.attributes.flags.CreatorFlag;
import com.contentgrid.appserver.application.model.attributes.flags.ETagFlag;
import com.contentgrid.appserver.application.model.attributes.flags.ModifiedDateFlag;
import com.contentgrid.appserver.application.model.attributes.flags.ModifierFlag;
import com.contentgrid.appserver.application.model.attributes.flags.ReadOnlyFlag;
import com.contentgrid.appserver.application.model.exceptions.InvalidArgumentModelException;
import com.contentgrid.appserver.application.model.relations.ManyToManyRelation;
import com.contentgrid.appserver.application.model.relations.ManyToOneRelation;
import com.contentgrid.appserver.application.model.relations.OneToOneRelation;
import com.contentgrid.appserver.application.model.relations.Relation;
import com.contentgrid.appserver.application.model.relations.Relation.RelationEndPoint;
import com.contentgrid.appserver.application.model.relations.SourceOneToOneRelation;
import com.contentgrid.appserver.application.model.relations.flags.HiddenEndpointFlag;
import com.contentgrid.appserver.application.model.relations.flags.RequiredEndpointFlag;
import com.contentgrid.appserver.application.model.searchfilters.AttributeSearchFilter;
import com.contentgrid.appserver.application.model.searchfilters.AttributeSearchFilter.Operation;
import com.contentgrid.appserver.application.model.values.ApplicationName;
import com.contentgrid.appserver.application.model.values.AttributeName;
import com.contentgrid.appserver.application.model.values.ColumnName;
import com.contentgrid.appserver.application.model.values.EntityName;
import com.contentgrid.appserver.application.model.values.FilterName;
import com.contentgrid.appserver.application.model.values.LinkName;
import com.contentgrid.appserver.application.model.values.PathSegmentName;
import com.contentgrid.appserver.application.model.values.RelationName;
import com.contentgrid.appserver.application.model.values.TableName;
import com.contentgrid.appserver.query.engine.api.TableCreator;
import com.contentgrid.appserver.query.engine.jooq.test.JooqTest;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.extern.slf4j.Slf4j;
import org.jooq.DSLContext;
import org.jooq.exception.DataAccessException;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@JooqTest
@Slf4j
@Transactional
class JOOQTableCreatorTest {

    private static final SimpleAttribute PERSON_NAME = SimpleAttribute.builder()
            .name(AttributeName.of("name"))
            .column(ColumnName.of("name"))
            .type(Type.TEXT)
            .constraint(Constraint.required())
            .build();

    private static final SimpleAttribute PERSON_VAT = SimpleAttribute.builder()
            .name(AttributeName.of("vat"))
            .column(ColumnName.of("vat"))
            .type(Type.TEXT)
            .constraint(Constraint.required())
            .constraint(Constraint.unique())
            .build();

    private static final MultivalueAttribute PERSON_TAGS = MultivalueAttribute.builder()
            .name(AttributeName.of("tags"))
            .column(ColumnName.of("tags"))
            .itemType(Type.TEXT)
            .build();

    private static final Entity PERSON = Entity.builder()
            .name(EntityName.of("person"))
            .table(TableName.of("person"))
            .pathSegment(PathSegmentName.of("persons"))
            .linkName(LinkName.of("persons"))
            .attribute(PERSON_NAME)
            .attribute(PERSON_VAT)
            .attribute(PERSON_TAGS)
            .searchFilter(AttributeSearchFilter.builder()
                    .operation(Operation.EXACT)
                    .attribute(PERSON_VAT)
                    .name(FilterName.of("vat"))
                    .build())
            .searchFilter(AttributeSearchFilter.builder()
                    .operation(Operation.PREFIX)
                    .attribute(PERSON_NAME)
                    .name(FilterName.of("name~prefix"))
                    .build())
            .build();

    private static final SimpleAttribute INVOICE_NUMBER = SimpleAttribute.builder()
            .name(AttributeName.of("number"))
            .column(ColumnName.of("number"))
            .type(Type.TEXT)
            .constraint(Constraint.required())
            .constraint(Constraint.unique())
            .build();

    private static final SimpleAttribute INVOICE_AMOUNT = SimpleAttribute.builder()
            .name(AttributeName.of("amount"))
            .column(ColumnName.of("amount"))
            .type(Type.DOUBLE)
            .constraint(Constraint.required())
            .build();

    private static final SimpleAttribute INVOICE_RECEIVED = SimpleAttribute.builder()
            .name(AttributeName.of("received"))
            .column(ColumnName.of("received"))
            .type(Type.DATE)
            .build();

    private static final SimpleAttribute INVOICE_PAY_BEFORE = SimpleAttribute.builder()
            .name(AttributeName.of("pay_before"))
            .column(ColumnName.of("pay_before"))
            .type(Type.DATE)
            .build();

    private static final SimpleAttribute INVOICE_PAY_TIMESTAMP = SimpleAttribute.builder()
            .name(AttributeName.of("pay_timestamp"))
            .column(ColumnName.of("pay_timestamp"))
            .type(Type.DATETIME)
            .build();

    private static final SimpleAttribute INVOICE_IS_PAID = SimpleAttribute.builder()
            .name(AttributeName.of("is_paid"))
            .column(ColumnName.of("is_paid"))
            .type(Type.BOOLEAN)
            .build();

    private static final ContentAttribute INVOICE_CONTENT = ContentAttribute.builder()
            .name(AttributeName.of("content"))
            .pathSegment(PathSegmentName.of("content"))
            .linkName(LinkName.of("content"))
            .idColumn(ColumnName.of("content__id"))
            .filenameColumn(ColumnName.of("content__filename"))
            .mimetypeColumn(ColumnName.of("content__mimetype"))
            .lengthColumn(ColumnName.of("content__length"))
            .build();

    private static final CompositeAttribute INVOICE_AUDIT_METADATA = CompositeAttributeImpl.builder()
            .name(AttributeName.of("audit_metadata"))
            .attribute(SimpleAttribute.builder()
                    .name(AttributeName.of("created_date"))
                    .column(ColumnName.of("audit_metadata__created_date"))
                    .type(Type.DATETIME)
                    .flag(CreatedDateFlag.INSTANCE)
                    .build())
            .attribute(UserAttribute.builder()
                    .name(AttributeName.of("created_by"))
                    .idColumn(ColumnName.of("audit_metadata__created_by_id"))
                    .namespaceColumn(ColumnName.of("audit_metadata__created_by_ns"))
                    .usernameColumn(ColumnName.of("audit_metadata__created_by_name"))
                    .flag(CreatorFlag.INSTANCE)
                    .build())
            .attribute(SimpleAttribute.builder()
                    .name(AttributeName.of("last_modified_date"))
                    .column(ColumnName.of("audit_metadata__last_modified_date"))
                    .type(Type.DATETIME)
                    .flag(ModifiedDateFlag.INSTANCE)
                    .build())
            .attribute(UserAttribute.builder()
                    .name(AttributeName.of("last_modified_by"))
                    .idColumn(ColumnName.of("audit_metadata__last_modified_by_id"))
                    .namespaceColumn(ColumnName.of("audit_metadata__last_modified_by_ns"))
                    .usernameColumn(ColumnName.of("audit_metadata__last_modified_by_name"))
                    .flag(ModifierFlag.INSTANCE)
                    .build())
            .build();

    private static final Entity INVOICE = Entity.builder()
            .name(EntityName.of("invoice"))
            .table(TableName.of("invoice"))
            .pathSegment(PathSegmentName.of("invoices"))
            .linkName(LinkName.of("invoices"))
            .attribute(INVOICE_NUMBER)
            .attribute(INVOICE_AMOUNT)
            .attribute(INVOICE_RECEIVED)
            .attribute(INVOICE_PAY_BEFORE)
            .attribute(INVOICE_PAY_TIMESTAMP)
            .attribute(INVOICE_IS_PAID)
            .attribute(INVOICE_CONTENT)
            .attribute(INVOICE_AUDIT_METADATA)
            .searchFilter(AttributeSearchFilter.builder()
                    .operation(Operation.EXACT)
                    .name(FilterName.of("number"))
                    .attribute(INVOICE_NUMBER)
                    .build())
            .build();

    private static final MultivalueAttribute INVOICE_TAGS = MultivalueAttribute.builder()
            .name(AttributeName.of("tags"))
            .column(ColumnName.of("tags"))
            .itemType(Type.TEXT)
            .build();

    private static final SimpleAttribute VERSIONED_INVOICE_CREATED_AT = SimpleAttribute.builder()
            .name(AttributeName.of("created_at"))
            .column(ColumnName.of("created_at"))
            .type(Type.DATETIME)
            .build();

    private static final SimpleAttribute VERSIONED_INVOICE_PRIMARY_KEY = SimpleAttribute.builder()
            .name(AttributeName.of("invoice-id"))
            .column(ColumnName.of("invoice_id"))
            .type(Type.UUID)
            .flag(ReadOnlyFlag.INSTANCE)
            .build();

    private static final SimpleAttribute VERSIONED_INVOICE_ORDINARY_ID = SimpleAttribute.builder()
            .name(AttributeName.of("id"))
            .column(ColumnName.of("id"))
            .type(Type.UUID)
            .build();

    private static final Entity VERSIONED_BILL = Entity.builder()
            .name(EntityName.of("personal_bill"))
            .table(TableName.of("personal_bill"))
            .pathSegment(PathSegmentName.of("personal-bills"))
            .linkName(LinkName.of("personal-bills"))
            .versioningEnabled(true)
            .attribute(INVOICE_NUMBER)
            .attribute(INVOICE_AMOUNT)
            .build();

    private static final Entity VERSIONED_INVOICE = Entity.builder()
            .name(EntityName.of("company_invoice"))
            .table(TableName.of("company_invoice"))
            .pathSegment(PathSegmentName.of("company-invoices"))
            .linkName(LinkName.of("company-invoices"))
            .versioningEnabled(true)
            .attribute(INVOICE_NUMBER)
            .attribute(INVOICE_AMOUNT)
            .attribute(INVOICE_CONTENT)
            .attribute(INVOICE_TAGS)
            .build();

    private static final ManyToOneRelation INVOICE_CUSTOMER = ManyToOneRelation.builder()
            .sourceEndPoint(RelationEndPoint.builder()
                    .entity(INVOICE.getName())
                    .name(RelationName.of("customer"))
                    .pathSegment(PathSegmentName.of("customer"))
                    .linkName(LinkName.of("customer"))
                    .flag(RequiredEndpointFlag.INSTANCE)
                    .build())
            .targetEndPoint(RelationEndPoint.builder()
                    .entity(PERSON.getName())
                    .name(RelationName.of("invoices"))
                    .pathSegment(PathSegmentName.of("invoices"))
                    .linkName(LinkName.of("invoices"))
                    .build())
            .targetReference(ColumnName.of("customer"))
            .build();

    private static final ManyToManyRelation PERSON_FRIENDS = ManyToManyRelation.builder()
            .sourceEndPoint(RelationEndPoint.builder()
                    .entity(PERSON.getName())
                    .name(RelationName.of("friends"))
                    .pathSegment(PathSegmentName.of("friends"))
                    .linkName(LinkName.of("friends"))
                    .build())
            .targetEndPoint(RelationEndPoint.builder()
                    .entity(PERSON.getName())
                    .name(RelationName.of("__internal_person_friends"))
                    .flag(HiddenEndpointFlag.INSTANCE)
                    .build())
            .joinTable(TableName.of("person__friends"))
            .sourceReference(ColumnName.of("person_src_id"))
            .targetReference(ColumnName.of("person_tgt_id"))
            .build();

    private static final OneToOneRelation INVOICE_NEXT = SourceOneToOneRelation.builder()
            .sourceEndPoint(RelationEndPoint.builder()
                    .entity(INVOICE.getName())
                    .name(RelationName.of("next_invoice"))
                    .pathSegment(PathSegmentName.of("next-invoice"))
                    .linkName(LinkName.of("next_invoice"))
                    .build())
            .targetEndPoint(RelationEndPoint.builder()
                    .entity(INVOICE.getName())
                    .name(RelationName.of("previous_invoice"))
                    .pathSegment(PathSegmentName.of("previous-invoice"))
                    .linkName(LinkName.of("previous_invoice"))
                    .build())
            .targetReference(ColumnName.of("next_invoice"))
            .build();

    @Autowired
    private DSLContext dslContext;

    @Autowired
    private TableCreator tableCreator;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private List<String> getTables(String dbSchema) {
        // Get all tables for the given schema
        return jdbcTemplate.execute((Connection con) -> {
            List<String> result = new ArrayList<>();
            DatabaseMetaData metaData = con.getMetaData();

            log.debug("Querying metadata for tables in schema: {}", dbSchema);

            try (ResultSet columns = metaData.getTables(null, dbSchema, null, new String[]{"TABLE"})) {
                while (columns.next()) {
                    String table = columns.getString("TABLE_NAME");
                    result.add(table);
                }
            }
            return result; // Return the list from the callback
        });
    }


    private Map<String, String> getColumnInfo(String dbSchema, String tableName) {
        // Use JdbcTemplate's execute method with a ConnectionCallback
        // This gives access to the Connection while managing resources correctly.
        return jdbcTemplate.execute((Connection con) -> {
            Map<String, String> columnData = new HashMap<>();
            DatabaseMetaData metaData = con.getMetaData();

            log.debug("Querying metadata for columns in table: {}.{}", dbSchema, tableName);

            try (ResultSet columns = metaData.getColumns(null, dbSchema, tableName, null)) {
                boolean foundColumn = false;
                while (columns.next()) {
                    foundColumn = true;
                    String columnName = columns.getString("COLUMN_NAME");
                    String typeName = columns.getString("TYPE_NAME");
                    int dataType = columns.getInt("DATA_TYPE");

                    log.debug("Found column: {}, DB Type: {}, SQL Type: {}",
                            columnName, typeName, dataType);

                    // Store details (lowercase key for consistent comparison)
                    columnData.put(columnName, typeName);
                }
                if (!foundColumn) {
                    // Fail inside the callback if necessary, or return empty map and check outside
                    Assertions.fail("No columns found for table '" + tableName + "' in schema '" + dbSchema + "'. Check table/schema names and permissions.");
                }
            }
            return columnData; // Return the map from the callback
        });
    }

    private Map<String, String> getForeignKeys(String dbSchema, String tableName) {
        // Get all foreign key columns from the given table
        return jdbcTemplate.execute((Connection con) -> {
            Map<String, String> foreignKeyData = new HashMap<>();
            DatabaseMetaData metaData = con.getMetaData();

            log.debug("Querying metadata for foreign keys in table: {}.{}", dbSchema, tableName);

            try (ResultSet columns = metaData.getImportedKeys(null, dbSchema, tableName)) {
                while (columns.next()) {
                    String foreignKey = columns.getString("FKCOLUMN_NAME");
                    String table = columns.getString("PKTABLE_NAME");
                    foreignKeyData.put(foreignKey, table);
                }
            }
            return foreignKeyData; // Return the map from the callback
        });
    }

    private List<String> getConstraintColumns(String tableName, String constraintType) {
        return jdbcTemplate.queryForList("""
                SELECT kcu.column_name
                FROM information_schema.table_constraints tc
                JOIN information_schema.key_column_usage kcu
                  ON kcu.constraint_name = tc.constraint_name AND kcu.constraint_schema = tc.constraint_schema
                WHERE tc.table_schema = 'public' AND tc.table_name = ? AND tc.constraint_type = ?
                ORDER BY kcu.ordinal_position
                """, String.class, tableName, constraintType);
    }

    private String getForeignKeyDeleteRule(String tableName, String columnName) {
        return jdbcTemplate.queryForObject("""
                SELECT rc.delete_rule
                FROM information_schema.referential_constraints rc
                JOIN information_schema.key_column_usage kcu
                  ON kcu.constraint_name = rc.constraint_name AND kcu.constraint_schema = rc.constraint_schema
                WHERE kcu.table_schema = 'public' AND kcu.table_name = ? AND kcu.column_name = ?
                """, String.class, tableName, columnName);
    }

    @Test
    void applicationWithSimpleEntity() {
        var application = Application.builder()
                .name(ApplicationName.of("simple-entity-application"))
                .entity(PERSON)
                .build();

        // create tables
        tableCreator.createTables(application);

        var columnInfo = getColumnInfo("public", "person");

        assertEquals(4, columnInfo.size());
        assertEquals("uuid", columnInfo.get("id"));
        assertEquals("text", columnInfo.get("vat"));
        assertEquals("text", columnInfo.get("name"));
        assertTextArray(columnInfo.get("tags"));

        // drop tables
        tableCreator.dropTables(application);
        assertTrue(getTables("public").isEmpty());
    }

    @Test
    void applicationWithVersionedEntity() {
        var application = Application.builder()
                .name(ApplicationName.of("versioned-entity-application"))
                .entity(VERSIONED_INVOICE)
                .build();

        tableCreator.createTables(application);

        var columnInfo = getColumnInfo("public", "company_invoice_history");
        assertEquals(11, columnInfo.size());
        // The history key reuses the physical primary-key column of the current row
        assertEquals("uuid", columnInfo.get("id"));
        assertBigInt(columnInfo.get("_revision_number"));
        assertEquals("text", columnInfo.get("_revision_label"));
        assertEquals("timestamptz", columnInfo.get("_revision_created_at"));
        assertEquals("text", columnInfo.get("number"));
        assertDecimal(columnInfo.get("amount"));
        assertEquals("text", columnInfo.get("content__id"));
        assertEquals("text", columnInfo.get("content__filename"));
        assertEquals("text", columnInfo.get("content__mimetype"));
        assertBigInt(columnInfo.get("content__length"));
        assertNull(columnInfo.get("entity_id"));
        assertNull(columnInfo.get("created_at"));

        // The snapshot keeps every typed column of the current row, including multi-value attributes
        assertTextArray(getColumnInfo("public", "company_invoice_history").get("tags"));

        var foreignKeys = getForeignKeys("public", "company_invoice_history");
        assertEquals(1, foreignKeys.size());
        assertEquals("company_invoice", foreignKeys.get("id"));
        assertEquals("CASCADE", getForeignKeyDeleteRule("company_invoice_history", "id"));

        var primaryKeyColumns = getConstraintColumns("company_invoice_history", "PRIMARY KEY");
        assertEquals(List.of("id", "_revision_number"), primaryKeyColumns);

        // Business uniqueness stays on the current table and is not inherited by history rows
        assertTrue(getConstraintColumns("company_invoice", "UNIQUE").contains("number"));
        assertTrue(getConstraintColumns("company_invoice_history", "UNIQUE").isEmpty());

        tableCreator.dropTables(application);
        assertTrue(getTables("public").isEmpty());
    }

    @Test
    void applicationWithTwoVersionedEntities() {
        var application = Application.builder()
                .name(ApplicationName.of("two-versioned-entities-application"))
                .entity(VERSIONED_INVOICE)
                .entity(VERSIONED_BILL)
                .build();

        // Every history table needs its own generated primary key index in the same schema
        tableCreator.createTables(application);

        assertEquals(List.of("id", "_revision_number"),
                getConstraintColumns("company_invoice_history", "PRIMARY KEY"));
        assertEquals(List.of("id", "_revision_number"),
                getConstraintColumns("personal_bill_history", "PRIMARY KEY"));
        assertEquals("company_invoice", getForeignKeys("public", "company_invoice_history").get("id"));
        assertEquals("personal_bill", getForeignKeys("public", "personal_bill_history").get("id"));

        tableCreator.dropTables(application);
        assertTrue(getTables("public").isEmpty());
    }

    @Test
    void applicationWithTwoVersionedEntitiesWithMaximumLengthTableNames() {
        // 55 bytes is the longest table name whose history table still fits the 63-byte identifier limit, so the
        // generated primary key index names are truncated by PostgreSQL and must still be unique
        var firstTable = "a".repeat(54) + "1";
        var secondTable = "a".repeat(54) + "2";
        var application = Application.builder()
                .name(ApplicationName.of("long-versioned-entities-application"))
                .entity(versionedEntity("personal_bill", firstTable))
                .entity(versionedEntity("company_invoice", secondTable))
                .build();

        tableCreator.createTables(application);

        assertEquals(List.of("id", "_revision_number"),
                getConstraintColumns(firstTable + "_history", "PRIMARY KEY"));
        assertEquals(List.of("id", "_revision_number"),
                getConstraintColumns(secondTable + "_history", "PRIMARY KEY"));

        tableCreator.dropTables(application);
        assertTrue(getTables("public").isEmpty());
    }

    private static Entity versionedEntity(String name, String table) {
        return Entity.builder()
                .name(EntityName.of(name))
                .pathSegment(PathSegmentName.of(name + "s"))
                .linkName(LinkName.of(name + "s"))
                .table(TableName.of(table))
                .versioningEnabled(true)
                .attribute(SimpleAttribute.builder()
                        .name(AttributeName.of("number"))
                        .column(ColumnName.of("number"))
                        .type(Type.TEXT)
                        .build())
                .build();
    }

    @Test
    void versionedEntityWithTableNameExceedingIdentifierLimitIsRejected() {
        var tooLongTableName = "a".repeat(56);
        var application = Application.builder()
                .name(ApplicationName.of("versioned-entity-application"))
                .entity(Entity.builder()
                        .name(EntityName.of("company_invoice"))
                        .pathSegment(PathSegmentName.of("company-invoices"))
                        .linkName(LinkName.of("company-invoices"))
                        .table(TableName.of(tooLongTableName))
                        .versioningEnabled(true)
                        .build())
                .build();

        var exception = assertThrows(InvalidArgumentModelException.class, () -> tableCreator.createTables(application));
        assertTrue(exception.getMessage().contains(tooLongTableName + "_history"));
        assertTrue(exception.getMessage().contains("63"));
        assertTrue(getTables("public").isEmpty());
    }

    @Test
    void versionedEntityWithOrdinaryCreatedAtKeepsBothTimestamps() {
        var application = versionedApplication(VERSIONED_INVOICE_CREATED_AT);

        tableCreator.createTables(application);

        var columnInfo = getColumnInfo("public", "company_invoice_history");
        // The entity attribute and the server-generated revision timestamp are separate columns
        assertEquals("timestamptz", columnInfo.get("created_at"));
        assertEquals("timestamptz", columnInfo.get("_revision_created_at"));

        tableCreator.dropTables(application);
        assertTrue(getTables("public").isEmpty());
    }

    @Test
    void versionedEntityWithCustomPrimaryKeyKeepsOrdinaryIdColumn() {
        var application = Application.builder()
                .name(ApplicationName.of("custom-key-versioned-application"))
                .entity(Entity.builder()
                        .name(EntityName.of("company_invoice"))
                        .pathSegment(PathSegmentName.of("company-invoices"))
                        .linkName(LinkName.of("company-invoices"))
                        .table(TableName.of("company_invoice"))
                        .versioningEnabled(true)
                        .primaryKey(VERSIONED_INVOICE_PRIMARY_KEY)
                        .attribute(VERSIONED_INVOICE_ORDINARY_ID)
                        .attribute(INVOICE_NUMBER)
                        .build())
                .build();

        tableCreator.createTables(application);

        var columnInfo = getColumnInfo("public", "company_invoice_history");
        // The configured primary key is the history key; the ordinary attribute stored as 'id' stays a snapshot column
        assertEquals("uuid", columnInfo.get("invoice_id"));
        assertEquals("uuid", columnInfo.get("id"));
        assertEquals(List.of("invoice_id", "_revision_number"),
                getConstraintColumns("company_invoice_history", "PRIMARY KEY"));
        assertEquals("company_invoice", getForeignKeys("public", "company_invoice_history").get("invoice_id"));
        assertEquals("CASCADE", getForeignKeyDeleteRule("company_invoice_history", "invoice_id"));

        tableCreator.dropTables(application);
        assertTrue(getTables("public").isEmpty());
    }

    @Test
    void versionedEntityWithReservedRevisionColumnNameIsRejected() {
        assertReservedRevisionColumnIsRejected(SimpleAttribute.builder()
                .name(AttributeName.of("billing_month"))
                .column(ColumnName.of("_revision_number"))
                .type(Type.TEXT)
                .build(), "_revision_number");
    }

    @Test
    void versionedEntityWithReservedRevisionPrefixIsRejected() {
        assertReservedRevisionColumnIsRejected(SimpleAttribute.builder()
                .name(AttributeName.of("revision_note"))
                .column(ColumnName.of("_revision_other"))
                .type(Type.TEXT)
                .build(), "_revision_other");
    }

    @Test
    void versionedEntityWithReservedRevisionETagColumnIsRejected() {
        // The ETag is not part of a snapshot, but its physical name is still reserved on a versioned entity
        assertReservedRevisionColumnIsRejected(SimpleAttribute.builder()
                .name(AttributeName.of("version"))
                .column(ColumnName.of("_revision_other"))
                .type(Type.LONG)
                .flag(ETagFlag.INSTANCE)
                .build(), "_revision_other");
    }

    @Test
    void versionedEntityWithReservedRevisionNestedColumnIsRejected() {
        assertReservedRevisionColumnIsRejected(CompositeAttributeImpl.builder()
                .name(AttributeName.of("audit"))
                .attribute(SimpleAttribute.builder()
                        .name(AttributeName.of("revision_note"))
                        .column(ColumnName.of("_revision_other"))
                        .type(Type.TEXT)
                        .build())
                .build(), "_revision_other");
    }

    @Test
    void versionedEntityWithReservedRevisionPrimaryKeyIsRejected() {
        var application = Application.builder()
                .name(ApplicationName.of("versioned-entity-application"))
                .entity(Entity.builder()
                        .name(EntityName.of("company_invoice"))
                        .pathSegment(PathSegmentName.of("company-invoices"))
                        .linkName(LinkName.of("company-invoices"))
                        .table(TableName.of("company_invoice"))
                        .versioningEnabled(true)
                        .primaryKey(SimpleAttribute.builder()
                                .name(AttributeName.of("id"))
                                .column(ColumnName.of("_revision_id"))
                                .type(Type.UUID)
                                .flag(ReadOnlyFlag.INSTANCE)
                                .build())
                        .build())
                .build();

        var exception = assertThrows(InvalidArgumentModelException.class, () -> tableCreator.createTables(application));
        assertTrue(exception.getMessage().contains("_revision_id"));
        assertTrue(getTables("public").isEmpty());
    }

    @Test
    void unversionedEntityMayUseReservedRevisionColumnName() {
        var application = Application.builder()
                .name(ApplicationName.of("unversioned-entity-application"))
                .entity(Entity.builder()
                        .name(EntityName.of("company_invoice"))
                        .pathSegment(PathSegmentName.of("company-invoices"))
                        .linkName(LinkName.of("company-invoices"))
                        .table(TableName.of("company_invoice"))
                        .attribute(SimpleAttribute.builder()
                                .name(AttributeName.of("revision_note"))
                                .column(ColumnName.of("_revision_other"))
                                .type(Type.TEXT)
                                .build())
                        .build())
                .build();

        // Reserving the prefix only applies to entities that opted in to versioning
        tableCreator.createTables(application);
        assertEquals("text", getColumnInfo("public", "company_invoice").get("_revision_other"));

        tableCreator.dropTables(application);
        assertTrue(getTables("public").isEmpty());
    }

    private void assertReservedRevisionColumnIsRejected(Attribute attribute, String reservedColumn) {
        var application = versionedApplication(attribute);

        var exception = assertThrows(InvalidArgumentModelException.class, () -> tableCreator.createTables(application));
        assertTrue(exception.getMessage().contains(reservedColumn));
        assertTrue(exception.getMessage().contains("_revision_"));
        assertTrue(getTables("public").isEmpty());
    }

    private static Application versionedApplication(Attribute attribute) {
        return Application.builder()
                .name(ApplicationName.of("versioned-entity-application"))
                .entity(Entity.builder()
                        .name(EntityName.of("company_invoice"))
                        .pathSegment(PathSegmentName.of("company-invoices"))
                        .linkName(LinkName.of("company-invoices"))
                        .table(TableName.of("company_invoice"))
                        .versioningEnabled(true)
                        .attribute(attribute)
                        .build())
                .build();
    }

    @Test
    void textSetColumnIsNeverNull() {
        var application = Application.builder()
                .name(ApplicationName.of("simple-entity-application"))
                .entity(PERSON)
                .build();

        tableCreator.createTables(application);

        var nullable = jdbcTemplate.queryForObject(
                "SELECT is_nullable FROM information_schema.columns"
                        + " WHERE table_schema = 'public' AND table_name = 'person' AND column_name = 'tags'",
                String.class);
        assertEquals("NO", nullable);

        // A row created without tags gets the empty array, not null
        jdbcTemplate.update("INSERT INTO person (id, name, vat) VALUES (?, ?, ?)",
                UUID.randomUUID(), "Alice", "BE0123456789");
        var tags = jdbcTemplate.queryForObject("SELECT tags::text FROM person", String.class);
        assertEquals("{}", tags);

        tableCreator.dropTables(application);
    }

    @Test
    void arraySearchNormalizeFunction() {
        var application = Application.builder()
                .name(ApplicationName.of("simple-entity-application"))
                .entity(PERSON)
                .build();

        tableCreator.createTables(application);

        // NFKC folds compatibility forms (the U+FB01 ligature) but keeps case and accents
        var normalized = jdbcTemplate.queryForObject(
                "SELECT extensions.contentgrid_array_search_normalize(ARRAY['\ufb01le', 'Caf\u00e9'])::text",
                String.class);
        assertEquals("{file,Caf\u00e9}", normalized);

        // An empty array yields {}, not null, so empty rows never match any search
        var empty = jdbcTemplate.queryForObject(
                "SELECT extensions.contentgrid_array_search_normalize('{}'::text[])::text", String.class);
        assertEquals("{}", empty);

        tableCreator.dropTables(application);
    }

    @Test
    void applicationWithAdvancedEntity() {
        var application = Application.builder()
                .name(ApplicationName.of("advanced-entity-application"))
                .entity(INVOICE)
                .build();

        // create tables
        tableCreator.createTables(application);

        var columnInfo = getColumnInfo("public", "invoice");

        assertEquals(19, columnInfo.size());
        assertEquals("uuid", columnInfo.get("id"));
        assertEquals("text", columnInfo.get("number"));
        assertDecimal(columnInfo.get("amount"));
        assertEquals("date", columnInfo.get("received"));
        assertEquals("date", columnInfo.get("pay_before"));
        assertEquals("timestamptz", columnInfo.get("pay_timestamp"));
        assertBoolean(columnInfo.get("is_paid"));
        assertEquals("text", columnInfo.get("content__id"));
        assertEquals("text", columnInfo.get("content__filename"));
        assertEquals("text", columnInfo.get("content__mimetype"));
        assertBigInt(columnInfo.get("content__length"));
        assertEquals("timestamptz", columnInfo.get("audit_metadata__created_date"));
        assertEquals("text", columnInfo.get("audit_metadata__created_by_id"));
        assertEquals("text", columnInfo.get("audit_metadata__created_by_ns"));
        assertEquals("text", columnInfo.get("audit_metadata__created_by_name"));
        assertEquals("timestamptz", columnInfo.get("audit_metadata__last_modified_date"));
        assertEquals("text", columnInfo.get("audit_metadata__last_modified_by_id"));
        assertEquals("text", columnInfo.get("audit_metadata__last_modified_by_ns"));
        assertEquals("text", columnInfo.get("audit_metadata__last_modified_by_name"));

        // drop tables
        tableCreator.dropTables(application);
        assertTrue(getTables("public").isEmpty());
    }

    // Decimal and numeric are synonyms in PostgreSQL
    static void assertDecimal(String columnType) {
        if (! (columnType.equals("decimal") || columnType.equals("numeric"))) {
            Assertions.fail("Type is not decimal or numeric: " + columnType);
        }
    }

    static void assertBoolean(String columnType) {
        if (! (columnType.equals("bool") || columnType.equals("boolean"))) {
            Assertions.fail("Type is not boolean: " + columnType);
        }
    }

    static void assertBigInt(String columnType) {
        if (! (columnType.equals("bigint") || columnType.equals("int8"))) {
            Assertions.fail("Type is not bigint: " + columnType);
        }
    }

    static void assertTextArray(String columnType) {
        if (! columnType.equals("_text")) {
            Assertions.fail("Type is not a text array: " + columnType);
        }
    }

    static Stream<Relation> customerInvoicesRelations() {
        return Stream.of(INVOICE_CUSTOMER, INVOICE_CUSTOMER.inverse());
    }

    @ParameterizedTest
    @MethodSource("customerInvoicesRelations")
    void applicationWithRelation(Relation relation) {
        var application = Application.builder()
                .name(ApplicationName.of("relation-application"))
                .entity(INVOICE)
                .entity(PERSON)
                .relation(relation)
                .build();

        // create tables
        tableCreator.createTables(application);

        var personInfo = getColumnInfo("public", "person");
        var invoiceInfo = getColumnInfo("public", "invoice");
        var invoiceForeignKeys = getForeignKeys("public", "invoice");

        assertEquals(4, personInfo.size()); // unchanged
        assertEquals(20, invoiceInfo.size());
        assertEquals("uuid", invoiceInfo.get("customer"));

        assertEquals(1, invoiceForeignKeys.size());
        assertEquals("person", invoiceForeignKeys.get("customer"));

        // drop tables
        tableCreator.dropTables(application);
        assertTrue(getTables("public").isEmpty());
    }

    @Test
    void applicationWithManyToMany() {
        var application = Application.builder()
                .name(ApplicationName.of("many-to-many-application"))
                .entity(PERSON)
                .relation(PERSON_FRIENDS)
                .build();

        // create tables
        tableCreator.createTables(application);

        var personInfo = getColumnInfo("public", "person");
        var joinTableInfo = getColumnInfo("public", "person__friends");
        var joinTableForeignKeys = getForeignKeys("public", "person__friends");

        assertEquals(4, personInfo.size()); // unchanged
        assertEquals(2, joinTableInfo.size());
        assertEquals("uuid", joinTableInfo.get("person_src_id"));
        assertEquals("uuid", joinTableInfo.get("person_tgt_id"));

        assertEquals(2, joinTableForeignKeys.size());
        assertEquals("person", joinTableForeignKeys.get("person_src_id"));
        assertEquals("person", joinTableForeignKeys.get("person_tgt_id"));

        // drop tables
        tableCreator.dropTables(application);
        assertTrue(getTables("public").isEmpty());
    }

    static Stream<Relation> oneToOneRelations() {
        return Stream.of(INVOICE_NEXT, INVOICE_NEXT.inverse());
    }

    @ParameterizedTest
    @MethodSource("oneToOneRelations")
    void applicationWithOneToOne(Relation oneToOneRelation) {
        var application = Application.builder()
                .name(ApplicationName.of("one-to-one-application"))
                .entity(INVOICE)
                .relation(oneToOneRelation)
                .build();

        // create tables
        tableCreator.createTables(application);

        var columnInfo = getColumnInfo("public", "invoice");
        var foreignKeys = getForeignKeys("public", "invoice");

        assertEquals(20, columnInfo.size());
        assertEquals("uuid", columnInfo.get("next_invoice"));
        assertNull(columnInfo.get("previous_invoice"));

        assertEquals(1, foreignKeys.size());
        assertEquals("invoice", foreignKeys.get("next_invoice"));

        // drop tables
        tableCreator.dropTables(application);
        assertTrue(getTables("public").isEmpty());
    }

    @Test
    @Disabled("Duplicate tables no longer result in error (create if not exists).")
    // Do not execute the test in a transaction,
    // so that we can perform a check after the transaction of createTables() is finished
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void invalidApplication_rollbackTransaction() {
        // Table names are too long, so they are capped at the postgres limit.
        // And then they have the same name.
        var application = Application.builder()
                .name(ApplicationName.of("invalid-application"))
                .entity(Entity.builder()
                        .name(EntityName.of("foo"))
                        .pathSegment(PathSegmentName.of("foo"))
                        .linkName(LinkName.of("foo"))
                        .table(TableName.of("a_very_long_database_table_name_that_should_be_longer_than_the_postgres_limit"))
                        .build())
                .entity(Entity.builder()
                        .name(EntityName.of("bar"))
                        .pathSegment(PathSegmentName.of("bar"))
                        .linkName(LinkName.of("bar"))
                        .table(TableName.of("a_very_long_database_table_name_that_should_be_longer_than_the_postgres_limit_too"))
                        .build())
                .build();

        assertThrows(DataAccessException.class, () -> tableCreator.createTables(application));

        // Check no public tables exist
        assertTrue(getTables("public").isEmpty());

        // Drop tables should fail too
        assertThrows(DataAccessException.class, () -> tableCreator.dropTables(application));
        assertTrue(getTables("public").isEmpty());
    }
}