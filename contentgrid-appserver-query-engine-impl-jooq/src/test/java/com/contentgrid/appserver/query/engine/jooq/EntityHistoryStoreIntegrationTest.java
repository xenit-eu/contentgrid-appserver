package com.contentgrid.appserver.query.engine.jooq;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.contentgrid.appserver.application.model.Application;
import com.contentgrid.appserver.application.model.Constraint;
import com.contentgrid.appserver.application.model.Entity;
import com.contentgrid.appserver.application.model.attributes.CompositeAttribute;
import com.contentgrid.appserver.application.model.attributes.CompositeAttributeImpl;
import com.contentgrid.appserver.application.model.attributes.ContentAttribute;
import com.contentgrid.appserver.application.model.attributes.SimpleAttribute;
import com.contentgrid.appserver.application.model.attributes.SimpleAttribute.Type;
import com.contentgrid.appserver.application.model.attributes.flags.CreatedDateFlag;
import com.contentgrid.appserver.application.model.attributes.flags.ETagFlag;
import com.contentgrid.appserver.application.model.attributes.flags.ModifiedDateFlag;
import com.contentgrid.appserver.application.model.attributes.flags.ReadOnlyFlag;
import com.contentgrid.appserver.application.model.values.ApplicationName;
import com.contentgrid.appserver.application.model.values.AttributeName;
import com.contentgrid.appserver.application.model.values.ColumnName;
import com.contentgrid.appserver.application.model.values.EntityName;
import com.contentgrid.appserver.application.model.values.LinkName;
import com.contentgrid.appserver.application.model.values.PathSegmentName;
import com.contentgrid.appserver.application.model.values.TableName;
import com.contentgrid.appserver.domain.values.version.Version;
import com.contentgrid.appserver.domain.values.EntityRequest;
import com.contentgrid.appserver.domain.values.version.Version;
import com.contentgrid.appserver.query.engine.api.QueryEngine;
import com.contentgrid.appserver.query.engine.api.TableCreator;
import com.contentgrid.appserver.query.engine.api.data.CompositeAttributeData;
import com.contentgrid.appserver.query.engine.api.data.EntityCreateData;
import com.contentgrid.appserver.query.engine.api.data.EntityData;
import com.contentgrid.appserver.query.engine.api.data.SimpleAttributeData;
import com.contentgrid.appserver.query.engine.api.exception.EntityHistoryUnavailableException;
import com.contentgrid.appserver.query.engine.api.exception.PermissionDeniedException;
import com.contentgrid.appserver.query.engine.api.exception.UnsatisfiedVersionException;
import com.contentgrid.appserver.query.engine.jooq.EntityHistoryStoreIntegrationTest.Config;
import com.contentgrid.appserver.query.engine.jooq.test.JooqTest;
import com.contentgrid.appserver.query.engine.jooq.test.NoneEvents;
import com.contentgrid.appserver.query.engine.jooq.test.TestApplication;
import com.contentgrid.appserver.query.engine.jooq.test.concurrency.ConcurrencyInterferenceExecuteListenerProvider;
import com.contentgrid.appserver.query.engine.jooq.test.concurrency.UnderTestRunnable;
import com.contentgrid.thunx.predicates.model.Comparison;
import com.contentgrid.thunx.predicates.model.Scalar;
import com.contentgrid.thunx.predicates.model.SymbolicReference;
import com.contentgrid.thunx.predicates.model.ThunkExpression;
import com.contentgrid.thunx.predicates.model.Variable;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.ContextConfiguration;

/**
 * Verifies that opted-in entities persist a typed revision for every successful change in PostgreSQL.
 */
@JooqTest
@ContextConfiguration(classes = {TestApplication.class, Config.class})
class EntityHistoryStoreIntegrationTest {

    private static final ThunkExpression<Boolean> PERMIT_ALWAYS = Scalar.of(true);

    private static final Variable ENTITY_VAR = Variable.named("entity");

    private static final NoneEvents NONE_EVENTS = new NoneEvents();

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

