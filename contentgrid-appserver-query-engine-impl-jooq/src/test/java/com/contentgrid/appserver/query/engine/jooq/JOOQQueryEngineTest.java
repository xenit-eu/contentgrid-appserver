package com.contentgrid.appserver.query.engine.jooq;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.contentgrid.appserver.application.model.Application;
import com.contentgrid.appserver.application.model.Constraint;
import com.contentgrid.appserver.application.model.Entity;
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
import com.contentgrid.appserver.application.model.exceptions.EntityDefinitionNotFoundException;
import com.contentgrid.appserver.application.model.relations.ManyToManyRelation;
import com.contentgrid.appserver.application.model.relations.ManyToOneRelation;
import com.contentgrid.appserver.application.model.relations.OneToManyRelation;
import com.contentgrid.appserver.application.model.relations.OneToOneRelation;
import com.contentgrid.appserver.application.model.relations.Relation;
import com.contentgrid.appserver.application.model.relations.Relation.RelationEndPoint;
import com.contentgrid.appserver.application.model.relations.SourceOneToOneRelation;
import com.contentgrid.appserver.application.model.relations.flags.HiddenEndpointFlag;
import com.contentgrid.appserver.application.model.relations.flags.RequiredEndpointFlag;
import com.contentgrid.appserver.application.model.searchfilters.AttributeSearchFilter;
import com.contentgrid.appserver.application.model.searchfilters.AttributeSearchFilter.Operation;
import com.contentgrid.appserver.application.model.searchfilters.FullTextSearchAttributeSearchFilter;
import com.contentgrid.appserver.application.model.sortable.SortableField;
import com.contentgrid.appserver.application.model.values.ApplicationName;
import com.contentgrid.appserver.application.model.values.AttributeName;
import com.contentgrid.appserver.application.model.values.ColumnName;
import com.contentgrid.appserver.application.model.values.EntityName;
import com.contentgrid.appserver.application.model.values.FilterName;
import com.contentgrid.appserver.application.model.values.LinkName;
import com.contentgrid.appserver.application.model.values.PathSegmentName;
import com.contentgrid.appserver.application.model.propertypath.PropertyPath;
import com.contentgrid.appserver.application.model.values.RelationName;
import com.contentgrid.appserver.application.model.values.SortableName;
import com.contentgrid.appserver.application.model.values.TableName;
import com.contentgrid.appserver.domain.values.EntityId;
import com.contentgrid.appserver.domain.values.EntityIdentity;
import com.contentgrid.appserver.domain.values.EntityRequest;
import com.contentgrid.appserver.domain.values.RelationIdentity;
import com.contentgrid.appserver.domain.values.RelationRequest;
import com.contentgrid.appserver.domain.values.version.ExactlyVersion;
import com.contentgrid.appserver.domain.values.version.Version;
import com.contentgrid.appserver.query.engine.api.CreateEventConsumer;
import com.contentgrid.appserver.query.engine.api.DeleteEventConsumer;
import com.contentgrid.appserver.query.engine.api.EntityIdAndVersion;
import com.contentgrid.appserver.query.engine.api.LinkEventConsumer;
import com.contentgrid.appserver.query.engine.api.QueryEngine;
import com.contentgrid.appserver.query.engine.api.TableCreator;
import com.contentgrid.appserver.query.engine.api.UnlinkEventConsumer;
import com.contentgrid.appserver.query.engine.api.UpdateEventConsumer;
import com.contentgrid.appserver.query.engine.api.data.AttributeData;
import com.contentgrid.appserver.query.engine.api.data.CompositeAttributeData;
import com.contentgrid.appserver.query.engine.api.data.EntityCreateData;
import com.contentgrid.appserver.query.engine.api.data.EntityData;
import com.contentgrid.appserver.query.engine.api.data.HighlightData;
import com.contentgrid.appserver.query.engine.api.data.HighlightResult;
import com.contentgrid.appserver.query.engine.api.data.MatchContext;
import com.contentgrid.appserver.query.engine.api.data.OffsetData;
import com.contentgrid.appserver.query.engine.api.data.Range;
import com.contentgrid.appserver.query.engine.api.data.SimpleAttributeData;
import com.contentgrid.appserver.query.engine.api.data.SortData;
import com.contentgrid.appserver.query.engine.api.data.SortData.Direction;
import com.contentgrid.appserver.query.engine.api.data.XToManyRelationData;
import com.contentgrid.appserver.query.engine.api.data.XToOneRelationData;
import com.contentgrid.appserver.query.engine.api.exception.BlindRelationOverwriteException;
import com.contentgrid.appserver.query.engine.api.exception.EntityIdNotFoundException;
import com.contentgrid.appserver.query.engine.api.exception.EntityLinkedByRequiredRelationException;
import com.contentgrid.appserver.query.engine.api.exception.IllegalInputDataException;
import com.contentgrid.appserver.query.engine.api.exception.InvalidThunkExpressionException;
import com.contentgrid.appserver.query.engine.api.exception.PermissionDeniedException;
import com.contentgrid.appserver.query.engine.api.exception.QueryEngineException;
import com.contentgrid.appserver.query.engine.api.exception.RelationLinkNotFoundException;
import com.contentgrid.appserver.query.engine.api.exception.RelationTargetNotFoundException;
import com.contentgrid.appserver.query.engine.api.exception.RequiredConstraintViolationException;
import com.contentgrid.appserver.query.engine.api.exception.UniqueConstraintViolationException;
import com.contentgrid.appserver.query.engine.api.exception.UnsatisfiedVersionException;
import com.contentgrid.appserver.query.engine.api.thunx.expression.SearchComparison;
import com.contentgrid.appserver.query.engine.jooq.test.JooqTest;
import com.contentgrid.thunx.predicates.model.Comparison;
import com.contentgrid.thunx.predicates.model.LogicalOperation;
import com.contentgrid.thunx.predicates.model.NumericFunction;
import com.contentgrid.thunx.predicates.model.Scalar;
import com.contentgrid.thunx.predicates.model.SetValue;
import com.contentgrid.thunx.predicates.model.SymbolicReference;
import com.contentgrid.thunx.predicates.model.ThunkExpression;
import com.contentgrid.thunx.predicates.model.Variable;
import com.fasterxml.uuid.Generators;
import com.fasterxml.uuid.impl.TimeBasedEpochGenerator;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.jooq.Allow;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@JooqTest
class JOOQQueryEngineTest {

    private static final OffsetData DEFAULT_PAGE_DATA = new OffsetData(20, 0);

    private static final SimpleAttribute PERSON_NAME = SimpleAttribute.builder()
            .name(AttributeName.of("name"))
            .column(ColumnName.of("name"))
            .type(Type.TEXT)
            .constraint(Constraint.required())
            .build();

    private static final SimpleAttribute ORDER_ORDER = SimpleAttribute.builder()
            .name(AttributeName.of("order"))
            .column(ColumnName.of("order"))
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

    private static final Entity PERSON = Entity.builder()
            .name(EntityName.of("person"))
            .table(TableName.of("person"))
            .pathSegment(PathSegmentName.of("persons"))
            .linkName(LinkName.of("persons"))
            .attribute(PERSON_NAME)
            .attribute(PERSON_VAT)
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

    private static final Entity ORDER = Entity.builder()
            .name(EntityName.of("order"))
            .table(TableName.of("order"))
            .pathSegment(PathSegmentName.of("orders"))
            .linkName(LinkName.of("orders"))
            .attribute(ORDER_ORDER)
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

    private static final SimpleAttribute INVOICE_VERSION = SimpleAttribute.builder()
            .name(AttributeName.of("version"))
            .column(ColumnName.of("version"))
            .type(Type.LONG)
            .flag(ETagFlag.INSTANCE)
            .build();

    private static final Entity INVOICE = Entity.builder()
            .name(EntityName.of("invoice"))
            .table(TableName.of("invoice"))
            .pathSegment(PathSegmentName.of("invoices"))
            .linkName(LinkName.of("invoices"))
            .attribute(INVOICE_VERSION)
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
            .sortableField(SortableField.builder()
                    .name(SortableName.of("invoice_num"))
                    .propertyPath(PropertyPath.toAttribute(INVOICE_NUMBER.getName()))
                    .build())
            .sortableField(SortableField.builder()
                    .name(SortableName.of("amount"))
                    .propertyPath(PropertyPath.toAttribute(INVOICE_AMOUNT.getName()))
                    .build())
            .sortableField(SortableField.builder()
                    .name(SortableName.of("content_length"))
                    .propertyPath(PropertyPath.toAttribute(INVOICE_CONTENT.getName(), AttributeName.of("length")))
                    .build())
            .build();

    private static final SimpleAttribute PRODUCT_CODE = SimpleAttribute.builder()
            .name(AttributeName.of("code"))
            .column(ColumnName.of("code"))
            .type(Type.TEXT)
            .constraint(Constraint.required())
            .constraint(Constraint.unique())
            .build();

    private static final SimpleAttribute PRODUCT_DESCRIPTION = SimpleAttribute.builder()
            .name(AttributeName.of("description"))
            .column(ColumnName.of("description"))
            .type(Type.TEXT)
            .build();

    private static final FullTextSearchAttributeSearchFilter PRODUCT_DESCRIPTION_FTS = FullTextSearchAttributeSearchFilter.builder()
            .name(FilterName.of("description~fts"))
            .attribute(PRODUCT_DESCRIPTION)
            .locale(Locale.ENGLISH)
            .build();

    private static final Entity PRODUCT = Entity.builder()
            .name(EntityName.of("product"))
            .table(TableName.of("product"))
            .pathSegment(PathSegmentName.of("products"))
            .linkName(LinkName.of("products"))
            .attribute(PRODUCT_CODE)
            .attribute(PRODUCT_DESCRIPTION)
            .searchFilter(AttributeSearchFilter.builder()
                    .operation(Operation.EXACT)
                    .name(FilterName.of("code"))
                    .attribute(PRODUCT_CODE)
                    .build())
            .searchFilter(PRODUCT_DESCRIPTION_FTS)
            .build();

    private static final Entity ADDRESS = Entity.builder()
            .name(EntityName.of("address"))
            .table(TableName.of("address"))
            .pathSegment(PathSegmentName.of("addresses"))
            .linkName(LinkName.of("addresses"))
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

    private static final OneToOneRelation INVOICE_PREVIOUS = SourceOneToOneRelation.builder()
            .sourceEndPoint(RelationEndPoint.builder()
                    .entity(INVOICE.getName())
                    .name(RelationName.of("previous_invoice"))
                    .pathSegment(PathSegmentName.of("previous-invoice"))
                    .linkName(LinkName.of("previous_invoice"))
                    .build())
            .targetEndPoint(RelationEndPoint.builder()
                    .entity(INVOICE.getName())
                    .name(RelationName.of("next_invoice"))
                    .pathSegment(PathSegmentName.of("next-invoice"))
                    .linkName(LinkName.of("next_invoice"))
                    .build())
            .targetReference(ColumnName.of("previous_invoice"))
            .build();

    private static final ManyToManyRelation INVOICE_PRODUCTS = ManyToManyRelation.builder()
            .sourceEndPoint(RelationEndPoint.builder()
                    .entity(INVOICE.getName())
                    .name(RelationName.of("products"))
                    .pathSegment(PathSegmentName.of("products"))
                    .linkName(LinkName.of("products"))
                    .build())
            .targetEndPoint(RelationEndPoint.builder()
                    .entity(PRODUCT.getName())
                    .name(RelationName.of("invoices"))
                    .pathSegment(PathSegmentName.of("invoices"))
                    .linkName(LinkName.of("invoices"))
                    .build())
            .joinTable(TableName.of("invoice__products"))
            .sourceReference(ColumnName.of("invoice_id"))
            .targetReference(ColumnName.of("product_id"))
            .build();

    private static final OneToManyRelation PERSON_ADDRESSES = OneToManyRelation.builder()
            .sourceEndPoint(RelationEndPoint.builder()
                    .entity(PERSON.getName())
                    .name(RelationName.of("addresses"))
                    .pathSegment(PathSegmentName.of("addresses"))
                    .linkName(LinkName.of("addresses"))
                    .build())
            .targetEndPoint(RelationEndPoint.builder()
                    .entity(ADDRESS.getName())
                    .name(RelationName.of("person"))
                    .pathSegment(PathSegmentName.of("person"))
                    .linkName(LinkName.of("person"))
                    .build())
            .sourceReference(ColumnName.of("person_id"))
            .build();

    private static final Application APPLICATION = Application.builder()
            .name(ApplicationName.of("invoicing-application"))
            .entity(INVOICE)
            .entity(PERSON)
            .entity(PRODUCT)
            .entity(ADDRESS)
            .entity(ORDER)
            .relation(INVOICE_CUSTOMER)
            .relation(INVOICE_PREVIOUS)
            .relation(PERSON_FRIENDS)
            .relation(INVOICE_PRODUCTS)
            .relation(PERSON_ADDRESSES)
            .build();

    // Monotonic, so the ids sort in the order they are declared
    private static final TimeBasedEpochGenerator UUID_GENERATOR = Generators.timeBasedEpochGenerator();

    private static final EntityId ALICE_ID = EntityId.of(UUID_GENERATOR.generate());
    private static final EntityId BOB_ID = EntityId.of(UUID_GENERATOR.generate());
    private static final EntityId JOHN_ID = EntityId.of(UUID_GENERATOR.generate());
    private static final EntityId INVOICE1_ID = EntityId.of(UUID_GENERATOR.generate());
    private static final EntityId INVOICE2_ID = EntityId.of(UUID_GENERATOR.generate());
    private static final EntityId INVOICE3_ID = EntityId.of(UUID_GENERATOR.generate());
    private static final EntityId PRODUCT1_ID = EntityId.of(UUID_GENERATOR.generate());
    private static final EntityId PRODUCT2_ID = EntityId.of(UUID_GENERATOR.generate());
    private static final EntityId PRODUCT3_ID = EntityId.of(UUID_GENERATOR.generate());
    private static final EntityId ADDRESS1_ID = EntityId.of(UUID_GENERATOR.generate());
    private static final EntityId ADDRESS2_ID = EntityId.of(UUID_GENERATOR.generate());

    private static final Variable ENTITY_VAR = Variable.named("entity");

    private static final ThunkExpression<Boolean> TRUE_EXPRESSION = Scalar.of(true);

    private static final MultivalueAttribute DOCUMENT_TAGS = MultivalueAttribute.builder()
            .name(AttributeName.of("tags"))
            .column(ColumnName.of("tags"))
            .itemType(Type.TEXT)
            .build();

    private static final MultivalueAttribute META_KEYWORDS = MultivalueAttribute.builder()
            .name(AttributeName.of("keywords"))
            .column(ColumnName.of("meta_keywords"))
            .itemType(Type.TEXT)
            .build();

    private static final CompositeAttribute DOCUMENT_META = CompositeAttributeImpl.builder()
            .name(AttributeName.of("meta"))
            .attribute(META_KEYWORDS)
            .build();

    private static final Entity DOCUMENT = Entity.builder()
            .name(EntityName.of("document"))
            .table(TableName.of("document"))
            .pathSegment(PathSegmentName.of("documents"))
            .linkName(LinkName.of("documents"))
            .attribute(DOCUMENT_TAGS)
            .attribute(DOCUMENT_META)
            .build();

    private static final Application TEXT_SET_APPLICATION = Application.builder()
            .name(ApplicationName.of("text-set-application"))
            .entity(DOCUMENT)
            .build();

    @MockitoBean
    private CreateEventConsumer createEventConsumer;

    @MockitoBean
    private UpdateEventConsumer updateEventConsumer;

    @MockitoBean
    private DeleteEventConsumer deleteEventConsumer;

    @MockitoBean
    private LinkEventConsumer linkEventConsumer;

    @MockitoBean
    private UnlinkEventConsumer unlinkEventConsumer;

    @Autowired
    private DSLContext dslContext;

    @Autowired
    private TableCreator tableCreator;

    @Autowired
    private QueryEngine queryEngine;

