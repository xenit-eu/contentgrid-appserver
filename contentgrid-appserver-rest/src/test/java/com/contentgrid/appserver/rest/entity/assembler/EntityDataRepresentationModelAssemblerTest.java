package com.contentgrid.appserver.rest.entity.assembler;

import static com.contentgrid.appserver.application.model.fixtures.ModelTestFixtures.INVOICE;
import static com.contentgrid.appserver.application.model.fixtures.ModelTestFixtures.PRODUCT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.contentgrid.appserver.application.model.Application;
import com.contentgrid.appserver.application.model.attributes.ContentAttribute;
import com.contentgrid.appserver.application.model.fixtures.ModelTestFixtures;
import com.contentgrid.appserver.application.model.i18n.UserLocales;
import com.contentgrid.appserver.application.model.relations.ManyToManyRelation;
import com.contentgrid.appserver.application.model.relations.Relation.RelationEndPoint;
import com.contentgrid.appserver.application.model.relations.flags.HiddenEndpointFlag;
import com.contentgrid.appserver.application.model.values.ColumnName;
import com.contentgrid.appserver.application.model.values.LinkName;
import com.contentgrid.appserver.application.model.values.PathSegmentName;
import com.contentgrid.appserver.application.model.values.RelationName;
import com.contentgrid.appserver.application.model.values.TableName;
import com.contentgrid.appserver.domain.data.DataEntry.PlainDataEntry;
import com.contentgrid.appserver.domain.data.EntityInstance;
import com.contentgrid.appserver.domain.data.EntityLinkData;
import com.contentgrid.appserver.domain.values.EntityId;
import com.contentgrid.appserver.domain.values.EntityIdentity;
import com.contentgrid.appserver.domain.values.version.Version;
import com.contentgrid.appserver.rest.VersionConstraintArgumentResolver;
import com.contentgrid.appserver.rest.entity.assembler.EntityDataRepresentationModelAssembler.EntityContext;
import com.contentgrid.appserver.rest.hal.links.factory.LinkFactoryProvider;
import com.contentgrid.hateoas.spring.pagination.SlicedResourcesAssembler;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SequencedMap;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.hateoas.IanaLinkRelations;
import org.springframework.hateoas.Link;
import org.springframework.hateoas.server.mvc.WebMvcLinkBuilderFactory;
import org.springframework.util.MultiValueMap;

class EntityDataRepresentationModelAssemblerTest {

    private static final EntityId INVOICE_ID = EntityId.of(UUID.randomUUID());

    /**
     * A relation whose source path segment ({@code team-members}) differs from its link name ({@code members}),
     * which is what template keys are built from.
     */
    private static final ManyToManyRelation TEAM_MEMBERS = ManyToManyRelation.builder()
            .sourceEndPoint(RelationEndPoint.builder()
                    .entity(INVOICE.getName())
                    .name(RelationName.of("teamMembers"))
                    .pathSegment(PathSegmentName.of("team-members"))
                    .linkName(LinkName.of("members"))
                    .build())
            .targetEndPoint(RelationEndPoint.builder()
                    .entity(PRODUCT.getName())
                    .name(RelationName.of("__inverse_team_members"))
                    .flag(HiddenEndpointFlag.INSTANCE)
                    .build())
            .joinTable(TableName.of("invoice__team_members"))
            .sourceReference(ColumnName.of("invoice_id"))
            .targetReference(ColumnName.of("product_id"))
            .build();

    private static final Application APPLICATION = Application.builder()
            .name(ModelTestFixtures.APPLICATION.getName())
            .entities(ModelTestFixtures.APPLICATION.getEntities())
            .relations(ModelTestFixtures.APPLICATION.getRelations())
            .relation(TEAM_MEMBERS)
            .build();

    private final EntityDataRepresentationModelAssembler assembler = new EntityDataRepresentationModelAssembler(
            mock(SlicedResourcesAssembler.class),
            new VersionConstraintArgumentResolver()
    );

    @Test
    void restrictedTemplatesOnlyAdvertiseThePermittedActions() {
        var row = invoice(INVOICE_ID, Set.of("item:update", "relation:add:team-members"));

        var restricted = assembler.toModel(row, context(true));

        assertThat(restricted.getTemplates().keySet()).containsExactlyInAnyOrder("default", "add-members");
        assertThat(restricted.getRequiredLink(IanaLinkRelations.SELF).getHref()).isEqualTo("/invoices/" + INVOICE_ID);
        assertThat(restricted.getLinks())
                .extracting(Link::getHref)
                .contains("/invoices/" + INVOICE_ID + "/team-members");
    }