    private static final ContentAttribute INVOICE_DOCUMENT = ContentAttribute.builder()
            .name(AttributeName.of("document"))
            .pathSegment(PathSegmentName.of("document"))
            .linkName(LinkName.of("document"))
            .idColumn(ColumnName.of("document__id"))
            .filenameColumn(ColumnName.of("document__filename"))
            .mimetypeColumn(ColumnName.of("document__mimetype"))
            .lengthColumn(ColumnName.of("document__length"))
            .build();

    private static final SimpleAttribute INVOICE_CREATED_DATE = SimpleAttribute.builder()
            .name(AttributeName.of("created_date"))
            .column(ColumnName.of("audit__created_date"))
            .type(Type.DATETIME)
            .flag(CreatedDateFlag.INSTANCE)
            .build();

    private static final SimpleAttribute INVOICE_MODIFIED_DATE = SimpleAttribute.builder()
            .name(AttributeName.of("modified_date"))
            .column(ColumnName.of("audit__modified_date"))
            .type(Type.DATETIME)
            .flag(ModifiedDateFlag.INSTANCE)
            .build();

    /**
     * An ordinary attribute that keeps its own physical name next to the revision metadata.
     */
    private static final SimpleAttribute INVOICE_CREATED_AT = SimpleAttribute.builder()
            .name(AttributeName.of("created_at"))
            .column(ColumnName.of("created_at"))
            .type(Type.DATETIME)
            .build();

    private static final CompositeAttribute INVOICE_AUDIT = CompositeAttributeImpl.builder()
            .name(AttributeName.of("audit"))
            .attribute(INVOICE_CREATED_DATE)
            .attribute(INVOICE_MODIFIED_DATE)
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
            .attribute(INVOICE_DOCUMENT)
            .attribute(INVOICE_AUDIT)
            .attribute(INVOICE_CREATED_AT)
            .build();

    private static final SimpleAttribute BILL_PRIMARY_KEY = SimpleAttribute.builder()
            .name(AttributeName.of("bill-id"))
            .column(ColumnName.of("bill_id"))
            .type(Type.UUID)
            .flag(ReadOnlyFlag.INSTANCE)
            .build();

    private static final SimpleAttribute BILL_ORDINARY_ID = SimpleAttribute.builder()
            .name(AttributeName.of("id"))
            .column(ColumnName.of("id"))
            .type(Type.UUID)
            .build();

    /**
     * A versioned entity whose physical primary key is not named {@code id}, so an ordinary attribute can keep using
     * that name.
     */
    private static final Entity CUSTOM_KEYED_BILL = Entity.builder()
            .name(EntityName.of("custom_keyed_bill"))
            .table(TableName.of("custom_keyed_bill"))
            .pathSegment(PathSegmentName.of("custom-keyed-bills"))
            .linkName(LinkName.of("custom-keyed-bills"))
            .versioningEnabled(true)
            .primaryKey(BILL_PRIMARY_KEY)
            .attribute(BILL_ORDINARY_ID)
            .attribute(INVOICE_NUMBER)
            .build();

    private static final Application APPLICATION = Application.builder()
            .name(ApplicationName.of("versioned-invoicing-application"))
            .entity(COMPANY_INVOICE)
            .entity(CUSTOM_KEYED_BILL)
            .build();

    @Autowired
    private QueryEngine queryEngine;

    @Autowired
    private TableCreator tableCreator;

    @Autowired
    private DSLContext dslContext;

    @Autowired
    private ConcurrencyInterferenceExecuteListenerProvider concurrencyTester;

    @BeforeEach
    void setup() {
        tableCreator.createTables(APPLICATION);
    }

    @AfterEach
    void cleanup() {
        tableCreator.dropTables(APPLICATION);
    }

    @Test
    void createWritesCreatedRevision() {
        createInvoice("INV-1001", "2025-11", "pdf-a");

        assertThat(historyEvents()).singleElement().satisfies(revision -> {
            assertThat(revision.revisionNumber()).isEqualTo(1L);
            assertThat(revision.label()).isEqualTo("Created");
            assertThat(revision.revisionCreatedAt()).isNotNull();
            assertThat(revision.createdAt()).isNull();
            assertThat(revision.number()).isEqualTo("INV-1001");
            assertThat(revision.billingMonth()).isEqualTo("2025-11");
            assertThat(revision.documentId()).isEqualTo("pdf-a");
            assertThat(revision.documentFilename()).isEqualTo("invoice.pdf");
            assertThat(revision.documentMimetype()).isEqualTo("application/pdf");
            assertThat(revision.documentLength()).isEqualTo(100L);
        });
    }