    @BeforeEach
    void setup() {
        tableCreator.createTables(APPLICATION);
        tableCreator.createTables(TEXT_SET_APPLICATION);
        insertData();
    }

    @AfterEach
    void cleanup() {
        tableCreator.dropTables(TEXT_SET_APPLICATION);
        tableCreator.dropTables(APPLICATION);
    }

    void insertData() {
        var now = Instant.now();
        dslContext.insertInto(DSL.table(DSL.name("person")),
                        DSL.field(DSL.name("id"), UUID.class), DSL.field(DSL.name("name"), String.class), DSL.field(DSL.name("vat"), String.class))
                .values(ALICE_ID.getValue(), "alice", "vat_1")
                .values(BOB_ID.getValue(), "bob", "vat_2")
                .values(JOHN_ID.getValue(), "john", "vat_3")
                .execute();
        dslContext.insertInto(DSL.table(DSL.name("invoice")))
                .set(DSL.field(DSL.name("id"), UUID.class), INVOICE1_ID.getValue())
                .set(DSL.field(DSL.name("version"), Long.class), 150L)
                .set(DSL.field(DSL.name("number"), String.class), "invoice_1")
                .set(DSL.field(DSL.name("amount"), Double.class), 10.0)
                .set(DSL.field(DSL.name("received"), LocalDate.class), LocalDate.parse("2025-01-01"))
                .set(DSL.field(DSL.name("pay_before"), LocalDate.class), LocalDate.parse("2025-01-31"))
                .set(DSL.field(DSL.name("pay_timestamp"), Instant.class), Instant.parse("2025-01-22T23:59:59Z"))
                .set(DSL.field(DSL.name("is_paid"), Boolean.class), true)
                .set(DSL.field(DSL.name("content__id"), String.class), "content_1")
                .set(DSL.field(DSL.name("content__filename"), String.class), "file.pdf")
                .set(DSL.field(DSL.name("content__mimetype"), String.class), "application/pdf")
                .set(DSL.field(DSL.name("content__length"), Long.class), 100L)
                .set(DSL.field(DSL.name("audit_metadata__created_date"), Instant.class), now)
                .set(DSL.field(DSL.name("audit_metadata__created_by_name"), String.class), "bob")
                .set(DSL.field(DSL.name("audit_metadata__last_modified_date"), Instant.class), now)
                .set(DSL.field(DSL.name("audit_metadata__last_modified_by_name"), String.class), "bob")
                .set(DSL.field(DSL.name("customer"), UUID.class), ALICE_ID.getValue())
                .execute();
        dslContext.insertInto(DSL.table(DSL.name("invoice")))
                .set(DSL.field(DSL.name("id"), UUID.class), INVOICE2_ID.getValue())
                .set(DSL.field(DSL.name("version"), Long.class), 9999L)
                .set(DSL.field(DSL.name("number"), String.class), "invoice_2")
                .set(DSL.field(DSL.name("amount"), Double.class), 5.0)
                .set(DSL.field(DSL.name("received"), LocalDate.class), LocalDate.parse("2025-02-01"))
                .set(DSL.field(DSL.name("pay_before"), LocalDate.class), LocalDate.parse("2025-02-28"))
                .set(DSL.field(DSL.name("pay_timestamp"), Instant.class), Instant.parse("2025-02-22T23:59:59Z"))
                .set(DSL.field(DSL.name("is_paid"), Boolean.class), false)
                // no content
                .set(DSL.field(DSL.name("audit_metadata__created_date"), Instant.class), now)
                .set(DSL.field(DSL.name("audit_metadata__created_by_name"), String.class), "alice")
                .set(DSL.field(DSL.name("audit_metadata__last_modified_date"), Instant.class), now)
                .set(DSL.field(DSL.name("audit_metadata__last_modified_by_name"), String.class), "alice")
                .set(DSL.field(DSL.name("customer"), UUID.class), BOB_ID.getValue())
                .set(DSL.field(DSL.name("previous_invoice"), UUID.class), INVOICE1_ID.getValue())
                .execute();
        dslContext.insertInto(DSL.table(DSL.name("invoice")))
                .set(DSL.field(DSL.name("id"), UUID.class), INVOICE3_ID.getValue())
                .set(DSL.field(DSL.name("version"), Long.class), 9999L)
                .set(DSL.field(DSL.name("number"), String.class), "invoice_3")
                .set(DSL.field(DSL.name("amount"), Double.class), 1.0)
                .set(DSL.field(DSL.name("received"), LocalDate.class), LocalDate.parse("2025-02-01"))
                .set(DSL.field(DSL.name("pay_before"), LocalDate.class), LocalDate.parse("2025-02-28"))
                .set(DSL.field(DSL.name("pay_timestamp"), Instant.class), Instant.parse("2025-02-22T23:59:59Z"))
                .set(DSL.field(DSL.name("is_paid"), Boolean.class), false)
                .set(DSL.field(DSL.name("content__id"), String.class), "content_3")
                .set(DSL.field(DSL.name("content__filename"), String.class), "invoice.doc")
                .set(DSL.field(DSL.name("content__mimetype"), String.class), "application/msword")
                .set(DSL.field(DSL.name("content__length"), Long.class), 1048576L)
                .set(DSL.field(DSL.name("audit_metadata__created_date"), Instant.class), now)
                .set(DSL.field(DSL.name("audit_metadata__created_by_name"), String.class), "alice")
                .set(DSL.field(DSL.name("audit_metadata__last_modified_date"), Instant.class), now)
                .set(DSL.field(DSL.name("audit_metadata__last_modified_by_name"), String.class), "alice")
                .set(DSL.field(DSL.name("customer"), UUID.class), BOB_ID.getValue())
                .execute();
        dslContext.insertInto(DSL.table(DSL.name("person__friends")))
                .set(DSL.field(DSL.name("person_src_id"), UUID.class), BOB_ID.getValue())
                .set(DSL.field(DSL.name("person_tgt_id"), UUID.class), ALICE_ID.getValue())
                .execute();
        dslContext.insertInto(DSL.table(DSL.name("product")),
                        DSL.field(DSL.name("id"), UUID.class), DSL.field(DSL.name("code"), String.class), DSL.field(DSL.name("description"), String.class))
                .values(PRODUCT1_ID.getValue(), "code_1", "test description to be queried")
                .values(PRODUCT2_ID.getValue(), "code_2", "")
                .values(PRODUCT3_ID.getValue(), "code_3", null)
                .execute();
        dslContext.insertInto(DSL.table(DSL.name("invoice__products")),
                        DSL.field(DSL.name("invoice_id"), UUID.class), DSL.field(DSL.name("product_id"), UUID.class))
                .values(INVOICE1_ID.getValue(), PRODUCT1_ID.getValue())
                .values(INVOICE1_ID.getValue(), PRODUCT2_ID.getValue())
                .execute();
        dslContext.insertInto(DSL.table(DSL.name("address")), DSL.field(DSL.name("id"), UUID.class))
                .values(ADDRESS1_ID.getValue())
                .values(ADDRESS2_ID.getValue())
                .execute();
    }

    void assertEntitiesUnchanged(Entity entity, List<EntityId> expected) {
        var results = queryEngine.findAll(APPLICATION, entity, Scalar.of(true), null, DEFAULT_PAGE_DATA, List.of());
        var resultList = results.getEntities().stream().map(EntityData::getId).toList();
        assertEquals(expected.size(), resultList.size());
        assertTrue(resultList.containsAll(expected));
    }

    void assertNothingChanged() {
        assertEntitiesUnchanged(PERSON, List.of(ALICE_ID, BOB_ID, JOHN_ID));
        assertEntitiesUnchanged(INVOICE, List.of(INVOICE1_ID, INVOICE2_ID, INVOICE3_ID));
        assertEntitiesUnchanged(PRODUCT, List.of(PRODUCT1_ID, PRODUCT2_ID, PRODUCT3_ID));

        assertTrue(queryEngine.isLinked(
                APPLICATION,
                RelationRequest.forRelation(
                        PERSON_FRIENDS.getSourceEndPoint().getEntity(),
                        BOB_ID,
                        PERSON_FRIENDS.getSourceEndPoint().getName()
                ),
                ALICE_ID,
                TRUE_EXPRESSION
        ));
        assertTrue(queryEngine.isLinked(
                APPLICATION,
                RelationRequest.forRelation(
                        INVOICE_CUSTOMER.getSourceEndPoint().getEntity(),
                        INVOICE1_ID,
                        INVOICE_CUSTOMER.getSourceEndPoint().getName()
                ),
                ALICE_ID,
                TRUE_EXPRESSION
        ));
        assertTrue(queryEngine.isLinked(
                APPLICATION,
                RelationRequest.forRelation(
                        INVOICE_CUSTOMER.getSourceEndPoint().getEntity(),
                        INVOICE2_ID,
                        INVOICE_CUSTOMER.getSourceEndPoint().getName()
                ),
                BOB_ID,
                TRUE_EXPRESSION
        ));
        assertTrue(queryEngine.isLinked(
                APPLICATION,
                RelationRequest.forRelation(
                        INVOICE_PREVIOUS.getSourceEndPoint().getEntity(),
                        INVOICE2_ID,
                        INVOICE_PREVIOUS.getSourceEndPoint().getName()
                ),
                INVOICE1_ID,
                TRUE_EXPRESSION
        ));
        assertTrue(queryEngine.isLinked(
                APPLICATION,
                RelationRequest.forRelation(
                        INVOICE_PRODUCTS.getSourceEndPoint().getEntity(),
                        INVOICE1_ID,
                        INVOICE_PRODUCTS.getSourceEndPoint().getName()
                ),
                PRODUCT1_ID,
                TRUE_EXPRESSION
        ));
        assertTrue(queryEngine.isLinked(
                APPLICATION,
                RelationRequest.forRelation(
                        INVOICE_PRODUCTS.getSourceEndPoint().getEntity(),
                        INVOICE1_ID,
                        INVOICE_PRODUCTS.getSourceEndPoint().getName()
                ),
                PRODUCT2_ID,
                TRUE_EXPRESSION
        ));

        // These are tried in invalidSetRelationData and invalidAddRelationData
        assertFalse(queryEngine.isLinked(
                APPLICATION,
                RelationRequest.forRelation(
                        INVOICE_PREVIOUS.getSourceEndPoint().getEntity(),
                        INVOICE1_ID,
                        INVOICE_PREVIOUS.getSourceEndPoint().getName()
                ),
                INVOICE1_ID,
                TRUE_EXPRESSION
        ));
        assertFalse(queryEngine.isLinked(
                APPLICATION,
                RelationRequest.forRelation(
                        INVOICE_PREVIOUS.getSourceEndPoint().getEntity(),
                        INVOICE1_ID,
                        INVOICE_PREVIOUS.getSourceEndPoint().getName()
                ),
                INVOICE2_ID,
                TRUE_EXPRESSION
        ));
        assertFalse(queryEngine.isLinked(
                APPLICATION,
                RelationRequest.forRelation(
                        INVOICE_PRODUCTS.getSourceEndPoint().getEntity(),
                        INVOICE1_ID,
                        INVOICE_PRODUCTS.getSourceEndPoint().getName()
                ),
                PRODUCT3_ID,
                TRUE_EXPRESSION
        ));
    }