    @Test
    void restrictedTemplatesLeaveLinksUnchanged() {
        var row = invoice(INVOICE_ID, Set.of("item:update"));

        var restricted = assembler.toModel(row, context(true));
        var unrestricted = assembler.toModel(row, context(false));

        assertThat(restricted.getLinks()).containsExactlyElementsOf(unrestricted.getLinks());
    }

    @Test
    void embeddedRowsKeepTheirOwnPermittedActions() {
        var updatable = invoice(INVOICE_ID, Set.of("item:update", "relation:add:team-members"));
        var deletable = invoice(EntityId.of(UUID.randomUUID()), Set.of("item:delete"));

        var collection = assembler.toCollectionModel(List.of(updatable, deletable), context(true));

        var items = collection.getContent().toArray(EntityDataRepresentationModel[]::new);
        assertThat(items[0].getTemplates().keySet()).containsExactlyInAnyOrder("default", "add-members");
        assertThat(items[1].getTemplates().keySet()).containsExactly("delete");
    }

    @Test
    void relationActionsMatchTheSourcePathSegmentNotTheLinkName() {
        var byLinkName = assembler.toModel(invoice(INVOICE_ID, Set.of("relation:add:members")), context(true));
        assertThat(byLinkName.getTemplates()).doesNotContainKey("add-members");

        var byPathSegment = assembler.toModel(invoice(INVOICE_ID, Set.of("relation:add:team-members")), context(true));
        assertThat(byPathSegment.getTemplates()).containsKey("add-members");

        var setByLinkName = assembler.toModel(
                invoice(INVOICE_ID, Set.of("relation:set:previous_invoice")), context(true));
        assertThat(setByLinkName.getTemplates()).doesNotContainKey("set-previous_invoice");

        var setByPathSegment = assembler.toModel(
                invoice(INVOICE_ID, Set.of("relation:set:previous-invoice")), context(true));
        assertThat(setByPathSegment.getTemplates()).containsKey("set-previous_invoice");
    }

    @Test
    void requiredRelationsHaveNoClearTemplateEvenWhenPermitted() {
        var row = invoice(INVOICE_ID, Set.of("relation:clear:customer", "relation:clear:products"));

        var model = assembler.toModel(row, context(true));

        assertThat(model.getTemplates().keySet()).containsExactly("clear-products");
    }

    @Test
    void emptyRestrictedActionsAdvertiseNoTemplates() {
        var model = assembler.toModel(invoice(INVOICE_ID, Set.of()), context(true));

        assertThat(model.getTemplates()).isEmpty();
    }

    @Test
    void unrestrictedContextAdvertisesEverySupportedTemplate() {
        var model = assembler.toModel(invoice(INVOICE_ID, Set.of()), context(false));

        assertThat(model.getTemplates().keySet()).containsExactlyInAnyOrder("default", "delete", "set-customer",
                "set-previous_invoice", "clear-previous_invoice", "set-next_invoice", "clear-next_invoice",
                "add-products", "clear-products", "add-members", "clear-members");
    }

    private static EntityContext context(boolean restrictTemplates) {
        var userLocales = UserLocales.defaults();
        return new EntityContext(
                APPLICATION,
                INVOICE.getName(),
                userLocales,
                new LinkFactoryProvider(APPLICATION, userLocales, new WebMvcLinkBuilderFactory()),
                MultiValueMap.fromSingleValue(Map.of()),
                null,
                restrictTemplates
        );
    }

    private static EntityInstance invoice(EntityId id, Set<String> allowedTemplateActions) {
        return new EntityInstance() {

            private final EntityIdentity identity = EntityIdentity.forEntity(INVOICE.getName(), id);

            @Override
            public EntityIdentity getIdentity() {
                return identity;
            }

            @Override
            public SequencedMap<String, PlainDataEntry> getData() {
                return new LinkedHashMap<>();
            }

            @Override
            public Collection<EntityLinkData> getLinks() {
                return List.of();
            }

            @Override
            public Optional<Version> getContentVersion(ContentAttribute contentAttribute) {
                return Optional.empty();
            }

            @Override
            public Set<String> getAllowedTemplateActions() {
                return allowedTemplateActions;
            }
        };
    }
}