    @Test
    void ordinaryCreatedAtIsSeparateFromRevisionCreatedAt() {
        var created = queryEngine.create(APPLICATION,
                EntityCreateData.builder()
                        .entityName(COMPANY_INVOICE.getName())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_NUMBER.getName())
                                .value("INV-1001")
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_BILLING_MONTH.getName())
                                .value("2025-11")
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_CREATED_AT.getName())
                                .value(Instant.parse("2024-05-01T08:00:00Z"))
                                .build())
                        .build(),
                PERMIT_ALWAYS, NONE_EVENTS);

        queryEngine.update(APPLICATION, updateData(created, "INV-1002", "2025-12"), PERMIT_ALWAYS, NONE_EVENTS);

        assertThat(historyEvents()).satisfiesExactly(
                revision -> {
                    assertThat(revision.createdAt()).isEqualTo(Instant.parse("2024-05-01T08:00:00Z"));
                    assertThat(revision.revisionCreatedAt()).isAfter(Instant.parse("2025-01-01T00:00:00Z"));
                },
                revision -> {
                    assertThat(revision.revisionNumber()).isEqualTo(2L);
                    assertThat(revision.createdAt()).isEqualTo(Instant.parse("2024-05-01T08:00:00Z"));
                    assertThat(revision.revisionCreatedAt()).isAfter(Instant.parse("2025-01-01T00:00:00Z"));
                });
    }

    @Test
    void customPrimaryKeyKeepsOrdinaryIdValueInHistory() {
        var ordinaryId = UUID.fromString("0f6c0b6e-6c1e-4b8e-9d3f-5f1f0a8b2c11");
        var created = queryEngine.create(APPLICATION,
                EntityCreateData.builder()
                        .entityName(CUSTOM_KEYED_BILL.getName())
                        .attribute(SimpleAttributeData.builder()
                                .name(BILL_ORDINARY_ID.getName())
                                .value(ordinaryId)
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_NUMBER.getName())
                                .value("BILL-1")
                                .build())
                        .build(),
                PERMIT_ALWAYS, NONE_EVENTS);

        var historyRow = dslContext.select(
                        DSL.field(DSL.name("bill_id"), UUID.class),
                        DSL.field(DSL.name("id"), UUID.class),
                        DSL.field(DSL.name("_revision_number"), Long.class))
                .from(DSL.table(DSL.name("custom_keyed_bill_history")))
                .fetchSingle();

        assertThat(historyRow.get(DSL.field(DSL.name("bill_id"), UUID.class))).isEqualTo(created.getId().getValue());
        assertThat(historyRow.get(DSL.field(DSL.name("id"), UUID.class))).isEqualTo(ordinaryId);
        assertThat(historyRow.get(DSL.field(DSL.name("_revision_number"), Long.class))).isEqualTo(1L);
    }

    @Test
    void metadataNoOpAppendsNoRevision() {
        var created = createInvoice("INV-1001", "2025-11", "pdf-a");

        var updated = queryEngine.update(APPLICATION,
                updateData(created, "INV-1001", "2025-11"),
                PERMIT_ALWAYS, NONE_EVENTS);

        // The current row is still written for existing clients; its ETag changes
        assertThat(updated.getUpdated().getIdentity().getVersion())
                .isNotEqualTo(created.getIdentity().getVersion());
        assertThat(historyEvents()).singleElement()
                .satisfies(revision -> assertThat(revision.revisionNumber()).isEqualTo(1L));
    }

    @Test
    void auditOnlyChangeAppendsNoRevision() {
        var created = createInvoice("INV-1001", "2025-11", "pdf-a");

        queryEngine.update(APPLICATION,
                EntityData.builder()
                        .name(COMPANY_INVOICE.getName())
                        .id(created.getId())
                        .attribute(CompositeAttributeData.builder()
                                .name(INVOICE_AUDIT.getName())
                                .attribute(SimpleAttributeData.builder()
                                        .name(INVOICE_MODIFIED_DATE.getName())
                                        .value(Instant.parse("2025-12-24T10:15:30Z"))
                                        .build())
                                .build())
                        .build(),
                PERMIT_ALWAYS, NONE_EVENTS);

        assertThat(historyEvents()).singleElement()
                .satisfies(revision -> assertThat(revision.label()).isEqualTo("Created"));
    }

    @Test
    void multiFieldUpdateAppendsSingleRevision() {
        var created = createInvoice("INV-1001", "2025-11", "pdf-a");

        queryEngine.update(APPLICATION,
                updateData(created, "INV-1002", "2025-12"),
                PERMIT_ALWAYS, NONE_EVENTS);

        assertThat(historyEvents()).satisfiesExactly(
                revision -> {
                    assertThat(revision.revisionNumber()).isEqualTo(1L);
                    assertThat(revision.label()).isEqualTo("Created");
                    assertThat(revision.number()).isEqualTo("INV-1001");
                    assertThat(revision.billingMonth()).isEqualTo("2025-11");
                },
                revision -> {
                    assertThat(revision.revisionNumber()).isEqualTo(2L);
                    assertThat(revision.label()).isEqualTo("Metadata updated");
                    assertThat(revision.number()).isEqualTo("INV-1002");
                    assertThat(revision.billingMonth()).isEqualTo("2025-12");
                    assertThat(revision.documentId()).isEqualTo("pdf-a");
                });

        var current = queryEngine.findById(APPLICATION,
                EntityRequest.forEntity(COMPANY_INVOICE.getName(), created.getId()), PERMIT_ALWAYS).orElseThrow();
        assertThat(current.getAttributeByName(INVOICE_NUMBER.getName()))
                .map(SimpleAttributeData.class::cast)
                .map(SimpleAttributeData::getValue)
                .hasValue("INV-1002");
    }

    @Test
    void fileReplacementKeepsFormerReference() {
        var created = createInvoice("INV-1001", "2025-11", "pdf-a");

        queryEngine.update(APPLICATION,
                EntityData.builder()
                        .name(COMPANY_INVOICE.getName())
                        .id(created.getId())
                        .attribute(documentData("pdf-b", "invoice-v2.pdf", "application/pdf", 250L))
                        .build(),
                PERMIT_ALWAYS, NONE_EVENTS);

        assertThat(historyEvents()).satisfiesExactly(
                revision -> {
                    assertThat(revision.revisionNumber()).isEqualTo(1L);
                    assertThat(revision.documentId()).isEqualTo("pdf-a");
                    assertThat(revision.documentFilename()).isEqualTo("invoice.pdf");
                    assertThat(revision.billingMonth()).isEqualTo("2025-11");
                },
                revision -> {
                    assertThat(revision.revisionNumber()).isEqualTo(2L);
                    assertThat(revision.label()).isEqualTo("File replaced");
                    assertThat(revision.documentId()).isEqualTo("pdf-b");
                    assertThat(revision.documentFilename()).isEqualTo("invoice-v2.pdf");
                    assertThat(revision.documentLength()).isEqualTo(250L);
                });
    }

    @Test
    void fileRemovalKeepsFormerReference() {
        var created = createInvoice("INV-1001", "2025-11", "pdf-a");

        queryEngine.update(APPLICATION,
                EntityData.builder()
                        .name(COMPANY_INVOICE.getName())
                        .id(created.getId())
                        .attribute(CompositeAttributeData.builder()
                                .name(INVOICE_DOCUMENT.getName())
                                .attribute(nullValue(INVOICE_DOCUMENT.getId()))
                                .attribute(nullValue(INVOICE_DOCUMENT.getFilename()))
                                .attribute(nullValue(INVOICE_DOCUMENT.getMimetype()))
                                .attribute(nullValue(INVOICE_DOCUMENT.getLength()))
                                .build())
                        .build(),
                PERMIT_ALWAYS, NONE_EVENTS);

        assertThat(historyEvents()).satisfiesExactly(
                revision -> {
                    assertThat(revision.revisionNumber()).isEqualTo(1L);
                    assertThat(revision.documentId()).isEqualTo("pdf-a");
                    assertThat(revision.documentFilename()).isEqualTo("invoice.pdf");
                },
                revision -> {
                    assertThat(revision.revisionNumber()).isEqualTo(2L);
                    assertThat(revision.label()).isEqualTo("File replaced");
                    assertThat(revision.documentId()).isNull();
                    assertThat(revision.documentFilename()).isNull();
                    assertThat(revision.billingMonth()).isEqualTo("2025-11");
                });
    }

    @Test
    void rejectedUpdateAppendsNoRevision() {
        var created = createInvoice("INV-1001", "2025-11", "pdf-a");
        var denyAll = Comparison.areEqual(
                SymbolicReference.of(ENTITY_VAR, SymbolicReference.path("billing_month")),
                Scalar.of("never"));

        assertThrows(PermissionDeniedException.class, () -> queryEngine.update(APPLICATION,
                updateData(created, "INV-1001", "2025-12"),
                denyAll, NONE_EVENTS));

        assertThat(historyEvents()).singleElement()
                .satisfies(revision -> assertThat(revision.billingMonth()).isEqualTo("2025-11"));
        var current = queryEngine.findById(APPLICATION,
                EntityRequest.forEntity(COMPANY_INVOICE.getName(), created.getId()), PERMIT_ALWAYS).orElseThrow();
        assertThat(current.getAttributeByName(INVOICE_BILLING_MONTH.getName()))
                .map(SimpleAttributeData.class::cast)
                .map(SimpleAttributeData::getValue)
                .hasValue("2025-11");
    }

    @Test
    void staleUpdateAppendsNoRevision() {
        var created = createInvoice("INV-1001", "2025-11", "pdf-a");
        var staleVersion = created.getIdentity().getVersion();

        queryEngine.update(APPLICATION, updateData(created, "INV-1001", "2025-12"), PERMIT_ALWAYS, NONE_EVENTS);

        var staleUpdate = EntityData.builder()
                .name(COMPANY_INVOICE.getName())
                .id(created.getId())
                .version(staleVersion)
                .attribute(SimpleAttributeData.builder()
                        .name(INVOICE_BILLING_MONTH.getName())
                        .value("2026-01")
                        .build())
                .build();
        assertThrows(UnsatisfiedVersionException.class,
                () -> queryEngine.update(APPLICATION, staleUpdate, PERMIT_ALWAYS, NONE_EVENTS));

        assertThat(historyEvents()).satisfiesExactly(
                revision -> assertThat(revision.billingMonth()).isEqualTo("2025-11"),
                revision -> {
                    assertThat(revision.revisionNumber()).isEqualTo(2L);
                    assertThat(revision.billingMonth()).isEqualTo("2025-12");
                });
    }

    @Test
    void twoConcurrentWritersSerializeWithoutDuplicates() {
        concurrencyTester.runConcurrencyTest(
                UnderTestRunnable.test(
                                () -> {
                                    var created = createInvoice("INV-1001", "2025-11", "pdf-a");
                                    return new ConcurrentWrite(created,
                                            updateData(created, "INV-1001", "2025-12"),
                                            updateData(created, "INV-1001", "2026-01"));
                                },
                                (ConcurrentWrite preparation) -> {
                                    assertThatCode(() -> queryEngine.update(APPLICATION, preparation.firstWriter(),
                                            PERMIT_ALWAYS, NONE_EVENTS))
                                            .doesNotThrowAnyException();
                                    return null;
                                })
                        .verify((ConcurrentWrite preparation, Object result) -> {
                            // Both writers were accepted and numbered behind the same row lock
                            assertThat(historyEvents())
                                    .extracting(HistoryEvent::revisionNumber)
                                    .containsExactly(1L, 2L, 3L);
                            assertThat(historyEvents().stream().map(HistoryEvent::billingMonth).skip(1))
                                    .containsExactlyInAnyOrder("2025-12", "2026-01");
                        })
                        .cleanup((ConcurrentWrite preparation, Object result) -> dslContext
                                .deleteFrom(DSL.table(DSL.name("company_invoice")))
                                .execute()),
                (ConcurrentWrite preparation) -> queryEngine.update(APPLICATION, preparation.secondWriter(),
                        PERMIT_ALWAYS, NONE_EVENTS));
    }

    private record ConcurrentWrite(EntityData created, EntityData firstWriter, EntityData secondWriter) {

    }

    @Test
    void bootstrapBaselineIsIdempotentOnRestart() {
        insertExistingInvoice("INV-1001", "2025-11", "pdf-a");

        // Bootstrapping an already populated database backfills a single baseline revision
        tableCreator.createTables(APPLICATION);
        var baselines = historyEvents();
        assertThat(baselines).singleElement().satisfies(revision -> {
            assertThat(revision.revisionNumber()).isEqualTo(1L);
            assertThat(revision.label()).isEqualTo("Baseline");
            assertThat(revision.number()).isEqualTo("INV-1001");
            assertThat(revision.billingMonth()).isEqualTo("2025-11");
            assertThat(revision.documentId()).isEqualTo("pdf-a");
        });
        var baselineCreatedAt = baselines.getFirst().revisionCreatedAt();

        // Restarting must not create another baseline or rewrite the existing one
        tableCreator.createTables(APPLICATION);
        assertThat(historyEvents()).singleElement().satisfies(revision -> {
            assertThat(revision.revisionNumber()).isEqualTo(1L);
            assertThat(revision.label()).isEqualTo("Baseline");
            assertThat(revision.revisionCreatedAt()).isEqualTo(baselineCreatedAt);
        });
    }

    @Test
    void bootstrapDoesNotAddBaselineToVersionsCreatedAfterwards() {
        createInvoice("INV-1001", "2025-11", "pdf-a");

        tableCreator.createTables(APPLICATION);

        assertThat(historyEvents()).singleElement()
                .satisfies(revision -> assertThat(revision.label()).isEqualTo("Created"));
    }

    @Test
    void updateWithoutHistoryTableFailsClearly() {
        var created = createInvoice("INV-1001", "2025-11", "pdf-a");
        dslContext.dropTable(DSL.table(DSL.name("company_invoice_history"))).execute();

        var exception = assertThrows(EntityHistoryUnavailableException.class, () -> queryEngine.update(APPLICATION,
                updateData(created, "INV-1001", "2025-12"), PERMIT_ALWAYS, NONE_EVENTS));

        assertThat(exception.getMessage()).contains("company_invoice_history");
        assertThat(currentBillingMonth(created)).isEqualTo("2025-11");
    }

    @Test
    void updateWithoutBaselineRevisionFailsClearly() {
        var created = createInvoice("INV-1001", "2025-11", "pdf-a");
        dslContext.deleteFrom(DSL.table(DSL.name("company_invoice_history"))).execute();

        var exception = assertThrows(EntityHistoryUnavailableException.class, () -> queryEngine.update(APPLICATION,
                updateData(created, "INV-1001", "2025-12"), PERMIT_ALWAYS, NONE_EVENTS));

        assertThat(exception.getMessage()).contains("Baseline");
        assertThat(currentBillingMonth(created)).isEqualTo("2025-11");
    }

    private EntityData createInvoice(String number, String billingMonth, String documentId) {
        return queryEngine.create(APPLICATION,
                EntityCreateData.builder()
                        .entityName(COMPANY_INVOICE.getName())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_NUMBER.getName())
                                .value(number)
                                .build())
                        .attribute(SimpleAttributeData.builder()
                                .name(INVOICE_BILLING_MONTH.getName())
                                .value(billingMonth)
                                .build())
                        .attribute(documentData(documentId, "invoice.pdf", "application/pdf", 100L))
                        .build(),
                PERMIT_ALWAYS, NONE_EVENTS);
    }

    private static EntityData updateData(EntityData created, String number, String billingMonth) {
        return EntityData.builder()
                .name(COMPANY_INVOICE.getName())
                .id(created.getId())
                .attribute(SimpleAttributeData.builder()
                        .name(INVOICE_NUMBER.getName())
                        .value(number)
                        .build())
                .attribute(SimpleAttributeData.builder()
                        .name(INVOICE_BILLING_MONTH.getName())
                        .value(billingMonth)
                        .build())
                .build();
    }

    private static CompositeAttributeData documentData(String id, String filename, String mimetype, long length) {
        return CompositeAttributeData.builder()
                .name(INVOICE_DOCUMENT.getName())
                .attribute(SimpleAttributeData.builder()
                        .name(INVOICE_DOCUMENT.getId().getName())
                        .value(id)
                        .build())
                .attribute(SimpleAttributeData.builder()
                        .name(INVOICE_DOCUMENT.getFilename().getName())
                        .value(filename)
                        .build())
                .attribute(SimpleAttributeData.builder()
                        .name(INVOICE_DOCUMENT.getMimetype().getName())
                        .value(mimetype)
                        .build())
                .attribute(SimpleAttributeData.builder()
                        .name(INVOICE_DOCUMENT.getLength().getName())
                        .value(length)
                        .build())
                .build();
    }

    private static SimpleAttributeData<Object> nullValue(SimpleAttribute attribute) {
        return SimpleAttributeData.builder()
                .name(attribute.getName())
                .value(null)
                .build();
    }

    private void insertExistingInvoice(String number, String billingMonth, String documentId) {
        dslContext.insertInto(DSL.table(DSL.name("company_invoice")))
                .set(DSL.field(DSL.name("id"), UUID.class), UUID.randomUUID())
                .set(DSL.field(DSL.name("version"), Long.class), 150L)
                .set(DSL.field(DSL.name("number"), String.class), number)
                .set(DSL.field(DSL.name("billing_month"), String.class), billingMonth)
                .set(DSL.field(DSL.name("document__id"), String.class), documentId)
                .set(DSL.field(DSL.name("document__filename"), String.class), "invoice.pdf")
                .set(DSL.field(DSL.name("document__mimetype"), String.class), "application/pdf")
                .set(DSL.field(DSL.name("document__length"), Long.class), 100L)
                .execute();
    }

    private String currentBillingMonth(EntityData created) {
        var current = queryEngine.findById(APPLICATION,
                EntityRequest.forEntity(COMPANY_INVOICE.getName(), created.getId()), PERMIT_ALWAYS).orElseThrow();
        return (String) current.getAttributeByName(INVOICE_BILLING_MONTH.getName())
                .map(SimpleAttributeData.class::cast)
                .map(SimpleAttributeData::getValue)
                .orElseThrow();
    }

    private List<HistoryEvent> historyEvents() {
        return dslContext.select(
                        field("_revision_number", Long.class),
                        field("_revision_label", String.class),
                        field("_revision_created_at", Instant.class),
                        field("created_at", Instant.class),
                        field("number", String.class),
                        field("billing_month", String.class),
                        field("document__id", String.class),
                        field("document__filename", String.class),
                        field("document__mimetype", String.class),
                        field("document__length", Long.class))
                .from(DSL.table(DSL.name("company_invoice_history")))
                .orderBy(field("_revision_number", Long.class))
                .fetch(record -> new HistoryEvent(
                        record.get(field("_revision_number", Long.class)),
                        record.get(field("_revision_label", String.class)),
                        record.get(field("_revision_created_at", Instant.class)),
                        record.get(field("created_at", Instant.class)),
                        record.get(field("number", String.class)),
                        record.get(field("billing_month", String.class)),
                        record.get(field("document__id", String.class)),
                        record.get(field("document__filename", String.class)),
                        record.get(field("document__mimetype", String.class)),
                        record.get(field("document__length", Long.class))
                ));
    }

    private static <T> Field<T> field(String name, Class<T> type) {
        return DSL.field(DSL.name(name), type);
    }

    private record HistoryEvent(
            long revisionNumber,
            String label,
            Instant revisionCreatedAt,
            Instant createdAt,
            String number,
            String billingMonth,
            String documentId,
            String documentFilename,
            String documentMimetype,
            Long documentLength
    ) {

    }

    @TestConfiguration
    static class Config {

        @Bean
        ConcurrencyInterferenceExecuteListenerProvider concurrencyInterferenceExecuteListenerProvider() {
            return new ConcurrencyInterferenceExecuteListenerProvider();
        }

        /**
         * Disable retries on the query engine; a retry would hide the effect of a concurrent writer on revision numbering.
         */
        @Bean
        static BeanPostProcessor postProcessDisableQueryEngineRetries() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String beanName) throws BeansException {
                    if (bean instanceof TransactionalQueryEngine transactionalQueryEngine) {
                        transactionalQueryEngine.setMaxRetries(0);
                    }
                    return bean;
                }
            };
        }
    }
}
