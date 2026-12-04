package com.contentgrid.appserver.query.engine.jooq;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.contentgrid.appserver.application.model.Application;
import com.contentgrid.appserver.application.model.Constraint;
import com.contentgrid.appserver.application.model.Entity;
import com.contentgrid.appserver.application.model.attributes.Attribute;
import com.contentgrid.appserver.application.model.attributes.ContentAttribute;
import com.contentgrid.appserver.application.model.attributes.MultivalueAttribute;
import com.contentgrid.appserver.application.model.attributes.SimpleAttribute;
import com.contentgrid.appserver.application.model.attributes.SimpleAttribute.Type;
import com.contentgrid.appserver.application.model.attributes.flags.ETagFlag;
import com.contentgrid.appserver.application.model.attributes.flags.ReadOnlyFlag;
import com.contentgrid.appserver.application.model.exceptions.InvalidArgumentModelException;
import com.contentgrid.appserver.application.model.values.ApplicationName;
import com.contentgrid.appserver.application.model.values.AttributeName;
import com.contentgrid.appserver.application.model.values.ColumnName;
import com.contentgrid.appserver.application.model.values.EntityName;
import com.contentgrid.appserver.application.model.values.LinkName;
import com.contentgrid.appserver.application.model.values.PathSegmentName;
import com.contentgrid.appserver.application.model.values.TableName;
import com.contentgrid.appserver.domain.values.EntityId;
import com.contentgrid.appserver.domain.values.EntityRequest;
import com.contentgrid.appserver.domain.values.ItemCount;
import com.contentgrid.appserver.query.engine.api.QueryEngine;
import com.contentgrid.appserver.query.engine.api.TableCreator;
import com.contentgrid.appserver.query.engine.api.data.CompositeAttributeData;
import com.contentgrid.appserver.query.engine.api.data.EntityCreateData;
import com.contentgrid.appserver.query.engine.api.data.EntityData;
import com.contentgrid.appserver.query.engine.api.data.EntityRevisionData;
import com.contentgrid.appserver.query.engine.api.data.OffsetData;
import com.contentgrid.appserver.query.engine.api.data.RevisionSliceData;
import com.contentgrid.appserver.query.engine.api.data.SimpleAttributeData;
import com.contentgrid.appserver.query.engine.jooq.test.JooqTest;
import com.contentgrid.appserver.query.engine.jooq.test.NoneEvents;
import com.contentgrid.appserver.query.engine.jooq.test.TestApplication;
import com.contentgrid.thunx.predicates.model.Comparison;
import com.contentgrid.thunx.predicates.model.Scalar;
import com.contentgrid.thunx.predicates.model.SymbolicReference;
import com.contentgrid.thunx.predicates.model.ThunkExpression;
import com.contentgrid.thunx.predicates.model.Variable;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;

/**
 * Verifies that revisions are only readable when the caller may read both the current item and the historical state.
 */
@JooqTest
@ContextConfiguration(classes = {TestApplication.class})
class EntityRevisionQueryIntegrationTest {

    private static final ThunkExpression<Boolean> PERMIT_ALWAYS = Scalar.of(true);

    private static final NoneEvents NONE_EVENTS = new NoneEvents();

    private static final Variable ENTITY_VAR = Variable.named("entity");