    static Stream<ThunkExpression<Boolean>> validExpressions() {
        return Stream.of(
                // equals (double)
                Comparison.areEqual(
                        SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("amount")),
                        Scalar.of(10.0)
                ),
                // equals (long)
                Comparison.areEqual(
                        SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("content"), SymbolicReference.path("length")),
                        Scalar.of(100L)
                ),
                // not equals
                Comparison.notEqual(
                        SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("number")),
                        Scalar.of("invoice_2")
                ),
                // and, less than, greater than
                LogicalOperation.conjunction(Stream.of(
                        Comparison.greater(
                                SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("amount")),
                                Scalar.of(6.0)
                        ),
                        Comparison.less(
                                SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("amount")),
                                Scalar.of(12.0)
                        )
                )),
                // and, less than or equals, greater than or equals
                LogicalOperation.conjunction(Stream.of(
                        Comparison.greaterOrEquals(
                                SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("amount")),
                                Scalar.of(6.0)
                        ),
                        Comparison.lessOrEquals(
                                SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("amount")),
                                Scalar.of(10.0)
                        )
                )),
                // or (when query parameter is provided multiple times)
                LogicalOperation.disjunction(Stream.of(
                        Comparison.areEqual(
                                SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("amount")),
                                Scalar.of(0.0)
                        ),
                        Comparison.areEqual(
                                SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("amount")),
                                Scalar.of(10.0)
                        )
                )),
                // not
                LogicalOperation.negation(
                        Comparison.areEqual(
                                SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("number")),
                                Scalar.of("invoice_2")
                        )
                ),
                // plus
                Comparison.areEqual(
                        NumericFunction.plus(SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("amount")), Scalar.of(10.0)),
                        Scalar.of(20.0)
                ),
                // multiply
                Comparison.areEqual(
                        NumericFunction.multiply(SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("amount")), Scalar.of(2L)),
                        Scalar.of(20.0)
                ),
                // minus
                Comparison.areEqual(
                        NumericFunction.minus(SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("amount")), Scalar.of(10.0)),
                        Scalar.of(0.0)
                ),
                // divide
                Comparison.areEqual(
                        NumericFunction.divide(SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("amount")), Scalar.of(2L)),
                        Scalar.of(5.0)
                ),
                // modulo
                Comparison.areEqual(
                        NumericFunction.modulus(SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("amount")), Scalar.of(3L)),
                        Scalar.of(1.0)
                ),
                // normalize
                SearchComparison.normalizedEqual(
                        SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("number")),
                        Scalar.of("invoice_¹") // invoice_1
                ),
                // contentgrid prefix search
                SearchComparison.contentGridPrefixSearchMatch(
                        SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("audit_metadata"), SymbolicReference.path("created_by"), SymbolicReference.path("name")),
                        Scalar.of("Bö") // bob
                ),
                // across relation, to one
                SearchComparison.normalizedEqual(SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("customer"), SymbolicReference.path("name")),
                        Scalar.of("alice")
                ),
                // across relation, to many
                SearchComparison.normalizedEqual(SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("products"), SymbolicReference.pathVar("x"), SymbolicReference.path("code")),
                        Scalar.of("code_1")
                ),
                // across relation, to many, id
                SearchComparison.areEqual(
                        SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("products"), SymbolicReference.pathVar("x"), SymbolicReference.path("id")),
                        Scalar.of(PRODUCT1_ID.getValue())
                )
        );
    }

    @ParameterizedTest
    @MethodSource("validExpressions")
    void findAllValidExpression(ThunkExpression<Boolean> expression) {
        var slice = queryEngine.findAll(APPLICATION, INVOICE, expression, null, DEFAULT_PAGE_DATA, List.of());
        var results = slice.getEntities();

        assertThat(results).extracting(EntityData::getId)
                .contains(INVOICE1_ID)
                .doesNotContain(INVOICE2_ID);
                // Don't care about invoice_3, sometimes it matches, sometimes it doesn't
    }


    @ParameterizedTest
    @MethodSource("validExpressions")
    void findByIdValidPermissionExpression(ThunkExpression<Boolean> expression) {
        assertThat(queryEngine.findById(APPLICATION, EntityRequest.forEntity(INVOICE.getName(), INVOICE1_ID), expression))
                .isPresent();
        assertThrows(PermissionDeniedException.class, () -> queryEngine.findById(APPLICATION, EntityRequest.forEntity(INVOICE.getName(), INVOICE2_ID), expression));
    }

    static Stream<ThunkExpression<Boolean>> invalidExpressions() {
        return Stream.of(
                // use of null value
                Comparison.areEqual(
                        SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("content"), SymbolicReference.path("id")),
                        Scalar.nullValue()
                ),
                // use of null string value
                Comparison.areEqual(
                        SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("content"), SymbolicReference.path("id")),
                        Scalar.of((String) null)
                ),
                // use of variable
                Comparison.areEqual(Variable.named("foo"), Scalar.of("alice")),
                // use of wrong variable
                Comparison.areEqual(
                        SymbolicReference.of(Variable.named("user"), SymbolicReference.path("number")),
                        Scalar.of("alice")
                ),
                // no path
                Comparison.areEqual(SymbolicReference.of(ENTITY_VAR), Scalar.of("alice")),
                // path too short
                Comparison.areEqual(
                        SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("content")),
                        Scalar.of("alice")
                ),
                // path too long
                Comparison.areEqual(
                        SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("number"), SymbolicReference.path("id")),
                        Scalar.of("alice")
                ),
                // non-existing attribute on entity
                Comparison.areEqual(
                        SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("non_existing")),
                        Scalar.of("alice")
                ),
                // non-existing attribute on relation (exists on source entity)
                Comparison.areEqual(
                        SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("customer"), SymbolicReference.path("number")),
                        Scalar.of("alice")
                ),
                // non-existing attribute on composite attribute (exists on parent attribute)
                Comparison.areEqual(
                        SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("audit_metadata"), SymbolicReference.path("number")),
                        Scalar.of("alice")
                ),
                // variable access on entity (variable name from existing attribute)
                Comparison.areEqual(
                        SymbolicReference.of(ENTITY_VAR, SymbolicReference.pathVar("number")),
                        Scalar.of("alice")
                ),
                // variable access on composite attribute (variable name from existing attribute)
                Comparison.areEqual(
                        SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("audit_metadata"), SymbolicReference.path("created_by"), SymbolicReference.pathVar("name")),
                        Scalar.of("alice")
                ),
                // variable access on *-to-one relation
                Comparison.areEqual(
                        SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("customer"), SymbolicReference.pathVar("__var_x0001__"), SymbolicReference.path("name")),
                        Scalar.of("alice")
                ),
                // no variable access on *-to-many relation
                Comparison.areEqual(
                        SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("customer"), SymbolicReference.path("friends"), SymbolicReference.path("name")),
                        Scalar.of("alice")
                ),
                // same variable used multiple times
                Comparison.areEqual(
                        SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("customer"), SymbolicReference.path("friends"), SymbolicReference.pathVar("x"), SymbolicReference.pathVar("name")),
                        SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("previous_invoice"), SymbolicReference.path("customer"), SymbolicReference.path("friends"), SymbolicReference.pathVar("x"), SymbolicReference.pathVar("name"))
                )
        );
    }

    @ParameterizedTest
    @MethodSource("invalidExpressions")
    void findAllInvalidExpression(ThunkExpression<Boolean> expression) {
        assertThrows(InvalidThunkExpressionException.class, () -> queryEngine.findAll(APPLICATION, INVOICE, expression, null, DEFAULT_PAGE_DATA, List.of()));
    }

    private static ThunkExpression<Boolean> productDescriptionFts(String value) {
        return SearchComparison.contentGridFullTextSearchMatch(
                SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("description")),
                Scalar.of(value), Locale.ENGLISH);
    }

    @Test
    void findAllFullTextSearchWithHighlights() {
        var expression = productDescriptionFts("query");
        var highlights = List.of(new HighlightData(PRODUCT_DESCRIPTION_FTS.getName(), expression));

        var slice = queryEngine.findAll(APPLICATION, PRODUCT, expression, null, DEFAULT_PAGE_DATA, highlights);

        assertThat(slice.getEntities()).extracting(EntityData::getId).containsExactly(PRODUCT1_ID);
        // "query" matches the stemmed variant "queried"
        assertThat(slice.getHighlights()).containsExactly(Map.entry(PRODUCT1_ID, List.of(
                new HighlightResult(PRODUCT_DESCRIPTION_FTS.getName(), false, List.of(
                        new MatchContext("test description to be queried", 0, null, List.of(new Range(23, 30)), null)
                ))
        )));
    }

    @Test
    void findAllFullTextSearchWithHighlightsMultipleValues() {
        var expression = LogicalOperation.disjunction(List.of(
                productDescriptionFts("query"),
                productDescriptionFts("descriptions")
        ));
        var highlights = List.of(new HighlightData(PRODUCT_DESCRIPTION_FTS.getName(), expression));

        var slice = queryEngine.findAll(APPLICATION, PRODUCT, expression, null, DEFAULT_PAGE_DATA, highlights);

        // All values of one search parameter are marked in a single result
        assertThat(slice.getHighlights()).containsExactly(Map.entry(PRODUCT1_ID, List.of(
                new HighlightResult(PRODUCT_DESCRIPTION_FTS.getName(), false, List.of(
                        new MatchContext("test description to be queried", 0, null,
                                List.of(new Range(5, 16), new Range(23, 30)), null)
                ))
        )));
    }

    @ParameterizedTest
    @ValueSource(strings = {"cafe", "café"})
    void findAllFullTextSearchWithHighlightsIgnoresAccents(String value) {
        var description = "Café Central, the café near the station";
        dslContext.update(DSL.table(DSL.name("product")))
                .set(DSL.field(DSL.name("description"), String.class), description)
                .where(DSL.field(DSL.name("id"), UUID.class).eq(PRODUCT2_ID.getValue()))
                .execute();
        var expression = productDescriptionFts(value);
        var highlights = List.of(new HighlightData(PRODUCT_DESCRIPTION_FTS.getName(), expression));

        var slice = queryEngine.findAll(APPLICATION, PRODUCT, expression, null, DEFAULT_PAGE_DATA, highlights);

        assertThat(slice.getHighlights()).containsExactly(Map.entry(PRODUCT2_ID, List.of(
                new HighlightResult(PRODUCT_DESCRIPTION_FTS.getName(), false, List.of(
                        new MatchContext(description, 0, null, List.of(new Range(0, 4), new Range(18, 22)), null)
                ))
        )));
    }

    @Test
    @Allow.PlainSQL
    void findAllFullTextSearchWithHighlightsWithoutAccentInsensitiveConfig() {
        dslContext.execute(DSL.sql("DROP TEXT SEARCH CONFIGURATION {0};",
                DSL.name("extensions", JOOQUtils.headlineConfigName("English"))));
        var expression = productDescriptionFts("query");
        var highlights = List.of(new HighlightData(PRODUCT_DESCRIPTION_FTS.getName(), expression));

        var slice = queryEngine.findAll(APPLICATION, PRODUCT, expression, null, DEFAULT_PAGE_DATA, highlights);

        assertThat(slice.getHighlights()).containsExactly(Map.entry(PRODUCT1_ID, List.of(
                new HighlightResult(PRODUCT_DESCRIPTION_FTS.getName(), false, List.of(
                        new MatchContext("test description to be queried", 0, null, List.of(new Range(23, 30)), null)
                ))
        )));
    }

    @Test
    void findAllWithHighlightsOmitsEntitiesWithoutMatch() {
        // Every product is returned, but only PRODUCT1 has a description containing the term
        var highlights = List.of(new HighlightData(PRODUCT_DESCRIPTION_FTS.getName(), productDescriptionFts("query")));

        var slice = queryEngine.findAll(APPLICATION, PRODUCT, TRUE_EXPRESSION, null, DEFAULT_PAGE_DATA, highlights);

        assertThat(slice.getEntities()).extracting(EntityData::getId)
                .containsExactlyInAnyOrder(PRODUCT1_ID, PRODUCT2_ID, PRODUCT3_ID);
        assertThat(slice.getHighlights()).containsOnlyKeys(PRODUCT1_ID);
    }

    @Test
    void findAllWithUnsupportedHighlightReturnsNoHighlights() {
        var expression = Comparison.notEqual(
                SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("code")),
                Scalar.of("code_2"));
        var highlights = List.of(new HighlightData(FilterName.of("code~not"), expression));

        var slice = queryEngine.findAll(APPLICATION, PRODUCT, expression, null, DEFAULT_PAGE_DATA, highlights);

        assertThat(slice.getEntities()).extracting(EntityData::getId).containsExactlyInAnyOrder(PRODUCT1_ID, PRODUCT3_ID);
        assertThat(slice.getHighlights()).isEmpty();
    }

    private static final FilterName PRODUCT_CODE_FILTER = FilterName.of("code");
    private static final FilterName PRODUCT_DESCRIPTION_PREFIX_FILTER = FilterName.of("description~prefix");

    private static ThunkExpression<Boolean> productDescriptionPrefix(String value) {
        return SearchComparison.contentGridPrefixSearchMatch(
                SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("description")),
                Scalar.of(value));
    }

    private static HighlightResult wholeValueHighlight(FilterName filter, String value) {
        return new HighlightResult(filter, false, List.of(
                new MatchContext(value, 0, null, List.of(new Range(0, value.length())), null)));
    }

    @Test
    void findAllExactMatchWithHighlights() {
        var expression = Comparison.areEqual(
                SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("code")),
                Scalar.of("code_1"));
        var highlights = List.of(new HighlightData(PRODUCT_CODE_FILTER, expression));

        var slice = queryEngine.findAll(APPLICATION, PRODUCT, expression, null, DEFAULT_PAGE_DATA, highlights);

        assertThat(slice.getHighlights()).containsExactly(
                Map.entry(PRODUCT1_ID, List.of(wholeValueHighlight(PRODUCT_CODE_FILTER, "code_1"))));
    }

    @Test
    void findAllExactMatchMultipleValuesWithHighlights() {
        var expression = Comparison.in(
                SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("code")),
                new SetValue(Set.of(Scalar.of("code_1"), Scalar.of("code_2"))));
        var highlights = List.of(new HighlightData(PRODUCT_CODE_FILTER, expression));

        var slice = queryEngine.findAll(APPLICATION, PRODUCT, expression, null, DEFAULT_PAGE_DATA, highlights);

        assertThat(slice.getHighlights()).containsOnly(
                Map.entry(PRODUCT1_ID, List.of(wholeValueHighlight(PRODUCT_CODE_FILTER, "code_1"))),
                Map.entry(PRODUCT2_ID, List.of(wholeValueHighlight(PRODUCT_CODE_FILTER, "code_2"))));
    }

    @Test
    void findAllPrefixSearchWithHighlights() {
        // The prefix is compared case- and accent-insensitively, so it matches "test"
        var expression = productDescriptionPrefix("TÉST");
        var highlights = List.of(new HighlightData(PRODUCT_DESCRIPTION_PREFIX_FILTER, expression));

        var slice = queryEngine.findAll(APPLICATION, PRODUCT, expression, null, DEFAULT_PAGE_DATA, highlights);

        assertThat(slice.getHighlights()).containsExactly(Map.entry(PRODUCT1_ID, List.of(
                new HighlightResult(PRODUCT_DESCRIPTION_PREFIX_FILTER, false, List.of(
                        new MatchContext("test description to be queried", 0, null, List.of(new Range(0, 4)), null)
                ))
        )));
    }

    @ParameterizedTest
    @CsvSource({
            // Only the matching prefix is highlighted
            "test, testing, 4",
            "testing, test, 4",
            // The longest matching prefix wins
            "test, test d, 6",
            "test d, test, 6",
    })
    void findAllPrefixSearchMultipleValuesWithHighlights(String first, String second, int end) {
        var expression = LogicalOperation.disjunction(List.of(
                productDescriptionPrefix(first),
                productDescriptionPrefix(second)
        ));
        var highlights = List.of(new HighlightData(PRODUCT_DESCRIPTION_PREFIX_FILTER, expression));

        var slice = queryEngine.findAll(APPLICATION, PRODUCT, expression, null, DEFAULT_PAGE_DATA, highlights);

        assertThat(slice.getHighlights()).containsExactly(Map.entry(PRODUCT1_ID, List.of(
                new HighlightResult(PRODUCT_DESCRIPTION_PREFIX_FILTER, false, List.of(
                        new MatchContext("test description to be queried", 0, null, List.of(new Range(0, end)), null)
                ))
        )));
    }

    private static final FilterName PRODUCTS_CODE_FILTER = FilterName.of("products.code");

    private static SymbolicReference productsPath(String attribute) {
        return productsPath("x", attribute);
    }

    private static SymbolicReference productsPath(String variable, String attribute) {
        return SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("products"), SymbolicReference.pathVar(variable),
                SymbolicReference.path(attribute));
    }

    private static MatchContext relatedContext(String value, Range range, EntityName entity, EntityId id) {
        return new MatchContext(value, 0, null, List.of(range), EntityIdentity.forEntity(entity, id));
    }

    @Test
    void findAllExactMatchOverToManyRelationWithHighlights() {
        var expression = Comparison.in(productsPath("code"),
                new SetValue(Set.of(Scalar.of("code_1"), Scalar.of("code_2"))));
        var highlights = List.of(new HighlightData(PRODUCTS_CODE_FILTER, expression));

        var slice = queryEngine.findAll(APPLICATION, INVOICE, expression, null, DEFAULT_PAGE_DATA, highlights);

        // Each matching product gets its own context, in id order
        assertThat(slice.getHighlights()).containsExactly(Map.entry(INVOICE1_ID, List.of(
                new HighlightResult(PRODUCTS_CODE_FILTER, false, List.of(
                        relatedContext("code_1", new Range(0, 6), PRODUCT.getName(), PRODUCT1_ID),
                        relatedContext("code_2", new Range(0, 6), PRODUCT.getName(), PRODUCT2_ID)
                ))
        )));
    }

    @Test
    void findAllOverToManyRelationHighlightsOnlyMatchingRelatedEntities() {
        // PRODUCT1 is linked to INVOICE1 too, but doesn't match
        var expression = Comparison.areEqual(productsPath("code"), Scalar.of("code_2"));
        var highlights = List.of(new HighlightData(PRODUCTS_CODE_FILTER, expression));

        var slice = queryEngine.findAll(APPLICATION, INVOICE, expression, null, DEFAULT_PAGE_DATA, highlights);

        assertThat(slice.getHighlights()).containsExactly(Map.entry(INVOICE1_ID, List.of(
                new HighlightResult(PRODUCTS_CODE_FILTER, false, List.of(
                        relatedContext("code_2", new Range(0, 6), PRODUCT.getName(), PRODUCT2_ID)
                ))
        )));
    }

    @Test
    void findAllPrefixSearchMultipleValuesOverToManyRelationWithHighlights() {
        var filter = FilterName.of("products.code~prefix");
        // Each value matches a different product; like the search filters do, each value has its own variable
        var expression = LogicalOperation.disjunction(List.of(
                SearchComparison.contentGridPrefixSearchMatch(productsPath("x", "code"), Scalar.of("code_1")),
                SearchComparison.contentGridPrefixSearchMatch(productsPath("y", "code"), Scalar.of("code_2"))
        ));
        var highlights = List.of(new HighlightData(filter, expression));

        var slice = queryEngine.findAll(APPLICATION, INVOICE, expression, null, DEFAULT_PAGE_DATA, highlights);

        assertThat(slice.getHighlights()).containsExactly(Map.entry(INVOICE1_ID, List.of(
                new HighlightResult(filter, false, List.of(
                        relatedContext("code_1", new Range(0, 6), PRODUCT.getName(), PRODUCT1_ID),
                        relatedContext("code_2", new Range(0, 6), PRODUCT.getName(), PRODUCT2_ID)
                ))
        )));
    }

    @Test
    void findAllFullTextSearchOverToManyRelationWithHighlights() {
        var filter = FilterName.of("products.description~fts");
        var expression = SearchComparison.contentGridFullTextSearchMatch(productsPath("description"),
                Scalar.of("query"), Locale.ENGLISH);
        var highlights = List.of(new HighlightData(filter, expression));

        var slice = queryEngine.findAll(APPLICATION, INVOICE, expression, null, DEFAULT_PAGE_DATA, highlights);

        assertThat(slice.getHighlights()).containsExactly(Map.entry(INVOICE1_ID, List.of(
                new HighlightResult(filter, false, List.of(
                        relatedContext("test description to be queried", new Range(23, 30), PRODUCT.getName(),
                                PRODUCT1_ID)
                ))
        )));
    }

    @Test
    void findAllExactMatchOverToOneRelationWithHighlights() {
        var filter = FilterName.of("customer.name");
        var expression = Comparison.areEqual(
                SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("customer"), SymbolicReference.path("name")),
                Scalar.of("alice"));
        var highlights = List.of(new HighlightData(filter, expression));

        var slice = queryEngine.findAll(APPLICATION, INVOICE, expression, null, DEFAULT_PAGE_DATA, highlights);

        assertThat(slice.getHighlights()).containsExactly(Map.entry(INVOICE1_ID, List.of(
                new HighlightResult(filter, false, List.of(
                        relatedContext("alice", new Range(0, 5), PERSON.getName(), ALICE_ID)
                ))
        )));
    }

    @Test
    void findAllExactMatchOverMultipleRelationsWithHighlights() {
        var filter = FilterName.of("customer.friends.name");
        var expression = Comparison.areEqual(
                SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("customer"), SymbolicReference.path("friends"),
                        SymbolicReference.pathVar("x"), SymbolicReference.path("name")),
                Scalar.of("alice"));
        var highlights = List.of(new HighlightData(filter, expression));

        var slice = queryEngine.findAll(APPLICATION, INVOICE, expression, null, DEFAULT_PAGE_DATA, highlights);

        // The context points to the entity at the end of the path; bob, the customer of these invoices, is friends with alice
        var aliceHighlight = List.of(new HighlightResult(filter, false, List.of(
                relatedContext("alice", new Range(0, 5), PERSON.getName(), ALICE_ID))));
        assertThat(slice.getHighlights()).containsOnly(
                Map.entry(INVOICE2_ID, aliceHighlight),
                Map.entry(INVOICE3_ID, aliceHighlight));
    }

    static Stream<EntityCreateData> validCreateData() {
        return Stream.of(
                // Valid person
                EntityCreateData.builder()
                        .entityName(PERSON.getName())
                        .attribute(SimpleAttributeData.builder()
                                .name(PERSON_NAME.getName())
                                .value("random_name")
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(PERSON_VAT.getName())
                                .value("random_vat")
                                .build())
                        .build(),
                // All attributes and relations provided
                EntityCreateData.builder()
                        .entityName(INVOICE.getName())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_NUMBER.getName())
                                .value("random_number")
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_AMOUNT.getName())
                                .value(BigDecimal.valueOf(25.0))
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_RECEIVED.getName())
                                .value(LocalDate.parse("2025-01-01"))
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_PAY_BEFORE.getName())
                                .value(LocalDate.parse("2025-02-01"))
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_PAY_TIMESTAMP.getName())
                                .value(Instant.parse("2025-01-22T22:22:22Z"))
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_IS_PAID.getName())
                                .value(true)
                                .build())
                        .attribute(CompositeAttributeData.builder()
                                .name(INVOICE_CONTENT.getName())
                                .attribute(SimpleAttributeData.builder()
                                        .name(INVOICE_CONTENT.getId().getName())
                                        .value("random_id") // id comes from object storage
                                        .build())
                                .attribute(SimpleAttributeData.builder()
                                        .name(INVOICE_CONTENT.getFilename().getName())
                                        .value("random_filename")
                                        .build())
                                .attribute(SimpleAttributeData.builder()
                                        .name(INVOICE_CONTENT.getMimetype().getName())
                                        .value("random_mimetype")
                                        .build())
                                .attribute(SimpleAttributeData.builder()
                                        .name(INVOICE_CONTENT.getLength().getName())
                                        .value(100L)
                                        .build())
                                .build())
                        // audit_metadata not provided (readonly)
                        .relation(XToOneRelationData.builder()
                                .name(INVOICE_CUSTOMER.getSourceEndPoint().getName())
                                .ref(ALICE_ID)
                                .build())
                        .relation(XToOneRelationData.builder()
                                .name(INVOICE_PREVIOUS.getSourceEndPoint().getName())
                                .ref(INVOICE2_ID)
                                .build())
                        .relation(XToOneRelationData.builder()
                                .name(INVOICE_PREVIOUS.getTargetEndPoint().getName()) // next_invoice
                                .ref(INVOICE1_ID)
                                .build())
                        .relation(XToManyRelationData.builder()
                                .name(INVOICE_PRODUCTS.getSourceEndPoint().getName())
                                .ref(PRODUCT1_ID)
                                .ref(PRODUCT2_ID)
                                .build())
                        .build(),
                // Only required attributes/relations provided
                EntityCreateData.builder()
                        .entityName(INVOICE.getName())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_NUMBER.getName())
                                .value("random_number")
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_AMOUNT.getName())
                                .value(BigDecimal.valueOf(25.0))
                                .build())
                        .relation(XToOneRelationData.builder()
                                .name(INVOICE_CUSTOMER.getSourceEndPoint().getName())
                                .ref(ALICE_ID)
                                .build())
                        .build(),
                // Null for non-required attribute
                EntityCreateData.builder()
                        .entityName(INVOICE.getName())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_NUMBER.getName())
                                .value("random_number")
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_AMOUNT.getName())
                                .value(BigDecimal.valueOf(25.0))
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_IS_PAID.getName())
                                .value(null) // null for attribute
                                .build())
                        .relation(XToOneRelationData.builder()
                                .name(INVOICE_CUSTOMER.getSourceEndPoint().getName())
                                .ref(ALICE_ID)
                                .build())
                        .build(),
                // Empty CompositeAttributeData, empty XToManyRelationData
                EntityCreateData.builder()
                        .entityName(INVOICE.getName())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_NUMBER.getName())
                                .value("random_number")
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_AMOUNT.getName())
                                .value(BigDecimal.valueOf(25.0))
                                .build())
                        .attribute(CompositeAttributeData.builder()
                                .name(INVOICE_CONTENT.getName())
                                .build()) // empty
                        .relation(XToOneRelationData.builder()
                                .name(INVOICE_CUSTOMER.getSourceEndPoint().getName())
                                .ref(ALICE_ID)
                                .build())
                        .relation(XToManyRelationData.builder()
                                .name(INVOICE_PRODUCTS.getSourceEndPoint().getName())
                                .build()) // empty
                        .build()
        );
    }

    @ParameterizedTest
    @MethodSource("validCreateData")
    void createEntityValidData(EntityCreateData data) {
        var createdEntity = queryEngine.create(APPLICATION, data, TRUE_EXPRESSION, createEventConsumer);
        var entity = APPLICATION.getEntityByName(data.getEntityName()).orElseThrow();
        var actual = queryEngine.findById(APPLICATION, createdEntity.getIdentity().toRequest(), TRUE_EXPRESSION).orElseThrow();

        // Create EntityData with same structure for comparison
        var expectedEntityData = new EntityData(createdEntity.getIdentity(), data.getAttributes());
        assertEntityDataEquals(expectedEntityData, createdEntity);
        assertEntityDataEquals(expectedEntityData, actual);

        for (var relationData : data.getRelations()) {
            var relation = APPLICATION.getRelationForEntity(entity, relationData.getName()).orElseThrow();
            var relationRequest = RelationRequest.forRelation(
                    relation.getSourceEndPoint().getEntity(),
                    createdEntity.getId(),
                    relation.getSourceEndPoint().getName()
            );
            if (relation instanceof OneToManyRelation || relation instanceof ManyToManyRelation) {
                var xToManyRelationData = assertInstanceOf(XToManyRelationData.class, relationData);
                for (var ref : xToManyRelationData.getRefs()) {
                    assertTrue(queryEngine.isLinked(
                            APPLICATION,
                            relationRequest,
                            ref,
                            TRUE_EXPRESSION
                    ));
                }
            } else {
                var xToOneRelationData = assertInstanceOf(XToOneRelationData.class, relationData);
                assertTrue(queryEngine.isLinked(
                        APPLICATION,
                        relationRequest,
                        xToOneRelationData.getRef(),
                        TRUE_EXPRESSION
                ));
            }
        }
    }

    @Test
    void createEntityWithTextSetInsideCompositeAttribute() {
        var created = queryEngine.create(TEXT_SET_APPLICATION, EntityCreateData.builder()
                .entityName(DOCUMENT.getName())
                .attribute(CompositeAttributeData.builder()
                        .name(DOCUMENT_META.getName())
                        .attribute(SimpleAttributeData.builder()
                                .name(META_KEYWORDS.getName())
                                .value(List.of("alpha", "beta"))
                                .build())
                        .build())
                .build(), TRUE_EXPRESSION, createEventConsumer);

        var actual = queryEngine.findById(TEXT_SET_APPLICATION, created.getIdentity().toRequest(),
                TRUE_EXPRESSION).orElseThrow();
        var meta = assertInstanceOf(CompositeAttributeData.class,
                actual.getAttributeByName(DOCUMENT_META.getName()).orElseThrow());
        var keywords = assertInstanceOf(SimpleAttributeData.class,
                meta.getAttributeByName(META_KEYWORDS.getName()).orElseThrow());
        assertThat(keywords.getValue()).asInstanceOf(InstanceOfAssertFactories.list(String.class))
                .containsExactlyInAnyOrder("alpha", "beta");
    }

    @Test
    void createEntityWithTextSetAttribute() {
        var created = queryEngine.create(TEXT_SET_APPLICATION, EntityCreateData.builder()
                .entityName(DOCUMENT.getName())
                .attribute(SimpleAttributeData.builder()
                        .name(DOCUMENT_TAGS.getName())
                        .value(List.of("urgent", "archived"))
                        .build())
                .build(), TRUE_EXPRESSION, createEventConsumer);

        var actual = queryEngine.findById(TEXT_SET_APPLICATION, created.getIdentity().toRequest(), TRUE_EXPRESSION)
                .orElseThrow();
        var actualTags = assertInstanceOf(SimpleAttributeData.class,
                actual.getAttributeByName(DOCUMENT_TAGS.getName()).orElseThrow());
        // A set has no defined order, so the elements are compared order-agnostically
        assertThat(actualTags.getValue()).asInstanceOf(InstanceOfAssertFactories.list(String.class))
                .containsExactlyInAnyOrder("urgent", "archived");

        // A row created without tags reads back as the empty list (the column default)
        var createdEmpty = queryEngine.create(TEXT_SET_APPLICATION, EntityCreateData.builder()
                .entityName(DOCUMENT.getName())
                .build(), TRUE_EXPRESSION, createEventConsumer);
        var actualEmpty = queryEngine
                .findById(TEXT_SET_APPLICATION, createdEmpty.getIdentity().toRequest(), TRUE_EXPRESSION)
                .orElseThrow();
        var emptyTags = assertInstanceOf(SimpleAttributeData.class,
                actualEmpty.getAttributeByName(DOCUMENT_TAGS.getName()).orElseThrow());
        assertEquals(List.of(), emptyTags.getValue());

        // The collection listing uses an untyped select; the array column must come back identically
        var slice = queryEngine.findAll(TEXT_SET_APPLICATION, DOCUMENT, TRUE_EXPRESSION, null, DEFAULT_PAGE_DATA, List.of());
        assertThat(slice.getEntities())
                .extracting(entity -> assertInstanceOf(SimpleAttributeData.class,
                        entity.getAttributeByName(DOCUMENT_TAGS.getName()).orElseThrow()).getValue())
                .containsExactlyInAnyOrder(List.of("urgent", "archived"), List.of());
    }

    static Stream<Arguments> invalidTextSetValues() {
        return Stream.of(
                Arguments.argumentSet("not a list", "urgent"),
                Arguments.argumentSet("non-string element", List.of("urgent", 123))
        );
    }

    @ParameterizedTest
    @MethodSource("invalidTextSetValues")
    void createEntityWithInvalidTextSetValue(Object value) {
        var createData = EntityCreateData.builder()
                .entityName(DOCUMENT.getName())
                .attribute(SimpleAttributeData.builder()
                        .name(DOCUMENT_TAGS.getName())
                        .value(value)
                        .build())
                .build();
        assertThrows(IllegalInputDataException.class,
                () -> queryEngine.create(TEXT_SET_APPLICATION, createData, TRUE_EXPRESSION, createEventConsumer));
    }

    @ParameterizedTest
    @CsvSource({
            "100,false",
            "200,true"
    })
    void createEntityPermissionCheck(int maxAmount, boolean allowed) {
        var entityData = EntityCreateData.builder()
                .entityName(INVOICE.getName())
                .attribute(new SimpleAttributeData<>(INVOICE_NUMBER.getName(), "abc-123"))
                .attribute(new SimpleAttributeData<>(INVOICE_AMOUNT.getName(), BigDecimal.valueOf(150)))
                .relation(XToOneRelationData.builder()
                        .name(INVOICE_CUSTOMER.getSourceEndPoint().getName())
                        .ref(ALICE_ID)
                        .build())
                .build();
        var permissionCheck = Comparison.less(
                SymbolicReference.parse("entity.amount"),
                Scalar.of(maxAmount)
        );

        if(allowed) {
            var createdEntity = queryEngine.create(APPLICATION, entityData, permissionCheck, createEventConsumer);
            assertNotNull(createdEntity);
        } else {
            assertThrows(PermissionDeniedException.class, () -> queryEngine.create(APPLICATION, entityData, permissionCheck, createEventConsumer));
            assertNothingChanged();
        }
    }

    private static void assertEntityDataEquals(EntityData expected, EntityData actual) {
        assertEquals(expected.getIdentity(), actual.getIdentity());
        // assert the expected data is present in the actual data
        for (var expectedAttr : expected.getAttributes()) {
            var actualAttr = actual.getAttributeByName(expectedAttr.getName()).orElseThrow();
            assertAttributeDataEquals(expectedAttr, actualAttr);
        }
    }

    private static void assertAttributeDataEquals(AttributeData expected, AttributeData actual) {
        assertEquals(expected.getName(), actual.getName());
        // assert the expected data is present in the actual data
        switch (expected) {
            case SimpleAttributeData<?> expectedData -> {
                var actualData = assertInstanceOf(SimpleAttributeData.class, actual);
                assertEquals(expectedData.getValue(), actualData.getValue());
            }
            case CompositeAttributeData expectedData -> {
                var actualData = assertInstanceOf(CompositeAttributeData.class, actual);
                for (var expectedAttr : expectedData.getAttributes()) {
                    var actualAttr = actualData.getAttributeByName(expectedAttr.getName()).orElseThrow();
                    assertAttributeDataEquals(expectedAttr, actualAttr);
                }
            }
        }
    }

    static Stream<Arguments> invalidCreateData() {
        return Stream.of(
                Arguments.argumentSet("invalid entity name", EntityDefinitionNotFoundException.class,
                EntityCreateData.builder()
                        .entityName(EntityName.of("invalid_entity"))
                        .attribute(SimpleAttributeData.builder()
                                .name(PERSON_NAME.getName())
                                .value("random_name")
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(PERSON_VAT.getName())
                                .value("random_vat")
                                .build())
                        .build()),
                Arguments.argumentSet("invalid attribute name", IllegalInputDataException.class,
                EntityCreateData.builder()
                        .entityName(PERSON.getName())
                        .attribute(SimpleAttributeData.builder()
                                .name(AttributeName.of("invalid_attribute"))
                                .value("value")
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(PERSON_VAT.getName())
                                .value("random_vat")
                                .build())
                        .build()),
                Arguments.argumentSet("missing required attribute", RequiredConstraintViolationException.class,
                EntityCreateData.builder()
                        .entityName(PERSON.getName())
                        .attribute(SimpleAttributeData.builder()
                                .name(PERSON_VAT.getName())
                                .value("random_vat")
                                .build())
                        .build()),
                Arguments.argumentSet("null for required value", RequiredConstraintViolationException.class,
                        EntityCreateData.builder()
                        .entityName(PERSON.getName())
                        .attribute(SimpleAttributeData.builder()
                                .name(PERSON_NAME.getName())
                                .value(null)
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(PERSON_VAT.getName())
                                .value("random_vat")
                                .build())
                        .build()),
                Arguments.argumentSet("duplicate unique attribute", UniqueConstraintViolationException.class,
                EntityCreateData.builder()
                        .entityName(PERSON.getName())
                        .attribute(SimpleAttributeData.builder()
                                .name(PERSON_NAME.getName())
                                .value("random_name")
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(PERSON_VAT.getName())
                                .value("vat_1") // vat of alice
                                .build())
                        .build()),
                Arguments.argumentSet("CompositeAttributeData instead of SimpleAttributeData", IllegalInputDataException.class,
                        EntityCreateData.builder()
                        .entityName(PERSON.getName())
                        .attribute(CompositeAttributeData.builder()
                                .name(PERSON_NAME.getName()) // no attributes
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(PERSON_VAT.getName())
                                .value("random_vat")
                                .build())
                        .build()),
                Arguments.argumentSet("Extra CompositeAttributeData attribute", IllegalInputDataException.class,
                        EntityCreateData.builder()
                        .entityName(PERSON.getName())
                        .attribute(SimpleAttributeData.builder()
                                .name(PERSON_NAME.getName())
                                .value("random_name")
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(PERSON_VAT.getName())
                                .value("random_vat")
                                .build())
                        .attribute(CompositeAttributeData.builder()
                                .name(AttributeName.of("invalid_attribute")) // no sub-attributes
                                .build())
                        .build()),
                Arguments.argumentSet("Value of invalid type", IllegalInputDataException.class,
                        EntityCreateData.builder()
                        .entityName(INVOICE.getName())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_NUMBER.getName())
                                .value("random_number")
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_AMOUNT.getName())
                                .value(BigDecimal.valueOf(25.0))
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_IS_PAID.getName())
                                .value("invalid_boolean") // String instead of boolean
                                .build())
                        .relation(XToOneRelationData.builder()
                                .name(INVOICE_CUSTOMER.getSourceEndPoint().getName())
                                .ref(ALICE_ID)
                                .build())
                        .build()),
                // TODO: ACC-2051: provide audit_metadata/readonly attribute
                Arguments.argumentSet("Missing required relation", RequiredConstraintViolationException.class,
                        EntityCreateData.builder()
                        .entityName(INVOICE.getName())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_NUMBER.getName())
                                .value("random_number")
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_AMOUNT.getName())
                                .value(BigDecimal.valueOf(25.0))
                                .build())
                        .build()), // customer is required
                Arguments.argumentSet("Non-existing relation", IllegalInputDataException.class,
                        EntityCreateData.builder()
                        .entityName(INVOICE.getName())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_NUMBER.getName())
                                .value("random_number")
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_AMOUNT.getName())
                                .value(BigDecimal.valueOf(25.0))
                                .build())
                        .relation(XToOneRelationData.builder()
                                .name(INVOICE_CUSTOMER.getSourceEndPoint().getName())
                                .ref(ALICE_ID)
                                .build())
                        .relation(XToManyRelationData.builder()
                                .name(INVOICE_CUSTOMER.getTargetEndPoint().getName()) // person -> invoices
                                .ref(INVOICE2_ID)
                                .build())
                        .build()),
                Arguments.argumentSet("Non-existing target in owning to-one relation", EntityIdNotFoundException.class,
                        EntityCreateData.builder()
                        .entityName(INVOICE.getName())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_NUMBER.getName())
                                .value("random_number")
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_AMOUNT.getName())
                                .value(BigDecimal.valueOf(25.0))
                                .build())
                        .relation(XToOneRelationData.builder()
                                .name(INVOICE_CUSTOMER.getSourceEndPoint().getName())
                                .ref(ALICE_ID)
                                .build())
                        .relation(XToOneRelationData.builder()
                                .name(INVOICE_PREVIOUS.getSourceEndPoint().getName())
                                .ref(ALICE_ID) // Should be id of invoice
                                .build())
                        .build()),
                Arguments.argumentSet("Non-existing target in non-owning to-one relation", EntityIdNotFoundException.class,
                        EntityCreateData.builder()
                        .entityName(INVOICE.getName())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_NUMBER.getName())
                                .value("random_number")
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_AMOUNT.getName())
                                .value(BigDecimal.valueOf(25.0))
                                .build())
                        .relation(XToOneRelationData.builder()
                                .name(INVOICE_CUSTOMER.getSourceEndPoint().getName())
                                .ref(ALICE_ID)
                                .build())
                        .relation(XToOneRelationData.builder()
                                .name(INVOICE_PREVIOUS.getTargetEndPoint().getName())
                                .ref(ALICE_ID) // Should be id of invoice
                                .build())
                        .build()),
                Arguments.argumentSet("Non-existing target in to-many relation", EntityIdNotFoundException.class,
                        EntityCreateData.builder()
                        .entityName(INVOICE.getName())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_NUMBER.getName())
                                .value("random_number")
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_AMOUNT.getName())
                                .value(BigDecimal.valueOf(25.0))
                                .build())
                        .relation(XToOneRelationData.builder()
                                .name(INVOICE_CUSTOMER.getSourceEndPoint().getName())
                                .ref(ALICE_ID)
                                .build())
                        .relation(XToManyRelationData.builder()
                                .name(INVOICE_PRODUCTS.getSourceEndPoint().getName())
                                .ref(PRODUCT3_ID)
                                .ref(ALICE_ID) // should be id of product
                                .build())
                        .build()),
                Arguments.argumentSet("XToManyRelationData for to-one relation", IllegalInputDataException.class,
                        EntityCreateData.builder()
                        .entityName(INVOICE.getName())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_NUMBER.getName())
                                .value("random_number")
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_AMOUNT.getName())
                                .value(BigDecimal.valueOf(25.0))
                                .build())
                        .relation(XToOneRelationData.builder()
                                .name(INVOICE_CUSTOMER.getSourceEndPoint().getName())
                                .ref(ALICE_ID)
                                .build())
                        .relation(XToManyRelationData.builder() // should be XToOneRelationData
                                .name(INVOICE_PREVIOUS.getSourceEndPoint().getName())
                                .ref(INVOICE2_ID)
                                .build())
                        .build()),
                Arguments.argumentSet("XToOneRelationData for to-many relation", IllegalInputDataException.class,
                        EntityCreateData.builder()
                        .entityName(INVOICE.getName())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_NUMBER.getName())
                                .value("random_number")
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_AMOUNT.getName())
                                .value(BigDecimal.valueOf(25.0))
                                .build())
                        .relation(XToOneRelationData.builder()
                                .name(INVOICE_CUSTOMER.getSourceEndPoint().getName())
                                .ref(ALICE_ID)
                                .build())
                        .relation(XToOneRelationData.builder() // should be XToManyRelationData
                                .name(INVOICE_PRODUCTS.getSourceEndPoint().getName())
                                .ref(PRODUCT3_ID)
                                .build())
                        .build()),
                Arguments.argumentSet("Duplicate value in one-to-one relation", QueryEngineException.class, /* TODO: specific exception for unique constraint violation */
                        EntityCreateData.builder()
                        .entityName(INVOICE.getName())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_NUMBER.getName())
                                .value("random_number")
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_AMOUNT.getName())
                                .value(BigDecimal.valueOf(25.0))
                                .build())
                        .relation(XToOneRelationData.builder()
                                .name(INVOICE_CUSTOMER.getSourceEndPoint().getName())
                                .ref(ALICE_ID)
                                .build())
                        .relation(XToOneRelationData.builder()
                                .name(INVOICE_PREVIOUS.getSourceEndPoint().getName())
                                .ref(INVOICE1_ID) // is already linked with INVOICE2_ID
                                .build())
                        .build()),
                Arguments.argumentSet("Duplicate relation provided", IllegalInputDataException.class,
                        EntityCreateData.builder()
                        .entityName(INVOICE.getName())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_NUMBER.getName())
                                .value("random_number")
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_AMOUNT.getName())
                                .value(BigDecimal.valueOf(25.0))
                                .build())
                        .relation(XToOneRelationData.builder()
                                .name(INVOICE_CUSTOMER.getSourceEndPoint().getName())
                                .ref(ALICE_ID)
                                .build())
                        .relation(XToOneRelationData.builder()
                                .name(INVOICE_CUSTOMER.getSourceEndPoint().getName())
                                .ref(BOB_ID)
                                .build())
                        .build())
        );
    }

    @ParameterizedTest
    @MethodSource("invalidCreateData")
    void createEntityInvalidData(Class<? extends Throwable> exceptionType, EntityCreateData data) {
        assertThrows(exceptionType, () -> queryEngine.create(APPLICATION, data, TRUE_EXPRESSION, createEventConsumer));
        assertNothingChanged();
    }

    static Stream<EntityData> validUpdateData() {
        return Stream.of(
                // Valid person
                EntityData.builder()
                        .name(PERSON.getName())
                        .id(BOB_ID)
                        .attribute(SimpleAttributeData.builder()
                                .name(PERSON_NAME.getName())
                                .value("random_name")
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(PERSON_VAT.getName())
                                .value("random_vat")
                                .build())
                        .build(),
                // All attributes provided
                EntityData.builder()
                        .name(INVOICE.getName())
                        .id(INVOICE1_ID)
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_NUMBER.getName())
                                .value("new_number")
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_AMOUNT.getName())
                                .value(BigDecimal.valueOf(25.0))
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_RECEIVED.getName())
                                .value(LocalDate.parse("2025-01-01"))
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_PAY_BEFORE.getName())
                                .value(LocalDate.parse("2025-02-01"))
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_PAY_TIMESTAMP.getName())
                                .value(Instant.parse("2025-01-22T22:22:22Z"))
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_IS_PAID.getName())
                                .value(true)
                                .build())
                        .attribute(CompositeAttributeData.builder()
                                .name(INVOICE_CONTENT.getName())
                                .attribute(SimpleAttributeData.builder()
                                        .name(INVOICE_CONTENT.getId().getName())
                                        .value("new_id") // id comes from object storage
                                        .build())
                                .attribute(SimpleAttributeData.builder()
                                        .name(INVOICE_CONTENT.getFilename().getName())
                                        .value("new_filename")
                                        .build())
                                .attribute(SimpleAttributeData.builder()
                                        .name(INVOICE_CONTENT.getMimetype().getName())
                                        .value("new_mimetype")
                                        .build())
                                .attribute(SimpleAttributeData.builder()
                                        .name(INVOICE_CONTENT.getLength().getName())
                                        .value(100L)
                                        .build())
                                .build())
                        // audit_metadata not provided (readonly)
                        .build(),
                // Only one attribute provided
                EntityData.builder()
                        .name(INVOICE.getName())
                        .id(INVOICE1_ID)
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_AMOUNT.getName())
                                .value(BigDecimal.valueOf(25.0))
                                .build())
                        .build(),
                // Null for non-required attribute
                EntityData.builder()
                        .name(INVOICE.getName())
                        .id(INVOICE1_ID)
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_IS_PAID.getName())
                                .value(null)
                                .build())
                        .build(),
                // Update inside CompositeAttributeData
                EntityData.builder()
                        .name(INVOICE.getName())
                        .id(INVOICE1_ID)
                        .attribute(CompositeAttributeData.builder()
                                .name(INVOICE_CONTENT.getName())
                                .attribute(SimpleAttributeData.builder()
                                        .name(INVOICE_CONTENT.getFilename().getName())
                                        .value("new_filename")
                                        .build())
                                .build())
                        .build(),
                // Empty attributes in EntityData
                EntityData.builder()
                        .name(PERSON.getName())
                        .id(BOB_ID)
                        .build(),
                // Empty attributes in CompositeAttributeData
                EntityData.builder()
                        .name(INVOICE.getName())
                        .id(INVOICE1_ID)
                        .attribute(CompositeAttributeData.builder()
                                .name(INVOICE_CONTENT.getName())
                                .build())
                        .build()
        );
    }

    @ParameterizedTest
    @MethodSource("validUpdateData")
    void updateEntityValidData(EntityData data) {
        var old = queryEngine.findById(APPLICATION, data.getIdentity().toRequest(), TRUE_EXPRESSION).orElseThrow();
        var updateResult = queryEngine.update(APPLICATION, data, TRUE_EXPRESSION, updateEventConsumer);
        var updated = queryEngine.findById(APPLICATION, data.getIdentity().toRequest(), TRUE_EXPRESSION).orElseThrow();

        assertEntityDataEquals(updateResult.getOriginal(), old);
        assertEntityDataEquals(updateResult.getUpdated(), updated);
    }

    static Stream<Arguments> invalidUpdateData() {
        return Stream.of(
                Arguments.argumentSet("Invalid entity name", EntityDefinitionNotFoundException.class,
                        EntityData.builder()
                        .name(EntityName.of("invalid_entity"))
                        .id(BOB_ID)
                        .attribute(SimpleAttributeData.builder()
                                .name(PERSON_NAME.getName())
                                .value("random_name")
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(PERSON_VAT.getName())
                                .value("random_vat")
                                .build())
                        .build()),
                Arguments.argumentSet("Invalid attribute name", IllegalInputDataException.class,
                        EntityData.builder()
                        .name(PERSON.getName())
                        .id(BOB_ID)
                        .attribute(SimpleAttributeData.builder()
                                .name(AttributeName.of("invalid_attribute"))
                                .value("value")
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(PERSON_VAT.getName())
                                .value("random_vat")
                                .build())
                        .build()),
                Arguments.argumentSet("Unknown primary key provided", EntityIdNotFoundException.class,
                        EntityData.builder()
                        .name(PERSON.getName())
                        .id(EntityId.of(UUID_GENERATOR.generate()))
                        .attribute(SimpleAttributeData.builder()
                                .name(PERSON_NAME.getName())
                                .value("random_name")
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(PERSON_VAT.getName())
                                .value("random_vat")
                                .build())
                        .build()),
                Arguments.argumentSet("Primary key provided as attribute", IllegalInputDataException.class,
                        EntityData.builder()
                        .id(BOB_ID)
                        .name(PERSON.getName())
                        .attribute(SimpleAttributeData.builder()
                                .name(PERSON.getPrimaryKey().getName())
                                .value(BOB_ID.getValue())
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(PERSON_NAME.getName())
                                .value("random_name")
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(PERSON_VAT.getName())
                                .value("random_vat")
                                .build())
                        .build()),
                Arguments.argumentSet("Null for required attribute", RequiredConstraintViolationException.class,
                        EntityData.builder()
                        .id(BOB_ID)
                        .name(PERSON.getName())
                        .attribute(SimpleAttributeData.builder()
                                .name(PERSON_NAME.getName())
                                .value(null)
                                .build())
                        .build()),
                Arguments.argumentSet("Duplicate unique attribute", UniqueConstraintViolationException.class,
                        EntityData.builder()
                        .name(PERSON.getName())
                        .id(BOB_ID)
                        .attribute(SimpleAttributeData.builder()
                                .name(PERSON_VAT.getName())
                                .value("vat_1") // vat of alice
                                .build())
                        .build()),
                Arguments.argumentSet("CompositeAttributeData instead of SimpleAttributeData", IllegalInputDataException.class,
                        EntityData.builder()
                        .name(PERSON.getName())
                        .id(BOB_ID)
                        .attribute(CompositeAttributeData.builder()
                                .name(PERSON_NAME.getName()) // no attributes
                                .build())
                        .build()
                ),
                Arguments.argumentSet("Extra CompositeAttributeData Attribute", IllegalInputDataException.class,
                        EntityData.builder()
                        .name(PERSON.getName())
                        .id(BOB_ID)
                        .attribute(CompositeAttributeData.builder()
                                .name(AttributeName.of("invalid_attribute")) // no sub-attributes
                                .build())
                        .build()),
                Arguments.argumentSet("Value of invalid type", IllegalInputDataException.class,
                        EntityData.builder()
                        .name(INVOICE.getName())
                        .id(INVOICE1_ID)
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_IS_PAID.getName())
                                .value("invalid_boolean") // String instead of boolean
                                .build())
                        .build())
                // TODO: ACC-2051: provide audit_metadata/readonly attribute
        );
    }

    @ParameterizedTest
    @MethodSource("invalidUpdateData")
    void updateEntityInvalidData(Class<? extends Throwable> exceptionType, EntityData data) {
        assertThrows(exceptionType, () -> queryEngine.update(APPLICATION, data, TRUE_EXPRESSION, updateEventConsumer));
        assertNothingChanged();
    }

    @Test
    void updateEntityInvalidVersion() {
        var existingEntity = queryEngine.findById(APPLICATION, EntityRequest.forEntity(INVOICE.getName(), INVOICE2_ID), TRUE_EXPRESSION)
                .orElseThrow();

        assertThrows(UnsatisfiedVersionException.class, () -> queryEngine.update(APPLICATION, EntityData.builder()
                .name(INVOICE.getName())
                .id(INVOICE2_ID)
                // This does not match the version set during construction
                .version(Version.exactly("5"))
                .attribute(new SimpleAttributeData<>(INVOICE_AMOUNT.getName(), 5.3))
                .build(), TRUE_EXPRESSION, updateEventConsumer)
        );

        var newEntity = queryEngine.findById(APPLICATION, EntityRequest.forEntity(INVOICE.getName(), INVOICE2_ID), TRUE_EXPRESSION)
                .orElseThrow();

        assertEntityDataEquals(existingEntity, newEntity);
    }

    @Test
    void updateEntityValidVersion() {
        var existingEntity = queryEngine.findById(APPLICATION, EntityRequest.forEntity(INVOICE.getName(), INVOICE2_ID), TRUE_EXPRESSION)
                .orElseThrow();

        var newValue = "NEW VALUE";
        var updateResult = queryEngine.update(APPLICATION, EntityData.builder()
                .name(INVOICE.getName())
                .id(INVOICE2_ID)
                .version(existingEntity.getIdentity().getVersion())
                .attribute(new SimpleAttributeData<>(INVOICE_NUMBER.getName(), newValue))
                .build(), TRUE_EXPRESSION, updateEventConsumer);

        var newEntity = queryEngine.findById(APPLICATION, EntityRequest.forEntity(INVOICE.getName(), INVOICE2_ID), TRUE_EXPRESSION)
                .orElseThrow();

        assertEntityDataEquals(existingEntity, updateResult.getOriginal());
        assertEntityDataEquals(newEntity, updateResult.getUpdated());

        var newAttributeData = newEntity.getAttributeByName(INVOICE_NUMBER.getName()).orElseThrow();

        assertEquals(newValue, ((SimpleAttributeData<String>)newAttributeData).getValue());
        assertNotEquals(existingEntity.getIdentity().getVersion(), newEntity.getIdentity().getVersion());
    }

    @Test
    void updateVersionedEntityMultipleTimes() {
        var existingEntity = queryEngine.findById(APPLICATION, EntityRequest.forEntity(INVOICE.getName(), INVOICE2_ID), TRUE_EXPRESSION)
                .orElseThrow();
        var newValue = "NEW VALUE";
        var identity = existingEntity.getIdentity();
        List<Version> versions = new ArrayList<>();
        versions.add(identity.getVersion());

        // This should usually kick the update enough times
        // that we have wrapped our version at least once
        for(int i = 0; i < 25; i++) {
            var updateResult = queryEngine.update(APPLICATION, EntityData.builder()
                    .name(INVOICE.getName())
                    .id(INVOICE2_ID)
                    .version(identity.getVersion())
                    .attribute(new SimpleAttributeData<>(INVOICE_NUMBER.getName(), newValue+i))
                    .build(), TRUE_EXPRESSION, updateEventConsumer);

            identity = updateResult.getUpdated().getIdentity();
            versions.add(identity.getVersion());
        }

        var newEntity = queryEngine.findById(APPLICATION, EntityRequest.forEntity(INVOICE.getName(), INVOICE2_ID), TRUE_EXPRESSION)
                .orElseThrow();
        var newAttributeData = newEntity.getAttributeByName(INVOICE_NUMBER.getName()).orElseThrow();

        assertEquals("NEW VALUE24", ((SimpleAttributeData<String>)newAttributeData).getValue());

        // This relies on implementation details, but checks that we have certainly had a wraparound
        var versionList = versions.stream()
                .map(ExactlyVersion.class::cast)
                .map(ExactlyVersion::getVersion)
                .mapToLong(v -> Long.parseLong(v, Character.MAX_RADIX))
                .toArray();
        var isIncreasing = true;
        for(int i = 1; i < versionList.length; i++) {
            if(versionList[i] < versionList[i-1]) {
                isIncreasing = false;
                break;
            }
        }
        assertFalse(isIncreasing, "Versions should wrap around in this test");
    }

    @ParameterizedTest
    @CsvSource({
            // Both original and new value are less than the maximum -> allowed
            "50,30,true",
            // Original is more than the maximum -> denied
            "200,30,false",
            // New is more than the maximum -> denied
            "50,200,false",
            // New and original are both more than the maximum -> denied
            "200,210,false",
    })
    void updateEntityPermissionCheck(int originalValue, int newValue, boolean allowed) {
        var entityData = EntityCreateData.builder()
                .entityName(INVOICE.getName())
                .attribute(new SimpleAttributeData<>(INVOICE_NUMBER.getName(), "abc-123"))
                .attribute(new SimpleAttributeData<>(INVOICE_AMOUNT.getName(), BigDecimal.valueOf(originalValue)))
                .relation(XToOneRelationData.builder()
                        .name(INVOICE_CUSTOMER.getSourceEndPoint().getName())
                        .ref(ALICE_ID)
                        .build())
                .build();

        var createdEntity = queryEngine.create(APPLICATION, entityData, TRUE_EXPRESSION, createEventConsumer);


        var updatedData = new EntityData(createdEntity.getIdentity(), List.of(
                new SimpleAttributeData<>(INVOICE_AMOUNT.getName(), BigDecimal.valueOf(newValue))
        ));

        var permissionCheck = Comparison.less(
                SymbolicReference.parse("entity.amount"),
                Scalar.of(100)
        );


        if(allowed) {
            queryEngine.update(APPLICATION, updatedData, permissionCheck, updateEventConsumer);
            // Check that changed
            assertThat(queryEngine.findById(APPLICATION, EntityRequest.forEntity(createdEntity.getName(), createdEntity.getId()), TRUE_EXPRESSION))
                    .hasValueSatisfying(newData -> {
                        assertThat(newData.getAttributeByName(INVOICE_AMOUNT.getName())).hasValueSatisfying(amountData -> {
                            assertThat(amountData).isInstanceOfSatisfying(SimpleAttributeData.class, simpleAttributeData -> {
                                assertThat(simpleAttributeData.getValue()).isEqualTo(BigDecimal.valueOf(newValue));
                            });
                        });
                    });
        } else {
            assertThrows(PermissionDeniedException.class, () -> queryEngine.update(APPLICATION, updatedData, permissionCheck, updateEventConsumer));
            // Check that unchanged
            assertThat(queryEngine.findById(APPLICATION, EntityRequest.forEntity(createdEntity.getName(), createdEntity.getId()), TRUE_EXPRESSION))
                    .hasValueSatisfying(newData -> {
                        assertThat(newData.getAttributeByName(INVOICE_AMOUNT.getName())).hasValueSatisfying(amountData -> {
                            assertThat(amountData).isInstanceOfSatisfying(SimpleAttributeData.class, simpleAttributeData -> {
                                assertThat(simpleAttributeData.getValue()).isEqualTo(BigDecimal.valueOf(originalValue));
                            });
                        });
                    });
        }
    }

    static Stream<Arguments> validDeleteData() {
        return Stream.of(
                Arguments.of(PERSON, JOHN_ID),
                Arguments.of(INVOICE, INVOICE2_ID),
                Arguments.of(PRODUCT, PRODUCT3_ID),
                Arguments.of(PRODUCT, PRODUCT1_ID), // PRODUCT1_ID is present in join-table of relation invoices, this is automatically deleted
                Arguments.of(INVOICE, INVOICE1_ID) // INVOICE1_ID is still present in join-table of relation products, this is automatically deleted
        );
    }

    @ParameterizedTest
    @MethodSource("validDeleteData")
    void deleteEntityValidId(Entity entity, EntityId id) {
        var originalData = queryEngine.findById(APPLICATION, EntityRequest.forEntity(entity.getName(), id), TRUE_EXPRESSION)
                .orElseThrow();
        var deletedData = queryEngine.delete(APPLICATION, EntityRequest.forEntity(entity.getName(), id), TRUE_EXPRESSION, deleteEventConsumer);
        var maybeData = queryEngine.findById(APPLICATION, EntityRequest.forEntity(entity.getName(), id), TRUE_EXPRESSION);

        assertTrue(deletedData.isPresent());
        assertTrue(maybeData.isEmpty());

        assertEntityDataEquals(deletedData.get(), originalData);
    }

    @Test
    void deleteEntityNonExistingId() {
        assertThrows(EntityIdNotFoundException.class, () -> queryEngine.delete(APPLICATION,
                EntityRequest.forEntity(INVOICE.getName(), EntityId.of(UUID.randomUUID())), TRUE_EXPRESSION, deleteEventConsumer));

        assertNothingChanged();
    }

    static Stream<Arguments> invalidDeleteData() {
        return Stream.of(
                Arguments.argumentSet("present in required relation", PERSON, ALICE_ID, EntityLinkedByRequiredRelationException.class) // ALICE_ID is present in required relation customer
        );
    }

    @ParameterizedTest
    @MethodSource("invalidDeleteData")
    void deleteEntityInvalidId(Entity entity, EntityId id, Class<? extends Throwable> exceptionType) {
        assertThrows(exceptionType,
                () -> queryEngine.delete(APPLICATION, EntityRequest.forEntity(entity.getName(), id), TRUE_EXPRESSION, deleteEventConsumer));
        assertNothingChanged();
    }

    @Test
    void deleteEntityInvalidVersion() {
        var existingEntity = queryEngine.findById(APPLICATION, EntityRequest.forEntity(INVOICE.getName(), INVOICE2_ID), TRUE_EXPRESSION)
                .orElseThrow();

        assertThrows(UnsatisfiedVersionException.class, () -> queryEngine.delete(
                APPLICATION,
                EntityRequest.forEntity(INVOICE.getName(), INVOICE2_ID)
                        // This does not match the version specified during entity setup
                        .withVersionConstraint(Version.exactly("5")),
                TRUE_EXPRESSION,
                deleteEventConsumer
        ));

        var keptEntity = queryEngine.findById(APPLICATION, EntityRequest.forEntity(INVOICE.getName(), INVOICE2_ID), TRUE_EXPRESSION)
                .orElseThrow();

        assertEntityDataEquals(existingEntity, keptEntity);
    }

    @Test
    void deleteEntityValidVersion() {
        var existingEntity = queryEngine.findById(APPLICATION, EntityRequest.forEntity(INVOICE.getName(), INVOICE2_ID), TRUE_EXPRESSION)
                .orElseThrow();

        var removedData = queryEngine.delete(APPLICATION, existingEntity.getIdentity().toRequest(), TRUE_EXPRESSION, deleteEventConsumer);

        assertTrue(removedData.isPresent());
        assertEntityDataEquals(existingEntity, removedData.get());

        var missingEntity = queryEngine.findById(APPLICATION, EntityRequest.forEntity(INVOICE.getName(), INVOICE2_ID), TRUE_EXPRESSION);
        assertTrue(missingEntity.isEmpty());
    }

    @ParameterizedTest
    @CsvSource({
            "100,false",
            "200,true"
    })
    void deleteEntityPermissionCheck(int maxAmount, boolean allowed) {
        var entityData = EntityCreateData.builder()
                .entityName(INVOICE.getName())
                .attribute(new SimpleAttributeData<>(INVOICE_NUMBER.getName(), "abc-123"))
                .attribute(new SimpleAttributeData<>(INVOICE_AMOUNT.getName(), BigDecimal.valueOf(150)))
                .relation(XToOneRelationData.builder()
                        .name(INVOICE_CUSTOMER.getSourceEndPoint().getName())
                        .ref(ALICE_ID)
                        .build())
                .build();

        var createdEntity = queryEngine.create(APPLICATION, entityData, TRUE_EXPRESSION, createEventConsumer);
        var createdId = createdEntity.getIdentity().toRequest();

        var permissionCheck = Comparison.less(
                SymbolicReference.parse("entity.amount"),
                Scalar.of(maxAmount)
        );

        if(allowed) {
            queryEngine.delete(APPLICATION, createdId, permissionCheck, deleteEventConsumer);
            assertThat(queryEngine.findById(APPLICATION, createdId, TRUE_EXPRESSION)).isEmpty();
        } else {
            assertThrows(PermissionDeniedException.class, () -> queryEngine.delete(APPLICATION, createdId, permissionCheck, deleteEventConsumer));
            assertThat(queryEngine.findById(APPLICATION, createdId, TRUE_EXPRESSION)).isPresent();
        }
    }

    static Stream<Arguments> validSetRelationData() {
        return Stream.of(
                // Owning one-to-one
                Arguments.argumentSet("one-to-one", INVOICE1_ID, INVOICE_PREVIOUS, INVOICE2_ID),
                // Non-owning one-to-one
                Arguments.argumentSet("one-to-one (target)", INVOICE2_ID, INVOICE_PREVIOUS.inverse(), INVOICE1_ID),
                // Many-to-one
                Arguments.argumentSet("many-to-one", INVOICE1_ID, INVOICE_CUSTOMER, JOHN_ID /* originally ALICE_ID */),
                // previous_invoice of INVOICE2_ID already contains INVOICE1_ID,
                // so next_invoice of INVOICE1_ID contains INVOICE2_ID. This is visible on the relation, so it's allowed to overwrite it
                Arguments.of(INVOICE1_ID, INVOICE_PREVIOUS.inverse(), INVOICE1_ID)
        );
    }

    @ParameterizedTest
    @MethodSource("validSetRelationData")
    void setRelationValidData(EntityId id, Relation relation, EntityId targetId) {
        var relationRequest = RelationRequest.forRelation(
                relation.getSourceEndPoint().getEntity(),
                id,
                relation.getSourceEndPoint().getName()
        );
        queryEngine.setLink(APPLICATION, relationRequest, targetId, TRUE_EXPRESSION, linkEventConsumer);

        assertTrue(queryEngine.isLinked(APPLICATION, relationRequest, targetId, TRUE_EXPRESSION));
    }

    static Stream<Arguments> invalidSetRelationData() {
        var nonExisting = EntityId.of(new UUID(0, 0));
        return Stream.of(
                Arguments.argumentSet("non-existing source in owning -to-one relation", nonExisting, INVOICE_CUSTOMER, ALICE_ID, new EntityIdNotFoundException(INVOICE.getName(), nonExisting)),
                Arguments.argumentSet("non-existing source in non-owning -to-one relation", nonExisting, INVOICE_PREVIOUS.inverse(), INVOICE1_ID, new EntityIdNotFoundException(INVOICE.getName(), nonExisting)),
                Arguments.argumentSet("non-existing target in owning -to-one relation", INVOICE1_ID, INVOICE_CUSTOMER, nonExisting, new RelationTargetNotFoundException(EntityIdentity.forEntity(PERSON.getName(), nonExisting), RelationIdentity.forRelation(INVOICE.getName(), INVOICE1_ID, INVOICE_CUSTOMER.getSourceEndPoint().getName()))),
                Arguments.argumentSet("non-existing target in non-owning -to-one relation", INVOICE2_ID, INVOICE_PREVIOUS.inverse(), nonExisting, new RelationTargetNotFoundException(EntityIdentity.forEntity(INVOICE.getName(), nonExisting), RelationIdentity.forRelation(INVOICE.getName(), INVOICE2_ID, INVOICE_PREVIOUS.getTargetEndPoint().getName()))),
                Arguments.argumentSet("duplicate value for owning one-to-one relation", INVOICE3_ID, INVOICE_PREVIOUS,
                        INVOICE1_ID, new BlindRelationOverwriteException(
                                RelationIdentity.forRelation(INVOICE.getName(), INVOICE3_ID, INVOICE_PREVIOUS.getSourceEndPoint().getName()),
                                EntityIdentity.forEntity(INVOICE.getName(), INVOICE1_ID),
                                EntityIdentity.forEntity(INVOICE.getName(), INVOICE2_ID)
                        )), // previous_invoice of INVOICE2_ID already contains INVOICE1_ID,
                Arguments.argumentSet("duplicate value for non-owning one-to-one relation", INVOICE3_ID, INVOICE_PREVIOUS.inverse(),
                        INVOICE2_ID, new BlindRelationOverwriteException(
                                RelationIdentity.forRelation(INVOICE.getName(), INVOICE3_ID, INVOICE_PREVIOUS.getTargetEndPoint().getName()),
                                EntityIdentity.forEntity(INVOICE.getName(), INVOICE2_ID),
                                EntityIdentity.forEntity(INVOICE.getName(), INVOICE1_ID)
                        )), // next_invoice of INVOICE1_ID already contains INVOICE2_ID
                Arguments.argumentSet("-to-many relation", INVOICE1_ID, INVOICE_PRODUCTS, PRODUCT3_ID, new IllegalInputDataException("Relation 'products' is not a one-to-one or many-to-one relation"))
        );
    }

    @ParameterizedTest
    @MethodSource("invalidSetRelationData")
    void setRelationInvalidData(EntityId id, Relation relation, EntityId targetId, Throwable exception) {
        var thrown = assertThrows(exception.getClass(), () -> queryEngine.setLink(
                APPLICATION,
                RelationRequest.forRelation(
                        relation.getSourceEndPoint().getEntity(),
                        id,
                        relation.getSourceEndPoint().getName()
                ),
                targetId,
                TRUE_EXPRESSION, linkEventConsumer
        ));
        assertEquals(exception.getMessage(), thrown.getMessage());
        assertNothingChanged();
    }

    @ParameterizedTest
    @CsvSource({
            // Both original and new value are less than the maximum -> allowed
            "50,30,true",
            // Original is more than the maximum -> denied
            "200,30,false",
            // New is more than the maximum -> denied
            "50,200,false",
            // New and original are both more than the maximum -> denied
            "200,210,false",
    })
    void setRelationPermissionCheck(int originalValue, int newValue, boolean allowed) {
        var originalEntity = queryEngine.create(
                APPLICATION,
                EntityCreateData.builder()
                        .entityName(INVOICE.getName())
                        .attribute(new SimpleAttributeData<>(INVOICE_NUMBER.getName(), "abc-123"))
                        .attribute(new SimpleAttributeData<>(INVOICE_AMOUNT.getName(), BigDecimal.valueOf(originalValue)))
                        .relation(XToOneRelationData.builder()
                                .name(INVOICE_CUSTOMER.getSourceEndPoint().getName())
                                .ref(ALICE_ID)
                                .build())
                        .build(),
                TRUE_EXPRESSION,
                createEventConsumer
        );

        var newEntity = queryEngine.create(
                APPLICATION,
                EntityCreateData.builder()
                        .entityName(INVOICE.getName())
                        .attribute(new SimpleAttributeData<>(INVOICE_NUMBER.getName(), "abc-124"))
                        .attribute(new SimpleAttributeData<>(INVOICE_AMOUNT.getName(), BigDecimal.valueOf(newValue)))
                        .relation(XToOneRelationData.builder()
                                .name(INVOICE_CUSTOMER.getSourceEndPoint().getName())
                                .ref(ALICE_ID)
                                .build())
                        .build(),
                TRUE_EXPRESSION,
                createEventConsumer
        );

        var subject = queryEngine.create(
                APPLICATION,
                EntityCreateData.builder()
                        .entityName(INVOICE.getName())
                        .attribute(new SimpleAttributeData<>(INVOICE_NUMBER.getName(), "abc-125"))
                        .attribute(new SimpleAttributeData<>(INVOICE_AMOUNT.getName(), BigDecimal.valueOf(0)))
                        .relation(XToOneRelationData.builder()
                                .name(INVOICE_CUSTOMER.getSourceEndPoint().getName())
                                .ref(ALICE_ID)
                                .build())
                        .relation(XToOneRelationData.builder()
                                .name(INVOICE_PREVIOUS.getSourceEndPoint().getName())
                                .ref(originalEntity.getId())
                                .build()
                        )
                        .build(),
                TRUE_EXPRESSION,
                createEventConsumer
        );


        var permissionCheck = Comparison.less(
                SymbolicReference.parse("entity.previous_invoice.amount"),
                Scalar.of(100)
        );

        var relationRequest = RelationRequest.forRelation(
                INVOICE_PREVIOUS.getSourceEndPoint().getEntity(),
                subject.getId(),
                INVOICE_PREVIOUS.getSourceEndPoint().getName()
        );

        if(allowed) {
            queryEngine.setLink(
                    APPLICATION,
                    relationRequest,
                    newEntity.getId(),
                    permissionCheck, linkEventConsumer
            );
            assertThat(queryEngine.findTarget(APPLICATION, relationRequest, TRUE_EXPRESSION))
                    .map(EntityIdAndVersion::entityId)
                    .hasValue(newEntity.getId());
        } else {
            assertThrows(PermissionDeniedException.class, () -> {
                queryEngine.setLink(
                        APPLICATION,
                        relationRequest,
                        newEntity.getId(),
                        permissionCheck, linkEventConsumer
                );
            });
            assertThat(queryEngine.findTarget(APPLICATION, relationRequest, TRUE_EXPRESSION))
                    .map(EntityIdAndVersion::entityId)
                    .hasValue(originalEntity.getId());
        }
    }

    static Stream<Arguments> validUnsetRelationData() {
        return Stream.of(
                Arguments.argumentSet("non-empty owning one-to-one relation", INVOICE2_ID, INVOICE_PREVIOUS),
                Arguments.argumentSet("empty owning one-to-one relation", INVOICE1_ID, INVOICE_PREVIOUS),
                Arguments.argumentSet("non-empty, non-owning one-to-one relation", INVOICE1_ID, INVOICE_PREVIOUS.inverse()),
                Arguments.argumentSet("empty non-owning one-to-one relation", INVOICE2_ID, INVOICE_PREVIOUS.inverse()),
                Arguments.argumentSet("non-empty many-to-many relation", INVOICE1_ID, INVOICE_PRODUCTS),
                Arguments.argumentSet("empty one-to-many relation", JOHN_ID, INVOICE_CUSTOMER.inverse())
        );
    }

    @ParameterizedTest
    @MethodSource("validUnsetRelationData")
    void unsetRelationValidData(EntityId id, Relation relation) {
        var relationRequest = RelationRequest.forRelation(
                relation.getSourceEndPoint().getEntity(),
                id,
                relation.getSourceEndPoint().getName()
        );
        queryEngine.unsetLink(
                APPLICATION,
                relationRequest,
                TRUE_EXPRESSION, unlinkEventConsumer
        );

        if (relation instanceof OneToManyRelation || relation instanceof ManyToManyRelation) {
            if (relation.getTargetEndPoint().getName() != null) {
                ThunkExpression<Boolean> expression;
                // entity.<targetEndpointName>.id = sourceId
                if (relation instanceof OneToManyRelation) {
                    expression = Comparison.areEqual(
                            SymbolicReference.of(ENTITY_VAR,
                                    SymbolicReference.path(relation.getTargetEndPoint().getName().getValue()),
                                    SymbolicReference.path(
                                            APPLICATION.getRelationSourceEntity(relation).getPrimaryKey().getName()
                                                    .getValue())),
                            Scalar.of(id.getValue())
                    );
                } else {
                    expression = Comparison.areEqual(
                            SymbolicReference.of(ENTITY_VAR,
                                    SymbolicReference.path(relation.getTargetEndPoint().getName().getValue()),
                                    SymbolicReference.pathVar("x"),
                                    SymbolicReference.path(
                                            APPLICATION.getRelationSourceEntity(relation).getPrimaryKey().getName()
                                                    .getValue())),
                            Scalar.of(id.getValue())
                    );
                }
                var slice = queryEngine.findAll(APPLICATION, APPLICATION.getRelationTargetEntity(relation), expression,
                        null, DEFAULT_PAGE_DATA, List.of());
                assertTrue(slice.getEntities().isEmpty());
            } else {
                // TODO: How do we validate this?
                throw new AssertionError("Unidirectional relations not supported");
            }
        } else {
            var maybeRelationData = queryEngine.findTarget(APPLICATION, relationRequest, TRUE_EXPRESSION);
            assertTrue(maybeRelationData.isEmpty());
        }
    }

    static Stream<Arguments> invalidUnsetRelationData() {
        return Stream.of(
                Arguments.argumentSet("non-existing source id of an owning to-one relation", ALICE_ID, INVOICE_PREVIOUS, EntityIdNotFoundException.class),
                Arguments.argumentSet("non-existing source id of non-owning to-one relation", ALICE_ID, INVOICE_PREVIOUS.inverse(), EntityIdNotFoundException.class),
                Arguments.argumentSet("non-existing source id of a to-many relation", ALICE_ID, INVOICE_PRODUCTS, EntityIdNotFoundException.class),
                Arguments.argumentSet("required to-one relation", INVOICE1_ID, INVOICE_CUSTOMER, RequiredConstraintViolationException.class),
                Arguments.argumentSet("inverse required one-to-* relation", ALICE_ID, INVOICE_CUSTOMER.inverse(), EntityLinkedByRequiredRelationException.class)
        );
    }

    @ParameterizedTest
    @MethodSource("invalidUnsetRelationData")
    void unsetRelationInvalidData(EntityId id, Relation relation, Class<? extends Throwable> exceptionType) {
        assertThrows(exceptionType, () -> queryEngine.unsetLink(
                APPLICATION,
                RelationRequest.forRelation(
                        relation.getSourceEndPoint().getEntity(),
                        id,
                        relation.getSourceEndPoint().getName()
                ),
                TRUE_EXPRESSION, unlinkEventConsumer
        ));
        assertNothingChanged();
    }

    @ParameterizedTest
    @CsvSource({
            "50,true",
            "200,false",
    })
    void unsetRelationPermissionCheck(int value, boolean allowed) {
        var originalEntity = queryEngine.create(
                APPLICATION,
                EntityCreateData.builder()
                        .entityName(INVOICE.getName())
                        .attribute(new SimpleAttributeData<>(INVOICE_NUMBER.getName(), "abc-123"))
                        .attribute(new SimpleAttributeData<>(INVOICE_AMOUNT.getName(), BigDecimal.valueOf(0)))
                        .relation(XToOneRelationData.builder()
                                .name(INVOICE_CUSTOMER.getSourceEndPoint().getName())
                                .ref(ALICE_ID)
                                .build())
                        .build(),
                TRUE_EXPRESSION,
                createEventConsumer
        );

        var subject = queryEngine.create(
                APPLICATION,
                EntityCreateData.builder()
                        .entityName(INVOICE.getName())
                        .attribute(new SimpleAttributeData<>(INVOICE_NUMBER.getName(), "abc-125"))
                        .attribute(new SimpleAttributeData<>(INVOICE_AMOUNT.getName(), BigDecimal.valueOf(value)))
                        .relation(XToOneRelationData.builder()
                                .name(INVOICE_CUSTOMER.getSourceEndPoint().getName())
                                .ref(ALICE_ID)
                                .build())
                        .relation(XToOneRelationData.builder()
                                .name(INVOICE_PREVIOUS.getSourceEndPoint().getName())
                                .ref(originalEntity.getId())
                                .build()
                        )
                        .build(),
                TRUE_EXPRESSION,
                createEventConsumer
        );


        var permissionCheck = Comparison.less(
                SymbolicReference.parse("entity.amount"),
                Scalar.of(100)
        );

        var relationRequest = RelationRequest.forRelation(
                INVOICE_PREVIOUS.getSourceEndPoint().getEntity(),
                subject.getId(),
                INVOICE_PREVIOUS.getSourceEndPoint().getName()
        );

        if(allowed) {
            queryEngine.unsetLink(
                    APPLICATION,
                    relationRequest,
                    permissionCheck, unlinkEventConsumer
            );
            assertThat(queryEngine.findTarget(APPLICATION, relationRequest, TRUE_EXPRESSION))
                    .isEmpty();
        } else {
            assertThrows(PermissionDeniedException.class, () -> {
                queryEngine.unsetLink(
                        APPLICATION,
                        relationRequest,
                        permissionCheck, unlinkEventConsumer
                );
            });
            assertThat(queryEngine.findTarget(APPLICATION, relationRequest, TRUE_EXPRESSION))
                    .map(EntityIdAndVersion::entityId)
                    .hasValue(originalEntity.getId());
        }
    }

    static Stream<Arguments> validAddRelationData() {
        return Stream.of(
                Arguments.argumentSet("one-to-many: new values", BOB_ID, PERSON_ADDRESSES, Set.of(ADDRESS1_ID, ADDRESS2_ID)),
                Arguments.argumentSet("many-to-many: new values", INVOICE2_ID, INVOICE_PRODUCTS, Set.of(PRODUCT1_ID, PRODUCT3_ID)),
                Arguments.argumentSet("one-to-many: already linked values", BOB_ID, INVOICE_CUSTOMER.inverse(), Set.of(INVOICE2_ID)),
                Arguments.argumentSet("many-to-many: already linked values", INVOICE1_ID, INVOICE_PRODUCTS, Set.of(PRODUCT2_ID)),
                Arguments.argumentSet("one-to-many: empty list", BOB_ID, INVOICE_CUSTOMER.inverse(), Set.of()),
                Arguments.argumentSet("many-to-many: empty list", INVOICE2_ID, INVOICE_PRODUCTS, Set.of())
        );
    }

    @ParameterizedTest
    @MethodSource("validAddRelationData")
    void addRelationValidData(EntityId id, Relation relation, Set<EntityId> targetIds) {
        var relationRequest = RelationRequest.forRelation(
                relation.getSourceEndPoint().getEntity(),
                id,
                relation.getSourceEndPoint().getName()
        );
        queryEngine.addLinks(
                APPLICATION,
                relationRequest,
                targetIds,
                TRUE_EXPRESSION, linkEventConsumer
        );
        for (var ref : targetIds) {
            assertTrue(queryEngine.isLinked(APPLICATION, relationRequest, ref, TRUE_EXPRESSION));
        }
    }

    static Stream<Arguments> invalidAddRelationData() {
        return Stream.of(
                Arguments.argumentSet("one-to-many: non-existing source ref", INVOICE1_ID, INVOICE_CUSTOMER.inverse(), Set.of(INVOICE2_ID), EntityIdNotFoundException.class),
                Arguments.argumentSet("one-to-many: non-existing target ref", BOB_ID, INVOICE_CUSTOMER.inverse(), Set.of(ALICE_ID /* should be an invoice */), EntityIdNotFoundException.class),
                Arguments.argumentSet("one-to-many: value already linked with another source", BOB_ID, INVOICE_CUSTOMER.inverse(), Set.of(INVOICE1_ID),
                        BlindRelationOverwriteException.class),
                Arguments.argumentSet("many-to-many: non-existing source ref", ALICE_ID /* not an invoice */, INVOICE_PRODUCTS, Set.of(PRODUCT1_ID, PRODUCT3_ID), EntityIdNotFoundException.class),
                Arguments.argumentSet("many-to-many: non-existing target ref", INVOICE1_ID, INVOICE_PRODUCTS, Set.of(ALICE_ID /* not a product */, PRODUCT3_ID), EntityIdNotFoundException.class),
                Arguments.argumentSet("*-to-one relation", INVOICE1_ID, INVOICE_PREVIOUS, Set.of(INVOICE2_ID), IllegalInputDataException.class)
        );
    }

    @ParameterizedTest
    @MethodSource("invalidAddRelationData")
    void addRelationInvalidData(EntityId id, Relation relation, Set<EntityId> targetIds, Class<? extends Throwable> exceptionType) {
        assertThrows(exceptionType, () -> queryEngine.addLinks(
                APPLICATION,
                RelationRequest.forRelation(
                        relation.getSourceEndPoint().getEntity(),
                        id,
                        relation.getSourceEndPoint().getName()
                ),
                targetIds,
                TRUE_EXPRESSION, linkEventConsumer
        ));
        assertNothingChanged();
    }

    @ParameterizedTest
    @CsvSource({
            // Both original and new value are less than the maximum -> allowed
            "50,30,true",
            // Original is more than the maximum -> denied
            "200,30,false",
            // Original is less than the maximum -> allowed
            "50,200,true",
            // New and original are both more than the maximum -> denied
            "200,210,false",
    })
    void addRelationPermissionCheck(int originalValue, int newValue, boolean allowed) {
        var originalEntity = queryEngine.create(
                APPLICATION,
                EntityCreateData.builder()
                        .entityName(INVOICE.getName())
                        .attribute(new SimpleAttributeData<>(INVOICE_NUMBER.getName(), "abc-123"))
                        .attribute(new SimpleAttributeData<>(INVOICE_AMOUNT.getName(), BigDecimal.valueOf(originalValue)))
                        .relation(XToOneRelationData.builder()
                                .name(INVOICE_CUSTOMER.getSourceEndPoint().getName())
                                .ref(ALICE_ID)
                                .build())
                        .build(),
                TRUE_EXPRESSION,
                createEventConsumer
        );

        var newEntity = queryEngine.create(
                APPLICATION,
                EntityCreateData.builder()
                        .entityName(INVOICE.getName())
                        .attribute(new SimpleAttributeData<>(INVOICE_NUMBER.getName(), "abc-124"))
                        .attribute(new SimpleAttributeData<>(INVOICE_AMOUNT.getName(), BigDecimal.valueOf(newValue)))
                        .relation(XToOneRelationData.builder()
                                .name(INVOICE_CUSTOMER.getSourceEndPoint().getName())
                                .ref(ALICE_ID)
                                .build())
                        .build(),
                TRUE_EXPRESSION,
                createEventConsumer
        );

        var subject = queryEngine.create(
                APPLICATION,
                EntityCreateData.builder()
                        .entityName(PRODUCT.getName())
                        .attribute(new SimpleAttributeData<>(PRODUCT_CODE.getName(), "P001"))
                        .relation(XToManyRelationData.builder()
                                .name(INVOICE_PRODUCTS.getTargetEndPoint().getName())
                                .ref(originalEntity.getId())
                                .build()
                        )
                        .build(),
                TRUE_EXPRESSION,
                createEventConsumer
        );


        // entity.invoices[_].amount <= 100 to express that there is at least one invoice with amount <= 100
        // It is not possible to express an 'all' in ThunkExpressions, since 'every' is not allowed in opa.
        // This means that the permission check after adding items will always succeed,
        // when it succeeded before adding items.
        var permissionCheck = Comparison.lessOrEquals(
                SymbolicReference.of(
                        Variable.named("entity"),
                        SymbolicReference.path("invoices"),
                        SymbolicReference.pathVar("_any_"),
                        SymbolicReference.path("amount")
                ),
                Scalar.of(100)
        );

        var subjectRelationRequest = RelationRequest.forRelation(
                INVOICE_PRODUCTS.inverse().getSourceEndPoint().getEntity(),
                subject.getId(),
                INVOICE_PRODUCTS.inverse().getSourceEndPoint().getName()
        );
        var code = assertThatCode(() -> {
                    queryEngine.addLinks(
                            APPLICATION,
                            subjectRelationRequest,
                            Set.of(newEntity.getId()),
                            permissionCheck, linkEventConsumer
                    );
                }
        );

        if(allowed) {
            code.doesNotThrowAnyException();
        } else {
            code.isInstanceOf(PermissionDeniedException.class);
        }
        assertThat(queryEngine.isLinked(
                APPLICATION,
                subjectRelationRequest,
                newEntity.getId(),
                TRUE_EXPRESSION
        )).isEqualTo(allowed);
    }

    static Stream<Arguments> invalidRemoveRelationData() {
        return Stream.of(
                Arguments.argumentSet("non-existing source ref", ALICE_ID /* not an invoice */, INVOICE_PRODUCTS, Set.of(PRODUCT1_ID, PRODUCT3_ID), EntityIdNotFoundException.class),
                Arguments.argumentSet("non-existing target ref", INVOICE1_ID, INVOICE_PRODUCTS, Set.of(ALICE_ID /*  not a product */, PRODUCT3_ID), RelationLinkNotFoundException.class),
                Arguments.argumentSet("invalid target value", INVOICE1_ID, INVOICE_PRODUCTS, Set.of(PRODUCT1_ID, PRODUCT3_ID /* not linked with INVOICE1_ID */),
                        RelationLinkNotFoundException.class),
                Arguments.argumentSet("inverse of one-to-many required", ALICE_ID, INVOICE_CUSTOMER.inverse(), Set.of(INVOICE1_ID), EntityLinkedByRequiredRelationException.class),
                Arguments.argumentSet("to-one relation", INVOICE2_ID, INVOICE_PREVIOUS, Set.of(INVOICE1_ID), IllegalInputDataException.class)
        );
    }

    @ParameterizedTest
    @MethodSource("invalidRemoveRelationData")
    void removeRelationInvalidData(EntityId id, Relation relation, Set<EntityId> targetIds, Class<? extends Throwable> exceptionType) {
        assertThrows(exceptionType, () -> queryEngine.removeLinks(
                APPLICATION,
                RelationRequest.forRelation(
                        relation.getSourceEndPoint().getEntity(),
                        id,
                        relation.getSourceEndPoint().getName()
                ),
                targetIds,
                TRUE_EXPRESSION, unlinkEventConsumer
        ));
        assertNothingChanged();
    }

    @Test
    void removeRelationValidData() {
        var relationRequest = RelationRequest.forRelation(
                INVOICE_PRODUCTS.getSourceEndPoint().getEntity(),
                INVOICE1_ID,
                INVOICE_PRODUCTS.getSourceEndPoint().getName()
        );
        queryEngine.removeLinks(
                APPLICATION,
                relationRequest,
                Set.of(PRODUCT1_ID),
                TRUE_EXPRESSION, unlinkEventConsumer
        );
        assertFalse(queryEngine.isLinked(APPLICATION, relationRequest, PRODUCT1_ID, TRUE_EXPRESSION));
    }

    @ParameterizedTest
    @CsvSource({
            "50,true",
            "200,false"
    })
    void removeRelationPermissionCheck(int value, boolean allowed) {
        var subject = queryEngine.create(
                APPLICATION,
                EntityCreateData.builder()
                        .entityName(INVOICE.getName())
                        .attribute(new SimpleAttributeData<>(INVOICE_NUMBER.getName(), "abc-123"))
                        .attribute(new SimpleAttributeData<>(INVOICE_AMOUNT.getName(), BigDecimal.valueOf(value)))
                        .relation(XToOneRelationData.builder()
                                .name(INVOICE_CUSTOMER.getSourceEndPoint().getName())
                                .ref(ALICE_ID)
                                .build())
                        .relation(XToManyRelationData.builder()
                                .name(INVOICE_PRODUCTS.getSourceEndPoint().getName())
                                .ref(PRODUCT1_ID)
                                .ref(PRODUCT2_ID)
                                .build()
                        )
                        .build(),
                TRUE_EXPRESSION,
                createEventConsumer
        );

        var permissionCheck = Comparison.less(
                SymbolicReference.parse("entity.amount"),
                Scalar.of(100)
        );

        var relationRequest = RelationRequest.forRelation(
                INVOICE_PRODUCTS.getSourceEndPoint().getEntity(),
                subject.getId(),
                INVOICE_PRODUCTS.getSourceEndPoint().getName()
        );
        var code = assertThatCode(() -> {
            queryEngine.removeLinks(
                    APPLICATION,
                    relationRequest,
                    Set.of(PRODUCT1_ID),
                    permissionCheck, unlinkEventConsumer
            );
        });

        if(allowed) {
            code.doesNotThrowAnyException();
        } else {
            code.isInstanceOf(PermissionDeniedException.class);
        }
        assertThat(queryEngine.isLinked(APPLICATION, relationRequest, PRODUCT1_ID, TRUE_EXPRESSION)).isEqualTo(!allowed);
    }

    @Test
    void testSorting() {
        // Ascending by invoice number
        var slice = queryEngine.findAll(APPLICATION, INVOICE, Scalar.of(true), new SortData(List.of(
                new SortData.FieldSort(Direction.ASC, SortableName.of("invoice_num"))
        )), DEFAULT_PAGE_DATA, List.of());
        assertEquals(INVOICE1_ID, slice.getEntities().get(0).getId());
        assertEquals(INVOICE2_ID, slice.getEntities().get(1).getId());
        assertEquals(INVOICE3_ID, slice.getEntities().get(2).getId());

        // Descending by invoice number
        slice = queryEngine.findAll(APPLICATION, INVOICE, Scalar.of(true), new SortData(List.of(
                new SortData.FieldSort(Direction.DESC, SortableName.of("invoice_num"))
        )), DEFAULT_PAGE_DATA, List.of());
        assertEquals(INVOICE3_ID, slice.getEntities().get(0).getId());
        assertEquals(INVOICE2_ID, slice.getEntities().get(1).getId());
        assertEquals(INVOICE1_ID, slice.getEntities().get(2).getId());

        // Ascending by amount
        slice = queryEngine.findAll(APPLICATION, INVOICE, Scalar.of(true), new SortData(List.of(
                new SortData.FieldSort(Direction.ASC, SortableName.of("amount"))
        )), DEFAULT_PAGE_DATA, List.of());
        assertEquals(INVOICE3_ID, slice.getEntities().get(0).getId());
        assertEquals(INVOICE2_ID, slice.getEntities().get(1).getId());
        assertEquals(INVOICE1_ID, slice.getEntities().get(2).getId());

        // Descending by amount
        slice = queryEngine.findAll(APPLICATION, INVOICE, Scalar.of(true), new SortData(List.of(
                new SortData.FieldSort(Direction.DESC, SortableName.of("amount"))
        )), DEFAULT_PAGE_DATA, List.of());
        assertEquals(INVOICE1_ID, slice.getEntities().get(0).getId());
        assertEquals(INVOICE2_ID, slice.getEntities().get(1).getId());
        assertEquals(INVOICE3_ID, slice.getEntities().get(2).getId());
    }

    @Test
    void testSortingByContentLength() {

        //
        // Note: Due to postgresql defaults, null values sort as if larger than any non-null value. This can be adjusted
        //       by including ORDER BY … NULLS { FIRST | LAST } in the query. However, due to paging logic, we should
        //       make sure that switching asc/desc always fully inverts the sequence (otherwise we can't properly go to
        //       the previous page). So the only other option would be to treat null content as file size = 0.
        //

        // Ascending by filesize
        var slice = queryEngine.findAll(APPLICATION, INVOICE, Scalar.of(true), new SortData(List.of(
                new SortData.FieldSort(Direction.ASC, SortableName.of("content_length"))
        )), DEFAULT_PAGE_DATA, List.of());

        assertEquals(INVOICE1_ID, slice.getEntities().get(0).getId());
        assertEquals(INVOICE3_ID, slice.getEntities().get(1).getId());
        assertEquals(INVOICE2_ID, slice.getEntities().get(2).getId()); // <-- invoice with null content is last due to pg defaults

        // Descending by filesize
        slice = queryEngine.findAll(APPLICATION, INVOICE, Scalar.of(true), new SortData(List.of(
                new SortData.FieldSort(Direction.DESC, SortableName.of("content_length"))
        )), DEFAULT_PAGE_DATA, List.of());

        assertEquals(INVOICE2_ID, slice.getEntities().get(0).getId());
        assertEquals(INVOICE3_ID, slice.getEntities().get(1).getId());
        assertEquals(INVOICE1_ID, slice.getEntities().get(2).getId());
    }

    @Test
    void testPaging() {
        // Make a lot of data
        dslContext.truncateTable(PRODUCT.getTable().getValue(), INVOICE_PRODUCTS.getJoinTable().getValue()).execute();
        var inserter = dslContext.insertInto(DSL.table(DSL.name(PRODUCT.getTable().getValue())),
                        DSL.field(DSL.name("id"), UUID.class), DSL.field(DSL.name("code"), String.class), DSL.field(DSL.name("description"), String.class));
        for (int i = 0; i < 10_000; i++) {
            inserter = inserter.values(UUID_GENERATOR.generate(), "code_%04d".formatted(i), "a product");
        }
        inserter.execute();

        Function<EntityData, String> getCode = data -> ((SimpleAttributeData<String>) data
                .getAttributeByName(PRODUCT_CODE.getName()).get()).getValue();

        // Validate limits work
        var firstPage = queryEngine.findAll(APPLICATION, PRODUCT, Scalar.of(true), null, new OffsetData(40, 0), List.of());
        assertEquals(40, firstPage.getEntities().size());
        assertEquals("code_0000", getCode.apply(firstPage.getEntities().getFirst()));
        assertEquals("code_0039", getCode.apply(firstPage.getEntities().getLast()));

        // Validate offsets work
        var fourthPage = queryEngine.findAll(APPLICATION, PRODUCT, Scalar.of(true), null, new OffsetData(20, 60), List.of());
        assertEquals(20, fourthPage.getEntities().size());
        assertEquals("code_0060", getCode.apply(fourthPage.getEntities().getFirst()));
        assertEquals("code_0079", getCode.apply(fourthPage.getEntities().getLast()));

        // Validate page info near the end is correct
        var lastPage = queryEngine.findAll(APPLICATION, PRODUCT, Scalar.of(true), null, new OffsetData(20, 9990), List.of());
        assertEquals(10, lastPage.getEntities().size());
        assertEquals("code_9990", getCode.apply(lastPage.getEntities().getFirst()));
        assertEquals("code_9999", getCode.apply(lastPage.getEntities().getLast()));

        // Validate page info beyond end is empty
        var emptyPage = queryEngine.findAll(APPLICATION, PRODUCT, Scalar.of(true), null, new OffsetData(20, 10_010), List.of());
        assertEquals(0, emptyPage.getEntities().size());
    }

    @Test
    void testReservedSQLKeywords() {
        var createOrder = EntityCreateData.builder()
                .entityName(ORDER.getName())
                .attribute(new SimpleAttributeData<>(ORDER_ORDER.getName(), "TEST"))
                .build();

        queryEngine.create(APPLICATION, createOrder, TRUE_EXPRESSION, createEventConsumer);

        var orders = queryEngine.findAll(APPLICATION, ORDER, Comparison.areEqual(SymbolicReference.parse("entity.order"), Scalar.of("TEST")), null, new OffsetData(40, 0), List.of());
        assertEquals(1, orders.getEntities().size());
        orders = queryEngine.findAll(APPLICATION, ORDER, Comparison.notEqual(SymbolicReference.parse("entity.order"), Scalar.of("TEST")), null, new OffsetData(40, 0), List.of());
        assertEquals(0, orders.getEntities().size());
    }

    static Stream<Arguments> countExpressions() {
        return Stream.of(
                // true
                Arguments.of(Scalar.of(true), 3),
                // false
                Arguments.of(Scalar.of(false), 0),
                // expression that holds for all products
                Arguments.of(SearchComparison.contentGridPrefixSearchMatch(
                        SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("code")),
                        Scalar.of("code_")
                ), 3),
                // expression that holds for none of the products
                Arguments.of(SearchComparison.contentGridPrefixSearchMatch(
                        SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("code")),
                        Scalar.of("code__")
                ), 0),
                // expression that holds for exactly one product
                Arguments.of(SearchComparison.contentGridPrefixSearchMatch(
                        SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("code")),
                        Scalar.of("code_2")
                ), 1),
                // expression over a relation
                Arguments.of(Comparison.areEqual(
                        SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("invoices"), SymbolicReference.pathVar("x"), SymbolicReference.path("number")),
                        Scalar.of("invoice_1")
                ), 2)
        );
    }

    @ParameterizedTest
    @MethodSource("countExpressions")
    void testCounting(ThunkExpression<Boolean> expression, long count) {
        var exact = queryEngine.count(APPLICATION, PRODUCT, expression);
        assertFalse(exact.isEstimated());
        assertEquals(count, exact.count());
    }

}
