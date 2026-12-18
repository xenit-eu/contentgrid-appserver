package com.contentgrid.appserver.application.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.contentgrid.appserver.application.model.Entity.EntityBuilder;
import com.contentgrid.appserver.application.model.attributes.CompositeAttributeImpl;
import com.contentgrid.appserver.application.model.attributes.ContentAttribute;
import com.contentgrid.appserver.application.model.attributes.MultivalueAttribute;
import com.contentgrid.appserver.application.model.attributes.SimpleAttribute;
import com.contentgrid.appserver.application.model.attributes.SimpleAttribute.Type;
import com.contentgrid.appserver.application.model.attributes.UserAttribute;
import com.contentgrid.appserver.application.model.attributes.flags.CreatedDateFlag;
import com.contentgrid.appserver.application.model.attributes.flags.CreatorFlag;
import com.contentgrid.appserver.application.model.attributes.flags.IgnoredFlag;
import com.contentgrid.appserver.application.model.attributes.flags.ModifiedDateFlag;
import com.contentgrid.appserver.application.model.attributes.flags.ModifierFlag;
import com.contentgrid.appserver.application.model.attributes.flags.ReadOnlyFlag;
import com.contentgrid.appserver.application.model.exceptions.AttributeNotFoundException;
import com.contentgrid.appserver.application.model.exceptions.DuplicateElementException;
import com.contentgrid.appserver.application.model.exceptions.EntityDefinitionNotFoundException;
import com.contentgrid.appserver.application.model.exceptions.InvalidEntityLinkException;
import com.contentgrid.appserver.application.model.exceptions.InvalidSearchFilterException;
import com.contentgrid.appserver.application.model.exceptions.RelationNotFoundException;
import com.contentgrid.appserver.application.model.exceptions.SearchFilterNotFoundException;
import com.contentgrid.appserver.application.model.links.LinkIdentity.UnnamedLink;
import com.contentgrid.appserver.application.model.links.PlainEntityLink;
import com.contentgrid.appserver.application.model.links.UriTemplateDefinition.EntityLinkSubstitutionVariables;
import com.contentgrid.appserver.application.model.links.UriTemplateDefinition.SimpleUriTemplateDefinition;
import com.contentgrid.appserver.application.model.relations.ManyToManyRelation;
import com.contentgrid.appserver.application.model.relations.ManyToOneRelation;
import com.contentgrid.appserver.application.model.relations.OneToManyRelation;
import com.contentgrid.appserver.application.model.relations.Relation;
import com.contentgrid.appserver.application.model.relations.Relation.RelationEndPoint;
import com.contentgrid.appserver.application.model.relations.SourceOneToOneRelation;
import com.contentgrid.appserver.application.model.relations.flags.HiddenEndpointFlag;
import com.contentgrid.appserver.application.model.searchfilters.AttributeSearchFilter;
import com.contentgrid.appserver.application.model.searchfilters.AttributeSearchFilter.Operation;
import com.contentgrid.appserver.application.model.searchfilters.FullTextSearchAttributeSearchFilter;
import com.contentgrid.appserver.application.model.searchfilters.flags.SyntheticSearchFilterFlag;
import com.contentgrid.appserver.application.model.settings.ApplicationSettings;
import com.contentgrid.appserver.application.model.settings.database.DatabaseSettings;
import com.contentgrid.appserver.application.model.settings.encryption.ContentEncryptionSettings;
import com.contentgrid.appserver.application.model.values.ApplicationName;
import com.contentgrid.appserver.application.model.values.AttributeName;
import com.contentgrid.appserver.application.model.values.ColumnName;
import com.contentgrid.appserver.application.model.values.EntityName;
import com.contentgrid.appserver.application.model.values.FilterName;
import com.contentgrid.appserver.application.model.values.LinkName;
import com.contentgrid.appserver.application.model.values.PathSegmentName;
import com.contentgrid.appserver.application.model.propertypath.PropertyPath;
import com.contentgrid.appserver.application.model.values.RelationName;
import com.contentgrid.appserver.application.model.values.SchemaName;
import com.contentgrid.appserver.application.model.values.TableName;
import com.contentgrid.hateoas.uritemplate.ParameterizedUriTemplateParser;
import java.net.URI;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.EnumSource.Mode;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class ApplicationTest {

    private static final Supplier<EntityBuilder> INVOICE_BUILDER_FACTORY = () -> Entity.builder()
            .name(EntityName.of("Invoice"))
            .table(TableName.of("invoice"))
            .pathSegment(PathSegmentName.of("invoices"))
            .linkName(LinkName.of("invoices"))
            .attribute(SimpleAttribute.builder().name(AttributeName.of("invoiceNumber"))
                    .column(ColumnName.of("invoice_number")).type(Type.TEXT).build())
            .attribute(SimpleAttribute.builder().name(AttributeName.of("amount")).column(ColumnName.of("amount"))
                    .type(Type.DOUBLE).build())
            .attribute(SimpleAttribute.builder().name(AttributeName.of("isPaid")).column(ColumnName.of("is_paid"))
                    .type(Type.BOOLEAN).build())
            .attribute(ContentAttribute.builder().name(AttributeName.of("content"))
                    .pathSegment(PathSegmentName.of("content"))
                    .linkName(LinkName.of("content"))
                    .idColumn(ColumnName.of("content__id"))
                    .filenameColumn(ColumnName.of("content__filename"))
                    .mimetypeColumn(ColumnName.of("content__mimetype"))
                    .lengthColumn(ColumnName.of("content__length"))
                    .build())
            .searchFilter(AttributeSearchFilter.builder()
                    .operation(Operation.EXACT)
                    .attributePath(PropertyPath.toAttribute(AttributeName.of("invoiceNumber")))
                    .name(FilterName.of("invoiceNumber"))
                    .build())
            ;

    private static final Entity INVOICE = INVOICE_BUILDER_FACTORY.get().build();

    private static final Entity CUSTOMER = Entity.builder()
            .name(EntityName.of("Customer"))
            .table(TableName.of("customer"))
            .pathSegment(PathSegmentName.of("customers"))
            .linkName(LinkName.of("customers"))
            .attribute(SimpleAttribute.builder().name(AttributeName.of("name")).column(ColumnName.of("name"))
                    .description("The name of the customer").type(Type.TEXT).build())
            .attribute(SimpleAttribute.builder().name(AttributeName.of("email")).column(ColumnName.of("email"))
                    .description("The email of the customer").type(Type.TEXT).build())
            .searchFilter(AttributeSearchFilter.builder()
                    .operation(Operation.PREFIX)
                    .attributePath(PropertyPath.toAttribute(AttributeName.of("name")))
                    .name(FilterName.of("name~prefix"))
                    .build())
            .build();

    private static final Relation MANY_TO_ONE = ManyToOneRelation.builder()
            .sourceEndPoint(Relation.RelationEndPoint.builder().name(RelationName.of("customer")).entity(INVOICE.getName())
                    .pathSegment(PathSegmentName.of("customer")).linkName(LinkName.of("customer"))
                    .description("The customer of the invoice").build())
            .targetEndPoint(Relation.RelationEndPoint.builder().name(RelationName.of("invoices")).entity(CUSTOMER.getName())
                    .pathSegment(PathSegmentName.of("invoices")).linkName(LinkName.of("invoices"))
                    .description("The invoices of the customer").build())
            .targetReference(ColumnName.of("customer_id"))
            .build();

    @Test
    void invoiceApplicationTest() {
        var application = Application.builder()
                .name(ApplicationName.of("invoiceApplication"))
                .entity(INVOICE)
                .entity(CUSTOMER)
                .relation(MANY_TO_ONE)
                .build();

        assertEquals(CUSTOMER.getName(),
                application.getRequiredRelationForEntity(INVOICE, RelationName.of("customer")).getTargetEndPoint()
                        .getEntity());
        assertEquals(CUSTOMER.getName(),
                application.getRequiredRelationForEntity(EntityName.of("Customer"), RelationName.of("invoices"))
                        .getSourceEndPoint().getEntity());
        assertEquals(application.getRequiredEntityByName(EntityName.of("Invoice")), application.getEntityByPathSegment(PathSegmentName.of("invoices")).orElseThrow());
        assertEquals(CUSTOMER.getName(), application.getRelationForPath(PathSegmentName.of("invoices"), PathSegmentName.of("customer"))
                .orElseThrow().getTargetEndPoint().getEntity());
    }

    @Test
    void application_duplicateEntityName() {
        var builder = Application.builder()
                .name(ApplicationName.of("duplicateEntityApplication"))
                .entity(INVOICE)
                .entity(Entity.builder()
                        .name(INVOICE.getName())
                        .table(TableName.of("other_table"))
                        .pathSegment(PathSegmentName.of("other-segment"))
                        .linkName(LinkName.of("other-link"))
                        .build());
        assertThrows(DuplicateElementException.class, builder::build);
    }

    @Test
    void application_duplicateTableName() {
        var builder = Application.builder()
                .name(ApplicationName.of("duplicateTableApplication"))
                .entity(INVOICE)
                .entity(Entity.builder()
                        .name(EntityName.of("other-entity"))
                        .table(INVOICE.getTable())
                        .pathSegment(PathSegmentName.of("other-segment"))
                        .linkName(LinkName.of("other-link"))
                        .build());
        assertThrows(DuplicateElementException.class, builder::build);
    }

    @Test
    void application_duplicateTableName_withJoinTable() {
        var builder = Application.builder()
                .name(ApplicationName.of("duplicateTableApplication"))
                .entity(INVOICE)
                .entity(CUSTOMER)
                .relation(ManyToManyRelation.builder()
                        .sourceEndPoint(MANY_TO_ONE.getSourceEndPoint())
                        .targetEndPoint(MANY_TO_ONE.getTargetEndPoint())
                        .joinTable(INVOICE.getTable())
                        .sourceReference(ColumnName.of("source_id"))
                        .targetReference(ColumnName.of("target_id"))
                        .build());
        assertThrows(DuplicateElementException.class, builder::build);
    }

    @Test
    void application_duplicatePathSegment() {
        var builder = Application.builder()
                .name(ApplicationName.of("duplicatePathSegmentApplication"))
                .entity(INVOICE)
                .entity(Entity.builder()
                        .name(EntityName.of("other-entity"))
                        .table(TableName.of("other_table"))
                        .pathSegment(INVOICE.getPathSegment())
                        .linkName(LinkName.of("other-link"))
                        .build());
        assertThrows(DuplicateElementException.class, builder::build);
    }

    @Test
    void application_duplicateLinkName() {
        var builder = Application.builder()
                .name(ApplicationName.of("duplicateLinkNameApplication"))
                .entity(INVOICE)
                .entity(Entity.builder()
                        .name(EntityName.of("other-entity"))
                        .table(TableName.of("other_table"))
                        .pathSegment(PathSegmentName.of("other-segment"))
                        .linkName(INVOICE.getLinkName())
                        .build());
        assertThrows(DuplicateElementException.class, builder::build);
    }

    @Test
    void application_duplicateRelationSource() {
        // relation1.source = relation2.source
        var builder = Application.builder()
                .name(ApplicationName.of("duplicateRelationApplication"))
                .entity(INVOICE)
                .entity(CUSTOMER)
                .relation(MANY_TO_ONE)
                .relation(ManyToManyRelation.builder()
                        .sourceEndPoint(MANY_TO_ONE.getSourceEndPoint())
                        .targetEndPoint(RelationEndPoint.builder()
                                .entity(CUSTOMER.getName())
                                .name(RelationName.of("name_on_target"))
                                .pathSegment(PathSegmentName.of("segment-on-target"))
                                .linkName(LinkName.of("rel_on_target"))
                                .build())
                        .joinTable(TableName.of("join_table"))
                        .sourceReference(ColumnName.of("ref_on_source"))
                        .targetReference(ColumnName.of("ref_on_target"))
                        .build());
        assertThrows(DuplicateElementException.class, builder::build);
    }

    @Test
    void application_duplicateRelationTarget() {
        // relation1.target = relation2.target
        var builder = Application.builder()
                .name(ApplicationName.of("duplicateRelationApplication"))
                .entity(INVOICE)
                .entity(CUSTOMER)
                .relation(MANY_TO_ONE)
                .relation(SourceOneToOneRelation.builder()
                        .sourceEndPoint(RelationEndPoint.builder()
                                .entity(INVOICE.getName())
                                .name(RelationName.of("name_on_source"))
                                .pathSegment(PathSegmentName.of("segment-on-source"))
                                .linkName(LinkName.of("rel_on_source"))
                                .build())
                        .targetEndPoint(MANY_TO_ONE.getTargetEndPoint())
                        .targetReference(ColumnName.of("ref_on_target"))
                        .build());
        assertThrows(DuplicateElementException.class, builder::build);
    }

    @Test
    void application_duplicateRelationSourceWithTarget() {
        // relation1.source = relation2.target
        var builder = Application.builder()
                .name(ApplicationName.of("duplicateRelationApplication"))
                .entity(INVOICE)
                .entity(CUSTOMER)
                .relation(MANY_TO_ONE)
                .relation(OneToManyRelation.builder()
                        .sourceEndPoint(RelationEndPoint.builder()
                                .entity(CUSTOMER.getName())
                                .name(RelationName.of("name_on_source"))
                                .pathSegment(PathSegmentName.of("segment-on-source"))
                                .linkName(LinkName.of("rel_on_source"))
                                .build())
                        .targetEndPoint(MANY_TO_ONE.getSourceEndPoint())
                        .sourceReference(ColumnName.of("ref_on_source"))
                        .build());
        assertThrows(DuplicateElementException.class, builder::build);
    }

    @Test
    void application_nonExistingSourceEntity() {
        var builder = Application.builder()
                .name(ApplicationName.of("nonExistingEntityApplication"))
                .entity(INVOICE)
                .entity(CUSTOMER)
                .relation(ManyToOneRelation.builder()
                        .sourceEndPoint(RelationEndPoint.builder()
                                .entity(EntityName.of("Non-existing"))
                                .name(RelationName.of("name_on_source"))
                                .pathSegment(PathSegmentName.of("segment-on-source"))
                                .linkName(LinkName.of("rel_on_source"))
                                .build())
                        .targetEndPoint(RelationEndPoint.builder()
                                .entity(INVOICE.getName())
                                .name(RelationName.of("name_on_target"))
                                .pathSegment(PathSegmentName.of("segment-on-target"))
                                .linkName(LinkName.of("rel_on_target"))
                                .build())
                        .targetReference(ColumnName.of("ref_on_source"))
                        .build());
        assertThrows(EntityDefinitionNotFoundException.class, builder::build);
    }

    @Test
    void application_nonExistingTargetEntity() {
        var builder = Application.builder()
                .name(ApplicationName.of("nonExistingEntityApplication"))
                .entity(INVOICE)
                .entity(CUSTOMER)
                .relation(ManyToOneRelation.builder()
                        .sourceEndPoint(RelationEndPoint.builder()
                                .entity(INVOICE.getName())
                                .name(RelationName.of("name_on_source"))
                                .pathSegment(PathSegmentName.of("segment-on-source"))
                                .linkName(LinkName.of("rel_on_source"))
                                .build())
                        .targetEndPoint(RelationEndPoint.builder()
                                .entity(EntityName.of("Non-existing"))
                                .name(RelationName.of("name_on_target"))
                                .pathSegment(PathSegmentName.of("segment-on-target"))
                                .linkName(LinkName.of("rel_on_target"))
                                .build())
                        .targetReference(ColumnName.of("ref_on_source"))
                        .build());
        assertThrows(EntityDefinitionNotFoundException.class, builder::build);
    }

    @Test
    void application_searchFilterWithNonExistentRelation() {
        var entity = Entity.builder()
                .name(EntityName.of("testEntity"))
                .table(TableName.of("test_table"))
                .pathSegment(PathSegmentName.of("test-entities"))
                .linkName(LinkName.of("test-entities"))
                .primaryKey(SimpleAttribute.builder()
                        .name(AttributeName.of("id"))
                        .column(ColumnName.of("id"))
                        .type(Type.UUID)
                        .flag(ReadOnlyFlag.INSTANCE)
                        .build())
                .searchFilter(AttributeSearchFilter.builder()
                        .operation(Operation.EXACT)
                        .name(FilterName.of("nonexistent.name"))
                        .attributePath(PropertyPath.toAttributeUnchecked(RelationName.of("nonexistent"), AttributeName.of("name")))
                        .build())
                .build();

        var applicationBuilder = Application.builder()
                .name(ApplicationName.of("testApp"))
                .entity(entity);

        assertThrows(RelationNotFoundException.class, applicationBuilder::build);
    }

    @Test
    void application_searchFilterWithNonExistentAttribute() {
        var sourceEntity = Entity.builder()
                .name(EntityName.of("sourceEntity"))
                .table(TableName.of("source_table"))
                .pathSegment(PathSegmentName.of("source-entities"))
                .linkName(LinkName.of("source-entities"))
                .primaryKey(SimpleAttribute.builder()
                        .name(AttributeName.of("id"))
                        .column(ColumnName.of("id"))
                        .type(Type.UUID)
                        .flag(ReadOnlyFlag.INSTANCE)
                        .build())
                .searchFilter(AttributeSearchFilter.builder()
                        .operation(Operation.EXACT)
                        .name(FilterName.of("target.nonexistent"))
                        .attributePath(PropertyPath.toAttributeUnchecked(RelationName.of("target"), AttributeName.of("nonexistent")))
                        .build())
                .build();

        var targetEntity = Entity.builder()
                .name(EntityName.of("targetEntity"))
                .table(TableName.of("target_table"))
                .pathSegment(PathSegmentName.of("target-entities"))
                .linkName(LinkName.of("target-entities"))
                .primaryKey(SimpleAttribute.builder()
                        .name(AttributeName.of("id"))
                        .column(ColumnName.of("id"))
                        .type(Type.UUID)
                        .flag(ReadOnlyFlag.INSTANCE)
                        .build())
                .attribute(SimpleAttribute.builder()
                        .name(AttributeName.of("name"))
                        .column(ColumnName.of("name"))
                        .type(Type.TEXT)
                        .build())
                .build();

        var relation = ManyToOneRelation.builder()
                .sourceEndPoint(RelationEndPoint.builder()
                        .entity(sourceEntity.getName())
                        .name(RelationName.of("target"))
                        .pathSegment(PathSegmentName.of("target"))
                        .linkName(LinkName.of("target"))
                        .build())
                .targetEndPoint(RelationEndPoint.builder()
                        .entity(targetEntity.getName())
                        .name(RelationName.of("sources"))
                        .pathSegment(PathSegmentName.of("sources"))
                        .linkName(LinkName.of("sources"))
                        .build())
                .targetReference(ColumnName.of("target_id"))
                .build();

        var applicationBuilder = Application.builder()
                .name(ApplicationName.of("testApp"))
                .entity(sourceEntity)
                .entity(targetEntity)
                .relation(relation);

        assertThrows(AttributeNotFoundException.class, applicationBuilder::build);
    }

    @ParameterizedTest
    @EnumSource(value = Type.class, mode = Mode.EXCLUDE, names = "TEXT")
    void application_prefixSearchFilterInvalidAttributeType(Type type) {
        var entity = Entity.builder()
                .name(EntityName.of("test"))
                .table(TableName.of("test"))
                .pathSegment(PathSegmentName.of("test"))
                .linkName(LinkName.of("test"))
                .attribute(SimpleAttribute.builder()
                        .name(AttributeName.of("test"))
                        .column(ColumnName.of("test"))
                        .type(type)
                        .build()
                )
                .searchFilter(
                        AttributeSearchFilter.builder()
                                .operation(Operation.PREFIX)
                                .name(FilterName.of("filter~prefix"))
                                .attributePath(PropertyPath.toAttribute(AttributeName.of("test")))
                                .build()
                )
                .build();

        assertThrows(InvalidSearchFilterException.class, () -> {
            Application.builder()
                    .name(ApplicationName.of("test-app"))
                    .entity(entity)
                    .build();
        });
    }

    @Test
    void application_containsSearchFilterOnMultivalueAttribute() {
        var entity = Entity.builder()
                .name(EntityName.of("test"))
                .table(TableName.of("test"))
                .pathSegment(PathSegmentName.of("test"))
                .linkName(LinkName.of("test"))
                .attribute(MultivalueAttribute.builder()
                        .name(AttributeName.of("tags"))
                        .column(ColumnName.of("tags"))
                        .itemType(Type.TEXT)
                        .build()
                )
                .searchFilter(AttributeSearchFilter.builder()
                        .operation(Operation.CONTAINS)
                        .name(FilterName.of("tags"))
                        .attributePath(PropertyPath.toAttribute(AttributeName.of("tags")))
                        .build())
                .build();

        var application = Application.builder()
                .name(ApplicationName.of("test-app"))
                .entity(entity)
                .build();

        assertNotNull(application.getRequiredEntityByName(EntityName.of("test")));
    }

    @ParameterizedTest
    @EnumSource(value = Operation.class, mode = Mode.EXCLUDE, names = "CONTAINS")
    void application_otherSearchFiltersOnMultivalueAttribute(Operation operation) {
        var entity = Entity.builder()
                .name(EntityName.of("test"))
                .table(TableName.of("test"))
                .pathSegment(PathSegmentName.of("test"))
                .linkName(LinkName.of("test"))
                .attribute(MultivalueAttribute.builder()
                        .name(AttributeName.of("tags"))
                        .column(ColumnName.of("tags"))
                        .itemType(Type.TEXT)
                        .build()
                )
                .searchFilter(AttributeSearchFilter.builder()
                        .operation(operation)
                        .name(FilterName.of("tags"))
                        .attributePath(PropertyPath.toAttribute(AttributeName.of("tags")))
                        .build())
                .build();

        assertThrows(InvalidSearchFilterException.class, () -> {
            Application.builder()
                    .name(ApplicationName.of("test-app"))
                    .entity(entity)
                    .build();
        });
    }

    @Test
    void application_containsSearchFilterOnScalarAttribute() {
        var entity = Entity.builder()
                .name(EntityName.of("test"))
                .table(TableName.of("test"))
                .pathSegment(PathSegmentName.of("test"))
                .linkName(LinkName.of("test"))
                .attribute(SimpleAttribute.builder()
                        .name(AttributeName.of("name"))
                        .column(ColumnName.of("name"))
                        .type(Type.TEXT)
                        .build()
                )
                .searchFilter(AttributeSearchFilter.builder()
                        .operation(Operation.CONTAINS)
                        .name(FilterName.of("name"))
                        .attributePath(PropertyPath.toAttribute(AttributeName.of("name")))
                        .build())
                .build();

        assertThrows(InvalidSearchFilterException.class, () -> {
            Application.builder()
                    .name(ApplicationName.of("test-app"))
                    .entity(entity)
                    .build();
        });
    }

    @Test
    void application_fullTextSearchFilterOnMultivalueAttribute() {
        var entity = Entity.builder()
                .name(EntityName.of("test"))
                .table(TableName.of("test"))
                .pathSegment(PathSegmentName.of("test"))
                .linkName(LinkName.of("test"))
                .attribute(MultivalueAttribute.builder()
                        .name(AttributeName.of("tags"))
                        .column(ColumnName.of("tags"))
                        .itemType(Type.TEXT)
                        .build()
                )
                .searchFilter(FullTextSearchAttributeSearchFilter.builder()
                        .name(FilterName.of("tags~fts"))
                        .attributePath(PropertyPath.toAttribute(AttributeName.of("tags")))
                        .locale(Locale.ENGLISH)
                        .build())
                .build();

        assertThrows(InvalidSearchFilterException.class, () -> {
            Application.builder()
                    .name(ApplicationName.of("test-app"))
                    .entity(entity)
                    .build();
        });
    }

    @ParameterizedTest
    @EnumSource(value = Type.class, mode = Mode.EXCLUDE, names = "TEXT")
    void application_fullTextSearchFilterInvalidAttributeType(Type type) {
        var entity = Entity.builder()
                .name(EntityName.of("test"))
                .table(TableName.of("test"))
                .pathSegment(PathSegmentName.of("test"))
                .linkName(LinkName.of("test"))
                .attribute(SimpleAttribute.builder()
                        .name(AttributeName.of("test"))
                        .column(ColumnName.of("test"))
                        .type(type)
                        .build()
                )
                .searchFilter(FullTextSearchAttributeSearchFilter.builder()
                        .name(FilterName.of("filter~fts"))
                        .attributePath(PropertyPath.toAttribute(AttributeName.of("test")))
                        .locale(Locale.ENGLISH)
                        .build())
                .build();

        assertThrows(InvalidSearchFilterException.class, () -> {
            Application.builder()
                    .name(ApplicationName.of("test-app"))
                    .entity(entity)
                    .build();
        });
    }

    @Test
    void application_fullTextSearchFilterOnText() {
        var entity = Entity.builder()
                .name(EntityName.of("test"))
                .table(TableName.of("test"))
                .pathSegment(PathSegmentName.of("test"))
                .linkName(LinkName.of("test"))
                .attribute(SimpleAttribute.builder()
                        .name(AttributeName.of("test"))
                        .column(ColumnName.of("test"))
                        .type(Type.TEXT)
                        .build()
                )
                .searchFilter(FullTextSearchAttributeSearchFilter.builder()
                        .name(FilterName.of("filter~fts"))
                        .attributePath(PropertyPath.toAttribute(AttributeName.of("test")))
                        .locale(Locale.ENGLISH)
                        .build())
                .build();

        var application = Application.builder()
                .name(ApplicationName.of("test-app"))
                .entity(entity)
                .build();

        assertNotNull(application.getRequiredEntityByName(EntityName.of("test")));
    }

    static Stream<Arguments> application_orderedSearchFilterInvalidAttributeType() {
        // Every type that is not orderable; new types are automatically included
        var types = EnumSet.complementOf(EnumSet.of(Type.LONG, Type.DOUBLE, Type.DATE, Type.DATETIME)).stream();
        var operations = List.of(Operation.GREATER_THAN, Operation.GREATER_THAN_OR_EQUAL, Operation.LESS_THAN, Operation.LESS_THAN_OR_EQUAL);
        return types.flatMap(type -> operations.stream().map(operation -> Arguments.of(type, operation)));
    }

    @ParameterizedTest
    @MethodSource
    void application_orderedSearchFilterInvalidAttributeType(Type type, Operation operation) {
        var entity = Entity.builder()
                .name(EntityName.of("test"))
                .table(TableName.of("test"))
                .pathSegment(PathSegmentName.of("test"))
                .linkName(LinkName.of("test"))
                .attribute(SimpleAttribute.builder()
                        .name(AttributeName.of("test"))
                        .column(ColumnName.of("test"))
                        .type(type)
                        .build()
                )
                .searchFilter(AttributeSearchFilter.builder()
                        .operation(operation)
                        .name(FilterName.of("filter~ordered"))
                        .attributePath(PropertyPath.toAttribute(AttributeName.of("test")))
                        .build())
                .build();

        assertThrows(InvalidSearchFilterException.class, () -> {
            Application.builder()
                    .name(ApplicationName.of("test-app"))
                    .entity(entity)
                    .build();
        });
    }

    public static Stream<Arguments> application_searchFilter_ownerPath() {
        return Stream.of(
                Arguments.argumentSet("to nothing", null, null),
                Arguments.argumentSet("to an attribute", PropertyPath.of(AttributeName.of("test")), null),
                Arguments.argumentSet("to a relation", PropertyPath.of(RelationName.of("invoice")), null),
                Arguments.argumentSet("cross-relation to an other entity", PropertyPath.of(RelationName.of("invoice"), AttributeName.of("invoiceNumber")), null),
                Arguments.argumentSet("to non-existing attribute", PropertyPath.of(AttributeName.of("non_existing")), AttributeNotFoundException.class),
                Arguments.argumentSet("to non-existing relation", PropertyPath.of(RelationName.of("non_existing")), RelationNotFoundException.class)
        );
    }

    @ParameterizedTest
    @MethodSource
    void application_searchFilter_ownerPath(PropertyPath ownerPath, Class<Throwable> exception) {
        var entity = Entity.builder()
                .name(EntityName.of("test"))
                .table(TableName.of("test"))
                .pathSegment(PathSegmentName.of("test"))
                .linkName(LinkName.of("test"))
                .attribute(SimpleAttribute.builder()
                        .name(AttributeName.of("test"))
                        .column(ColumnName.of("test"))
                        .type(Type.TEXT)
                        .build()
                )
                .searchFilter(AttributeSearchFilter.builder()
                        .operation(Operation.EXACT)
                        .name(FilterName.of("test~eq"))
                        .attributePath(PropertyPath.toAttribute(AttributeName.of("test")))
                        .ownerPath(ownerPath)
                        .build())
                .build();

        var relation = SourceOneToOneRelation.builder()
                .sourceEndPoint(RelationEndPoint.builder()
                        .name(RelationName.of("invoice"))
                        .pathSegment(PathSegmentName.of("invoice"))
                        .linkName(LinkName.of("invoice"))
                        .entity(entity.getName())
                        .build())
                .targetEndPoint(RelationEndPoint.builder()
                        .name(RelationName.of("test"))
                        .pathSegment(PathSegmentName.of("test"))
                        .linkName(LinkName.of("test"))
                        .entity(INVOICE.getName())
                        .build())
                .targetReference(ColumnName.of("invoice"))
                .build();

        var appBuilder = Application.builder()
                        .name(ApplicationName.of("test-app"))
                        .entity(INVOICE)
                        .entity(entity)
                        .relation(relation);

        var assertion = assertThatCode(appBuilder::build);
        if (exception == null) {
            assertion.doesNotThrowAnyException();
        } else {
            assertion.isInstanceOf(exception);
        }
    }

    private static Entity entityWithOwnedLink(String owner, String template) {
        return Entity.builder()
                .name(EntityName.of("test"))
                .table(TableName.of("test"))
                .pathSegment(PathSegmentName.of("test"))
                .linkName(LinkName.of("test"))
                .attribute(SimpleAttribute.builder()
                        .name(AttributeName.of("vat"))
                        .column(ColumnName.of("vat"))
                        .type(Type.TEXT)
                        .build())
                .attribute(MultivalueAttribute.builder()
                        .name(AttributeName.of("tags"))
                        .column(ColumnName.of("tags"))
                        .itemType(Type.TEXT)
                        .build())
                .attribute(UserAttribute.builder()
                        .name(AttributeName.of("owner"))
                        .idColumn(ColumnName.of("owner__id"))
                        .namespaceColumn(ColumnName.of("owner__ns"))
                        .usernameColumn(ColumnName.of("owner__name"))
                        .flag(ReadOnlyFlag.INSTANCE)
                        .build())
                .attribute(CompositeAttributeImpl.builder()
                        .name(AttributeName.of("auditing"))
                        .attribute(SimpleAttribute.builder()
                                .name(AttributeName.of("created_date"))
                                .column(ColumnName.of("auditing__created_date"))
                                .type(Type.DATETIME)
                                .flag(CreatedDateFlag.INSTANCE)
                                .build())
                        .build())
                .attribute(CompositeAttributeImpl.builder()
                        .name(AttributeName.of("attachments"))
                        .attribute(ContentAttribute.builder()
                                .name(AttributeName.of("hidden_content"))
                                .idColumn(ColumnName.of("attachments__hidden_content__id"))
                                .filenameColumn(ColumnName.of("attachments__hidden_content__filename"))
                                .mimetypeColumn(ColumnName.of("attachments__hidden_content__mimetype"))
                                .lengthColumn(ColumnName.of("attachments__hidden_content__length"))
                                .flag(IgnoredFlag.INSTANCE)
                                .build())
                        .build())
                .attribute(ContentAttribute.builder()
                        .name(AttributeName.of("document"))
                        .pathSegment(PathSegmentName.of("document"))
                        .linkName(LinkName.of("document"))
                        .idColumn(ColumnName.of("document__id"))
                        .filenameColumn(ColumnName.of("document__filename"))
                        .mimetypeColumn(ColumnName.of("document__mimetype"))
                        .lengthColumn(ColumnName.of("document__length"))
                        .build())
                .attribute(ContentAttribute.builder()
                        .name(AttributeName.of("pdf"))
                        .idColumn(ColumnName.of("pdf__id"))
                        .filenameColumn(ColumnName.of("pdf__filename"))
                        .mimetypeColumn(ColumnName.of("pdf__mimetype"))
                        .lengthColumn(ColumnName.of("pdf__length"))
                        .flag(IgnoredFlag.INSTANCE)
                        .build())
                .link(PlainEntityLink.builder()
                        .identity(new UnnamedLink(URI.create("https://example.com/rels/lookup")))
                        .owner(PropertyPath.toAttribute(Arrays.stream(owner.split("\\."))
                                .map(AttributeName::of)
                                .toArray(AttributeName[]::new)))
                        .fallbackTemplate(new SimpleUriTemplateDefinition(
                                new ParameterizedUriTemplateParser<>(EnumSet.allOf(EntityLinkSubstitutionVariables.class))
                                        .parseUnchecked(template)))
                        .build())
                .build();
    }

    @ParameterizedTest
    @ValueSource(strings = {"vat", "tags", "owner", "auditing", "attachments", "document", "pdf",
            "attachments.hidden_content"})
    void application_ownedLinkWithOwnerName(String owner) {
        var entity = entityWithOwnedLink(owner, "https://example.com/lookup/%{owner.name}");

        var application = Application.builder()
                .name(ApplicationName.of("test-app"))
                .entity(entity)
                .build();

        assertThat(application.getRequiredEntityByName(EntityName.of("test")).getLinks()).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"tags", "owner", "auditing", "attachments", "document", "pdf",
            "attachments.hidden_content"})
    void application_ownedLinkWithOwnerValueOnNonSimpleAttribute(String owner) {
        var entity = entityWithOwnedLink(owner, "https://example.com/lookup/%{owner.value}");

        assertThrows(InvalidEntityLinkException.class, () -> {
            Application.builder()
                    .name(ApplicationName.of("test-app"))
                    .entity(entity)
                    .build();
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"vat", "tags", "owner", "auditing", "attachments", "pdf", "attachments.hidden_content"})
    void application_ownedLinkWithOwnerLink(String owner) {
        var entity = entityWithOwnedLink(owner, "https://example.com/lookup?src=%{owner.link}");

        assertThrows(InvalidEntityLinkException.class, () -> {
            Application.builder()
                    .name(ApplicationName.of("test-app"))
                    .entity(entity)
                    .build();
        });
    }

    @Test
    void application_ownedLinkWithOwnerLinkOnExposedContentAttribute() {
        var entity = entityWithOwnedLink("document", "https://example.com/lookup?src=%{owner.link}");

        var application = Application.builder()
                .name(ApplicationName.of("test-app"))
                .entity(entity)
                .build();

        assertThat(application.getRequiredEntityByName(EntityName.of("test")).getLinks()).hasSize(1);
    }

    @Test
    void application_missingSearchFilterForToManyRedirects() {
        var app = Application.builder()
                .name(ApplicationName.of("invoiceApplication"))
                .entity(INVOICE)
                .entity(CUSTOMER)
                .relation(MANY_TO_ONE)
                .build();

        // A filter for the to-many relation is automatically generated
        assertThat(app.getFilterForRelation(MANY_TO_ONE.inverse())).satisfies(filter -> {
            assertThat(app.getEntityByName(EntityName.of("Invoice")).orElseThrow().getSearchFilters()).contains(filter);

            assertThat(filter.getName().getValue()).isEqualTo("__internal_customer");
            assertThat(filter.hasFlag(SyntheticSearchFilterFlag.class)).isTrue();
        });

        // A filter for the to-one relation is not generated
        assertThatThrownBy(() -> app.getFilterForRelation(MANY_TO_ONE))
                .isInstanceOf(SearchFilterNotFoundException.class);
    }

    public static Stream<Arguments> application_syntheticSearchFilter_nameConflict() {
        return Stream.of(
                Arguments.of(List.of(), "__internal_customer"),
                Arguments.of(List.of("__internal_customer"), "__internal_customer_1"),
                Arguments.of(List.of("__internal_customer", "__internal_customer_1"), "__internal_customer_2")
        );
    }

    @ParameterizedTest
    @MethodSource
    void application_syntheticSearchFilter_nameConflict(List<String> filterNames, String generatedFilterName) {
        var searchFilters = filterNames.stream()
                .map(FilterName::of)
                .map(filterName -> AttributeSearchFilter.builder()
                        .name(filterName)
                        .operation(Operation.EXACT)
                        .attribute(INVOICE.getPrimaryKey())
                        .build()
                )
                .toList();
        var app = Application.builder()
                .name(ApplicationName.of("test"))
                .entity(INVOICE_BUILDER_FACTORY.get()
                        .searchFilters(searchFilters)
                        .build()
                )
                .entity(CUSTOMER)
                .relation(MANY_TO_ONE)
                .build();

        // A filter for the to-many relation is automatically generated, and does not conflict with an existing filter
        assertThat(app.getFilterForRelation(MANY_TO_ONE.inverse())).satisfies(filter -> {
            assertThat(filter.getName().getValue()).isEqualTo(generatedFilterName);
        });
    }

    @Test
    void application_preservesInsertionOrder() {
        var builder = Application.builder()
                .name(ApplicationName.of("ApplicationTest"));

        // insert 25 entities and 25 relations
        for (int i = 0; i < 25; i++) {
            builder.entity(Entity.builder()
                    .name(EntityName.of("entity-" + i))
                    .table(TableName.of("entity_" + i))
                    .pathSegment(PathSegmentName.of("entities-" + i))
                    .linkName(LinkName.of("entities " + i))
                    .build());

            var prev = Math.max(0, i - 1);
            builder.relation(SourceOneToOneRelation.builder()
                    .sourceEndPoint(RelationEndPoint.builder()
                            .entity(EntityName.of("entity-" + i))
                            .name(RelationName.of("previous_" + prev))
                            .pathSegment(PathSegmentName.of("previous-" + prev))
                            .linkName(LinkName.of("previous " + prev))
                            .build())
                    .targetEndPoint(RelationEndPoint.builder()
                            .entity(EntityName.of("entity-" + prev))
                            .name(RelationName.of("next_" + i))
                            .pathSegment(PathSegmentName.of("next-" + i))
                            .linkName(LinkName.of("next " + i))
                            .build())
                    .targetReference(ColumnName.of("previous_" + prev))
                    .build());
        }

        var application = builder.build();

        // Assert order of entities preserved
        var count = 0;
        for (var entity : application.getEntities()) {
            assertEquals(EntityName.of("entity-" + count), entity.getName());
            count += 1;
        }

        // Assert order of relations preserved
        count = 0;
        for (var relation : application.getRelations()) {
            assertEquals(EntityName.of("entity-" + count), relation.getSourceEndPoint().getEntity());
            count += 1;
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void application_withContentEncryption(boolean enabled) {
        var application = Application.builder()
                .name(ApplicationName.of("contentEncryptionApplication"))
                .entity(INVOICE)
                .entity(CUSTOMER)
                .relation(MANY_TO_ONE)
                .settings(ApplicationSettings.builder()
                        .contentEncryption(ContentEncryptionSettings.builder()
                                .enabled(enabled)
                                .build())
                        .build())
                .build();

        assertTrue(application.getSettings().getContentEncryption().isPresent());
        var settings = application.getSettings().getContentEncryption().orElseThrow();
        assertEquals(enabled, settings.isEnabled());
    }

    @Test
    void application_databaseSchema() {
        var application = Application.builder()
                .name(ApplicationName.of("databaseSchemaApplication"))
                .entity(INVOICE)
                .entity(CUSTOMER)
                .relation(MANY_TO_ONE)
                .settings(ApplicationSettings.builder()
                        .database(DatabaseSettings.builder()
                                .schema(SchemaName.of("V1"))
                                .build())
                        .build())
                .build();
        assertTrue(application.getSettings().getDatabase().isPresent());
        var settings = application.getSettings().getDatabase().orElseThrow();
        assertEquals(SchemaName.of("V1"), settings.getSchema());
    }

    /**
     * Test if we can create the application we use for integration testing:
     * https://console.contentgrid.com/app-frontend/integration-test-do-not-touch
     */
    @Test
    void application_integration_testing() {

        var customerId = SimpleAttribute.builder().type(Type.UUID).name(AttributeName.of("id"))
                .column(ColumnName.of("id")).flag(ReadOnlyFlag.INSTANCE).build();
        var customerName = SimpleAttribute.builder().type(Type.TEXT)
                .name(AttributeName.of("name"))
                .column(ColumnName.of("name"))
                .description("the name of the customer")
                .build();
        var customerEmail = SimpleAttribute.builder().type(Type.TEXT)
                .name(AttributeName.of("email"))
                .column(ColumnName.of("email"))
                .description("the email of the customer")
                .constraint(Constraint.unique())
                .build();

        var customerPhone = SimpleAttribute.builder().type(Type.TEXT).name(AttributeName.of("phone_number"))
                .column(ColumnName.of("phone_number"))
                .description("phone number of the customer")
                .build();

        var customer = Entity.builder()
                .name(EntityName.of("customer"))
                .table(TableName.of("customer"))
                .pathSegment(PathSegmentName.of("customers"))
                .linkName(LinkName.of("customers"))
                .primaryKey(customerId)
                .attribute(customerName)
                .searchFilter(AttributeSearchFilter.builder()
                        .operation(Operation.PREFIX)
                        .attribute(customerName)
                        .name(FilterName.of("name~prefix"))
                        .build())
                .attribute(customerEmail)
                .attribute(customerPhone)
                .searchFilter(AttributeSearchFilter.builder()
                        .operation(Operation.EXACT)
                        .name(FilterName.of("orders.order_number"))
                        .attributePath(PropertyPath.toAttributeUnchecked(RelationName.of("orders"), AttributeName.of("order_number")))
                        .build())
                .build();

        var orderId = SimpleAttribute.builder().type(Type.UUID).name(AttributeName.of("id")).column(ColumnName.of("id"))
                .flag(ReadOnlyFlag.INSTANCE).build();

        var orderNumber = SimpleAttribute.builder().type(Type.TEXT).name(AttributeName.of("order_number"))
                .column(ColumnName.of("order_number"))
                .description("the order number")
                .constraint(Constraint.unique())
                .build();

        var orderTotalAmount = SimpleAttribute.builder().type(Type.DOUBLE).name(AttributeName.of("total_amount"))
                .column(ColumnName.of("total_amount"))
                .description("the total amount of the order")
                .build();

        var orderDocument = ContentAttribute.builder().name(AttributeName.of("document"))
                .pathSegment(PathSegmentName.of("document"))
                .linkName(LinkName.of("document"))
                .description("A file attachment representing the document associated with the order.")
                .idColumn(ColumnName.of("document__id"))
                .filenameColumn(ColumnName.of("document__filename"))
                .mimetypeColumn(ColumnName.of("document__mimetype"))
                .lengthColumn(ColumnName.of("document__length"))
                .build();

        var orderAudit = CompositeAttributeImpl.builder()
                .name(AttributeName.of("auditing"))
                .attribute(UserAttribute.builder()
                        .name(AttributeName.of("created_by"))
                        .flag(CreatorFlag.INSTANCE)
                        .idColumn(ColumnName.of("auditing__created_by_id"))
                        .namespaceColumn(ColumnName.of("auditing__created_by_ns"))
                        .usernameColumn(ColumnName.of("auditing__created_by_name"))
                        .build())
                .attribute(SimpleAttribute.builder()
                        .name(AttributeName.of("created_date"))
                        .column(ColumnName.of("auditing__created_date"))
                        .type(Type.DATETIME)
                        .flag(CreatedDateFlag.INSTANCE)
                        .build())
                .attribute(UserAttribute.builder()
                        .name(AttributeName.of("last_modified_by"))
                        .flag(ModifierFlag.INSTANCE)
                        .idColumn(ColumnName.of("auditing__last_modified_by_id"))
                        .namespaceColumn(ColumnName.of("auditing__last_modified_by_ns"))
                        .usernameColumn(ColumnName.of("auditing__last_modified_by_name"))
                        .build())
                .attribute(SimpleAttribute.builder()
                        .name(AttributeName.of("last_modified_date"))
                        .column(ColumnName.of("auditing__last_modified_date"))
                        .type(Type.DATETIME)
                        .flag(ModifiedDateFlag.INSTANCE)
                        .build())
                .build();

        var order = Entity.builder()
                .name(EntityName.of("order"))
                .description("Represents an order placed by a customer, consisting of various products.")
                .table(TableName.of("order"))
                .pathSegment(PathSegmentName.of("orders"))
                .linkName(LinkName.of("orders"))
                .primaryKey(orderId)
                .attribute(orderNumber)
                .searchFilter(AttributeSearchFilter.builder()
                        .operation(Operation.EXACT)
                        .attribute(orderNumber)
                        .name(FilterName.of("order_number"))
                        .build()
                )
                .attribute(orderTotalAmount)
                .attribute(orderDocument)
                .attribute(orderAudit)
                .searchFilter(AttributeSearchFilter.builder()
                        .operation(Operation.PREFIX)
                        .name(FilterName.of("products.name"))
                        .attributePath(PropertyPath.toAttributeUnchecked(RelationName.of("products"), AttributeName.of("name")))
                        .build())
                .searchFilter(AttributeSearchFilter.builder()
                        .operation(Operation.EXACT)
                        .name(FilterName.of("products.category"))
                        .attributePath(PropertyPath.toAttributeUnchecked(RelationName.of("products"), AttributeName.of("category")))
                        .build())
                .build();

        var productName = SimpleAttribute.builder().type(Type.TEXT).name(AttributeName.of("name"))
                .column(ColumnName.of("name"))
                .description("the name of the product")
                .build();

        var productCode = SimpleAttribute.builder().type(Type.TEXT).name(AttributeName.of("code"))
                .column(ColumnName.of("code"))
                .description("the code of the product")
                .constraint(Constraint.unique())
                .build();

        var productCategory = SimpleAttribute.builder().type(Type.TEXT).name(AttributeName.of("category"))
                .column(ColumnName.of("category"))
                .description("the category of the product")
                .constraint(Constraint.allowedValues(List.of("electronics", "clothing", "books")))
                .build();

        var product = Entity.builder()
                .name(EntityName.of("product"))
                .table(TableName.of("product"))
                .pathSegment(PathSegmentName.of("products"))
                .linkName(LinkName.of("products"))
                .primaryKey(SimpleAttribute.builder().type(Type.UUID).name(AttributeName.of("id")).column(ColumnName.of("id")).flag(ReadOnlyFlag.INSTANCE).build())
                .attribute(productName)
                .searchFilter(AttributeSearchFilter.builder()
                        .operation(Operation.PREFIX)
                        .attribute(productName)
                        .name(FilterName.of("name"))
                        .build())
                .attribute(SimpleAttribute.builder().type(Type.DOUBLE).name(AttributeName.of("price")).column(ColumnName.of("price")).build())
                .attribute(productCode)
                .attribute(productCategory)
                .searchFilter(AttributeSearchFilter.builder()
                        .operation(Operation.EXACT)
                        .attribute(productCategory)
                        .name(FilterName.of("category"))
                        .build())
                .build();

        var application = Application.builder()
                .name(ApplicationName.of("integration-test-do-not-touch"))
                .entity(customer)
                .entity(order)
                .relation(
                        OneToManyRelation.builder()
                                .sourceEndPoint(RelationEndPoint.builder().entity(customer.getName()).name(RelationName.of("orders"))
                                        .pathSegment(PathSegmentName.of("orders"))
                                        .linkName(LinkName.of("orders"))
                                        .description("Represents the orders placed by a customer.")
                                        .build())
                                .targetEndPoint(RelationEndPoint.builder()
                                        .entity(order.getName())
                                        .name(RelationName.of("__internal_customer_orders"))
                                        .flag(HiddenEndpointFlag.INSTANCE)
                                        .build())
                                .sourceReference(ColumnName.of("_customer_id__orders"))
                                .build()
                )
                .entity(product)
                .relation(
                        ManyToManyRelation.builder()
                                .sourceEndPoint(RelationEndPoint.builder().entity(order.getName()).name(RelationName.of("products"))
                                        .pathSegment(PathSegmentName.of("products"))
                                        .linkName(LinkName.of("products"))
                                        .description("Represents the products in an order.")
                                        .build())
                                .targetEndPoint(RelationEndPoint.builder()
                                        .entity(product.getName())
                                        .name(RelationName.of("__internal_order_products"))
                                        .flag(HiddenEndpointFlag.INSTANCE)
                                        .build())
                                .joinTable(TableName.of("order_product"))
                                .sourceReference(ColumnName.of("_order_id"))
                                .targetReference(ColumnName.of("_product_id"))
                                .build()
                )
                .build();

        assertEquals(customer, application.getEntityByName(EntityName.of("customer")).orElseThrow());
        var orderOutgoingRelations = application.getRelationsForSourceEntity(order);
        var orderIncomingRelations = application.getRelationsForTargetEntity(order);
        assertEquals(2, orderOutgoingRelations.size());
        assertEquals(2, orderIncomingRelations.size());
        assertTrue(orderIncomingRelations.stream()
                .allMatch(incomingRelation -> orderOutgoingRelations.contains(incomingRelation.inverse())));

    }

}