    private static final ThunkExpression<Boolean> CAN_READ_ACME_COMPANY = Comparison.areEqual(
            SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("company")),
            Scalar.of("acme"));

    private static final ThunkExpression<Boolean> CAN_READ_FIRST_RECIPIENT = Comparison.areEqual(
            SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("recipient")),
            Scalar.of("recipient-1"));

    private static final SimpleAttribute INVOICE_VERSION = SimpleAttribute.builder()
            .name(AttributeName.of("version"))
            .column(ColumnName.of("version"))
            .type(Type.LONG)
            .flag(ETagFlag.INSTANCE)
            .build();

    private static final SimpleAttribute INVOICE_NUMBER = SimpleAttribute.builder()
            .name(AttributeName.of("number"))
            .column(ColumnName.of("number"))
            .type(Type.TEXT)
            .constraint(Constraint.required())
            .constraint(Constraint.unique())
            .build();

    private static final SimpleAttribute INVOICE_BILLING_MONTH = SimpleAttribute.builder()
            .name(AttributeName.of("billing_month"))
            .column(ColumnName.of("billing_month"))
            .type(Type.TEXT)
            .build();

    private static final SimpleAttribute INVOICE_COMPANY = SimpleAttribute.builder()
            .name(AttributeName.of("company"))
            .column(ColumnName.of("company"))
            .type(Type.TEXT)
            .build();

    private static final SimpleAttribute INVOICE_RECIPIENT = SimpleAttribute.builder()
            .name(AttributeName.of("recipient"))
            .column(ColumnName.of("recipient"))
            .type(Type.TEXT)
            .build();

    private static final MultivalueAttribute INVOICE_TAGS = MultivalueAttribute.builder()
            .name(AttributeName.of("tags"))
            .column(ColumnName.of("tags"))
            .itemType(Type.TEXT)
            .build();

    private static final ContentAttribute INVOICE_DOCUMENT = ContentAttribute.builder()
            .name(AttributeName.of("document"))
            .pathSegment(PathSegmentName.of("document"))
            .linkName(LinkName.of("document"))
            .idColumn(ColumnName.of("document__id"))
            .filenameColumn(ColumnName.of("document__filename"))
            .mimetypeColumn(ColumnName.of("document__mimetype"))
            .lengthColumn(ColumnName.of("document__length"))
            .build();

    private static final Entity COMPANY_INVOICE = Entity.builder()
            .name(EntityName.of("company_invoice"))
            .table(TableName.of("company_invoice"))
            .pathSegment(PathSegmentName.of("company-invoices"))
            .linkName(LinkName.of("company-invoices"))
            .versioningEnabled(true)
            .attribute(INVOICE_VERSION)
            .attribute(INVOICE_NUMBER)
            .attribute(INVOICE_BILLING_MONTH)
            .attribute(INVOICE_COMPANY)
            .attribute(INVOICE_RECIPIENT)
            .attribute(INVOICE_TAGS)
            .attribute(INVOICE_DOCUMENT)
            .build();

    private static final Entity PERSONAL_BILL = Entity.builder()
            .name(EntityName.of("personal_bill"))
            .table(TableName.of("personal_bill"))
            .pathSegment(PathSegmentName.of("personal-bills"))
            .linkName(LinkName.of("personal-bills"))
            .attribute(INVOICE_NUMBER)
            .attribute(INVOICE_BILLING_MONTH)
            .build();

    private static final SimpleAttribute CUSTOM_KEYED_INVOICE_PRIMARY_KEY = SimpleAttribute.builder()
            .name(AttributeName.of("invoice-id"))
            .column(ColumnName.of("invoice_id"))
            .type(Type.UUID)
            .flag(ReadOnlyFlag.INSTANCE)
            .build();

    /**
     * An ordinary attribute that keeps the physical name of the default primary key column.
     */
    private static final SimpleAttribute CUSTOM_KEYED_INVOICE_ORDINARY_ID = SimpleAttribute.builder()
            .name(AttributeName.of("id"))
            .column(ColumnName.of("id"))
            .type(Type.TEXT)
            .build();

    private static final Entity CUSTOM_KEYED_INVOICE = Entity.builder()
            .name(EntityName.of("custom_keyed_invoice"))
            .table(TableName.of("custom_keyed_invoice"))
            .pathSegment(PathSegmentName.of("custom-keyed-invoices"))
            .linkName(LinkName.of("custom-keyed-invoices"))
            .versioningEnabled(true)
            .primaryKey(CUSTOM_KEYED_INVOICE_PRIMARY_KEY)
            .attribute(CUSTOM_KEYED_INVOICE_ORDINARY_ID)
            .attribute(INVOICE_BILLING_MONTH)
            .build();

    private static final Application APPLICATION = Application.builder()
            .name(ApplicationName.of("revision-query-application"))
            .entity(COMPANY_INVOICE)
            .entity(PERSONAL_BILL)
            .entity(CUSTOM_KEYED_INVOICE)
            .build();

    @Autowired
    private QueryEngine queryEngine;

    @Autowired
    private TableCreator tableCreator;

    @BeforeEach
    void setup() {
        tableCreator.createTables(APPLICATION);
    }

    @AfterEach
    void cleanup() {
        tableCreator.dropTables(APPLICATION);
    }

    @Test
    void findRevisionsReturnsOnlyVisibleRevisionsNewestFirst() {
        var created = createInvoice("acme", "recipient-1", "2025-11", "pdf-a");
        updateInvoice(created, "other", "recipient-1", "2025-12");
        updateInvoice(created, "acme", "recipient-1", "2026-01");

        var slice = findRevisions(created, CAN_READ_ACME_COMPANY, 10, 0);

        assertThat(slice.getRevisions())
                .extracting(EntityRevisionData::getRevisionNumber)
                .containsExactly(3L, 1L);
        assertThat(slice.getRevisions())
                .extracting(revision -> billingMonth(revision.getEntity()))
                .containsExactly("2026-01", "2025-11");
        assertThat(slice.getRevisions())
                .extracting(EntityRevisionData::getLabel)
                .containsExactly("Metadata updated", "Created");
        assertThat(slice.getRevisions())
                .extracting(EntityRevisionData::getCreatedAt)
                .doesNotContainNull();
        assertThat(countVisibleRevisions(created, CAN_READ_ACME_COMPANY))
                .isEqualTo(ItemCount.exact(2));
    }

    @Test
    void findRevisionsPagesOfOneSkipHiddenRevisions() {
        var created = createInvoice("acme", "recipient-1", "2025-11", "pdf-a");
        updateInvoice(created, "other", "recipient-1", "2025-12");
        updateInvoice(created, "acme", "recipient-1", "2026-01");

        // Filtering has to happen before paging: a hidden revision may not shift or fill a page
        var firstPage = findRevisions(created, CAN_READ_ACME_COMPANY, 1, 0);
        var secondPage = findRevisions(created, CAN_READ_ACME_COMPANY, 1, 1);

        assertThat(firstPage.getRevisions())
                .extracting(EntityRevisionData::getRevisionNumber)
                .containsExactly(3L);
        assertThat(secondPage.getRevisions())
                .extracting(EntityRevisionData::getRevisionNumber)
                .containsExactly(1L);
        assertThat(countVisibleRevisions(created, CAN_READ_ACME_COMPANY))
                .isEqualTo(ItemCount.exact(2));
    }

    @Test
    void findRevisionsOfTransferredRecipientAreNotExposed() {
        var created = createInvoice("acme", "recipient-1", "2025-11", "pdf-a");
        updateInvoice(created, "acme", "recipient-2", "2025-12");
        updateInvoice(created, "acme", "recipient-1", "2026-01");

        var slice = findRevisions(created, CAN_READ_FIRST_RECIPIENT, 10, 0);

        assertThat(slice.getRevisions())
                .extracting(EntityRevisionData::getRevisionNumber)
                .containsExactly(3L, 1L);
        // The snapshot of the hidden revision carries a recipient the caller may not read
        assertThat(slice.getRevisions())
                .extracting(revision -> simpleValue(revision.getEntity(), INVOICE_RECIPIENT))
                .doesNotContain("recipient-2");
    }

    @Test
    void findRevisionReturnsTheHistoricalSnapshot() {
        var created = createInvoice("acme", "recipient-1", "2025-11", "pdf-a");
        queryEngine.update(APPLICATION, replaceDocument(created, "pdf-b"), PERMIT_ALWAYS, NONE_EVENTS);
        queryEngine.update(APPLICATION,
                EntityData.builder()
                        .name(COMPANY_INVOICE.getName())
                        .id(created.getId())
                        .attribute(simpleValue(INVOICE_TAGS, List.of("archived")))
                        .build(),
                PERMIT_ALWAYS, NONE_EVENTS);
        updateInvoice(created, "acme", "recipient-1", "2025-12");

        var revision = findRevision(created, 1L, CAN_READ_ACME_COMPANY);

        assertThat(revision).hasValueSatisfying(data -> {
            assertThat(data.getRevisionNumber()).isEqualTo(1L);
            assertThat(data.getLabel()).isEqualTo("Created");
            assertThat(data.getCreatedAt()).isNotNull();
            assertThat(billingMonth(data.getEntity())).isEqualTo("2025-11");
            assertThat(documentId(data.getEntity())).isEqualTo("pdf-a");
            assertThat(tags(data.getEntity())).containsExactly("urgent", "external");
        });

        // The current row holds different metadata, a different file and different tags
        var current = queryEngine.findById(APPLICATION,
                EntityRequest.forEntity(COMPANY_INVOICE.getName(), created.getId()), PERMIT_ALWAYS).orElseThrow();
        assertThat(billingMonth(current)).isEqualTo("2025-12");
        assertThat(documentId(current)).isEqualTo("pdf-b");
        assertThat(tags(current)).containsExactly("archived");
    }

    @Test
    void findRevisionOfHiddenHistoricalStateIsNotFound() {
        var created = createInvoice("acme", "recipient-1", "2025-11", "pdf-a");
        updateInvoice(created, "other", "recipient-1", "2025-12");
        updateInvoice(created, "acme", "recipient-1", "2026-01");

        assertThat(findRevision(created, 1L, CAN_READ_ACME_COMPANY)).isPresent();
        // Revision 2 belonged to another company, even though the current item is readable
        assertThat(findRevision(created, 2L, CAN_READ_ACME_COMPANY)).isEmpty();
    }

    @Test
    void findRevisionWithoutCurrentReadAccessIsNotFound() {
        var created = createInvoice("acme", "recipient-1", "2025-11", "pdf-a");
        updateInvoice(created, "other", "recipient-1", "2025-12");

        // The historical state of revision 1 is readable, but the current item is not
        assertThat(findRevision(created, 1L, CAN_READ_ACME_COMPANY)).isEmpty();
        assertThat(findRevisions(created, CAN_READ_ACME_COMPANY, 10, 0).getRevisions()).isEmpty();
        assertThat(countVisibleRevisions(created, CAN_READ_ACME_COMPANY)).isEqualTo(ItemCount.exact(0));
    }

    @Test
    void findRevisionAfterDeletionIsNotFound() {
        var created = createInvoice("acme", "recipient-1", "2025-11", "pdf-a");
        queryEngine.delete(APPLICATION,
                EntityRequest.forEntity(COMPANY_INVOICE.getName(), created.getId()), PERMIT_ALWAYS, NONE_EVENTS);

        assertThat(findRevision(created, 1L, CAN_READ_ACME_COMPANY)).isEmpty();
        assertThat(findRevisions(created, CAN_READ_ACME_COMPANY, 10, 0).getRevisions()).isEmpty();
    }

    @Test
    void revisionReadsOfUnversionedEntityAreNotFound() {
        var created = createInvoice("acme", "recipient-1", "2025-11", "pdf-a");
        var entityRequest = EntityRequest.forEntity(PERSONAL_BILL.getName(), created.getId());

        assertThat(queryEngine.findRevisions(APPLICATION, entityRequest, PERMIT_ALWAYS, new OffsetData(10, 0)))
                .isEqualTo(RevisionSliceData.builder().build());
        assertThat(queryEngine.findRevision(APPLICATION, entityRequest, 1L, PERMIT_ALWAYS)).isEmpty();
        assertThat(queryEngine.countRevisions(APPLICATION, entityRequest, PERMIT_ALWAYS))
                .isEqualTo(ItemCount.exact(0));
    }

    @Test
    void revisionReadsOfCustomPrimaryKeyEntityDeriveTheConfiguredKey() {
        var created = queryEngine.create(APPLICATION,
                EntityCreateData.builder()
                        .entityName(CUSTOM_KEYED_INVOICE.getName())
                        .attribute(simpleValue(CUSTOM_KEYED_INVOICE_ORDINARY_ID, "legacy-42"))
                        .attribute(simpleValue(INVOICE_BILLING_MONTH, "2025-11"))
                        .build(),
                PERMIT_ALWAYS, NONE_EVENTS);
        queryEngine.update(APPLICATION,
                EntityData.builder()
                        .name(CUSTOM_KEYED_INVOICE.getName())
                        .id(created.getId())
                        .attribute(simpleValue(INVOICE_BILLING_MONTH, "2025-12"))
                        .build(),
                PERMIT_ALWAYS, NONE_EVENTS);

        var request = EntityRequest.forEntity(CUSTOM_KEYED_INVOICE.getName(), created.getId());
        var slice = queryEngine.findRevisions(APPLICATION, request, PERMIT_ALWAYS, new OffsetData(10, 0));

        assertThat(slice.getRevisions())
                .extracting(EntityRevisionData::getRevisionNumber)
                .containsExactly(2L, 1L);
        assertThat(slice.getRevisions())
                .extracting(revision -> simpleValue(revision.getEntity(), INVOICE_BILLING_MONTH))
                .containsExactly("2025-12", "2025-11");
        // The ordinary attribute stored as 'id' is neither aliased nor overwritten by the history key
        assertThat(slice.getRevisions())
                .extracting(revision -> simpleValue(revision.getEntity(), CUSTOM_KEYED_INVOICE_ORDINARY_ID))
                .containsExactly("legacy-42", "legacy-42");

        assertThat(queryEngine.findRevision(APPLICATION, request, 1L, PERMIT_ALWAYS))
                .hasValueSatisfying(revision -> {
                    assertThat(revision.getEntity().getId()).isEqualTo(created.getId());
                    assertThat(simpleValue(revision.getEntity(), CUSTOM_KEYED_INVOICE_ORDINARY_ID))
                            .isEqualTo("legacy-42");
                });
        assertThat(queryEngine.countRevisions(APPLICATION, request, PERMIT_ALWAYS))
                .isEqualTo(ItemCount.exact(2));
    }

    @Test
    void runtimeRevisionReadOfEntityWithReservedRevisionColumnFailsBeforeQuerying() {
        // A deployment that manages its schema with migrations never bootstraps tables, so the lookup itself has to
        // reject the model before it resolves a projection from it
        var application = Application.builder()
                .name(ApplicationName.of("reserved-revision-column-application"))
                .entity(Entity.builder()
                        .name(EntityName.of("reserved_invoice"))
                        .table(TableName.of("reserved_invoice"))
                        .pathSegment(PathSegmentName.of("reserved-invoices"))
                        .linkName(LinkName.of("reserved-invoices"))
                        .versioningEnabled(true)
                        .attribute(SimpleAttribute.builder()
                                .name(AttributeName.of("revision_note"))
                                .column(ColumnName.of("_revision_other"))
                                .type(Type.TEXT)
                                .build())
                        .build())
                .build();
        var request = EntityRequest.forEntity(EntityName.of("reserved_invoice"), EntityId.of(UUID.randomUUID()));

        var exception = assertThrows(InvalidArgumentModelException.class, () -> queryEngine.findRevisions(application,
                request, PERMIT_ALWAYS, new OffsetData(10, 0)));
        assertThat(exception.getMessage()).contains("_revision_other");
    }

    private RevisionSliceData findRevisions(EntityData created, ThunkExpression<Boolean> predicate, int limit,
            int offset) {
        return queryEngine.findRevisions(APPLICATION, request(created), predicate, new OffsetData(limit, offset));
    }

    private Optional<EntityRevisionData> findRevision(EntityData created, long revisionNumber,
            ThunkExpression<Boolean> predicate) {
        return queryEngine.findRevision(APPLICATION, request(created), revisionNumber, predicate);
    }

    private ItemCount countVisibleRevisions(EntityData created, ThunkExpression<Boolean> predicate) {
        return queryEngine.countRevisions(APPLICATION, request(created), predicate);
    }

    private static EntityRequest request(EntityData created) {
        return EntityRequest.forEntity(COMPANY_INVOICE.getName(), created.getId());
    }

    private EntityData createInvoice(String company, String recipient, String billingMonth, String documentId) {
        return queryEngine.create(APPLICATION,
                EntityCreateData.builder()
                        .entityName(COMPANY_INVOICE.getName())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_NUMBER.getName())
                                .value("INV-1001")
                                .build())
                        .attribute(simpleValue(INVOICE_BILLING_MONTH, billingMonth))
                        .attribute(simpleValue(INVOICE_COMPANY, company))
                        .attribute(simpleValue(INVOICE_RECIPIENT, recipient))
                        .attribute(simpleValue(INVOICE_TAGS, List.of("urgent", "external")))
                        .attribute(documentData(documentId))
                        .build(),
                PERMIT_ALWAYS, NONE_EVENTS);
    }

    private void updateInvoice(EntityData created, String company, String recipient, String billingMonth) {
        queryEngine.update(APPLICATION,
                EntityData.builder()
                        .name(COMPANY_INVOICE.getName())
                        .id(created.getId())
                        .attribute(simpleValue(INVOICE_BILLING_MONTH, billingMonth))
                        .attribute(simpleValue(INVOICE_COMPANY, company))
                        .attribute(simpleValue(INVOICE_RECIPIENT, recipient))
                        .build(),
                PERMIT_ALWAYS, NONE_EVENTS);
    }

    private static EntityData replaceDocument(EntityData created, String documentId) {
        return EntityData.builder()
                .name(COMPANY_INVOICE.getName())
                .id(created.getId())
                .attribute(documentData(documentId))
                .build();
    }

    private static CompositeAttributeData documentData(String documentId) {
        return CompositeAttributeData.builder()
                .name(INVOICE_DOCUMENT.getName())
                .attribute(simpleValue(INVOICE_DOCUMENT.getId(), documentId))
                .attribute(simpleValue(INVOICE_DOCUMENT.getFilename(), "invoice.pdf"))
                .attribute(simpleValue(INVOICE_DOCUMENT.getMimetype(), "application/pdf"))
                .attribute(SimpleAttributeData.builder()
                        .name(INVOICE_DOCUMENT.getLength().getName())
                        .value(100L)
                        .build())
                .build();
    }

    private static SimpleAttributeData<Object> simpleValue(Attribute attribute, Object value) {
        return SimpleAttributeData.builder()
                .name(attribute.getName())
                .value(value)
                .build();
    }

    private static Object simpleValue(EntityData data, Attribute attribute) {
        return data.getAttributeByName(attribute.getName())
                .map(SimpleAttributeData.class::cast)
                .map(SimpleAttributeData::getValue)
                .orElseThrow();
    }

    private static Object billingMonth(EntityData data) {
        return simpleValue(data, INVOICE_BILLING_MONTH);
    }

    @SuppressWarnings("unchecked")
    private static List<Object> tags(EntityData data) {
        return (List<Object>) simpleValue(data, INVOICE_TAGS);
    }

    private static Object documentId(EntityData data) {
        return data.getAttributeByName(INVOICE_DOCUMENT.getName())
                .map(CompositeAttributeData.class::cast)
                .flatMap(document -> document.getAttributeByName(INVOICE_DOCUMENT.getId().getName()))
                .map(SimpleAttributeData.class::cast)
                .map(SimpleAttributeData::getValue)
                .orElseThrow();
    }
}
