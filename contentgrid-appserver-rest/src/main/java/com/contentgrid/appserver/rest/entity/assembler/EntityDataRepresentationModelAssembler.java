package com.contentgrid.appserver.rest.entity.assembler;

import com.contentgrid.appserver.application.model.Application;
import com.contentgrid.appserver.application.model.Entity;
import com.contentgrid.appserver.application.model.i18n.UserLocales;
import com.contentgrid.appserver.application.model.links.LinkIdentity.NamedLink;
import com.contentgrid.appserver.application.model.values.EntityName;
import com.contentgrid.appserver.domain.data.EntityInstance;
import com.contentgrid.appserver.domain.data.EntityRevision;
import com.contentgrid.appserver.domain.paging.ResultSlice;
import com.contentgrid.appserver.domain.paging.cursor.EncodedCursorPagination;
import com.contentgrid.appserver.domain.values.EntityIdentity;
import com.contentgrid.appserver.domain.values.ItemCount;
import com.contentgrid.appserver.domain.values.RelationIdentity;
import com.contentgrid.appserver.rest.VersionConstraintArgumentResolver;
import com.contentgrid.appserver.rest.entity.assembler.EntityDataRepresentationModelAssembler.EntityContext;
import com.contentgrid.appserver.rest.hal.forms.HalFormsTemplate;
import com.contentgrid.appserver.rest.hal.forms.HalFormsTemplateGenerator;
import com.contentgrid.appserver.rest.hal.links.ContentGridLinkRelations;
import com.contentgrid.appserver.rest.hal.links.EtagLink;
import com.contentgrid.appserver.rest.hal.links.factory.LinkFactoryProvider;
import com.contentgrid.appserver.rest.hal.links.factory.LinkFactoryProvider.CollectionParameters;
import com.contentgrid.appserver.rest.hal.serializer.RenderAsLinkRelation;
import com.contentgrid.hateoas.pagination.api.Slice;
import com.contentgrid.hateoas.spring.pagination.SlicedResourcesAssembler;
import com.contentgrid.hateoas.spring.server.RepresentationModelContextAssembler;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.With;
import org.springframework.hateoas.CollectionModel;
import org.springframework.hateoas.IanaLinkRelations;
import org.springframework.hateoas.Link;
import org.springframework.hateoas.LinkRelation;
import org.springframework.hateoas.PagedModel;
import org.springframework.hateoas.PagedModel.PageMetadata;
import org.springframework.hateoas.server.RepresentationModelAssembler;
import org.springframework.hateoas.server.core.EmbeddedWrapper;
import org.springframework.http.HttpMethod;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.util.MultiValueMap;

@Component
@RequiredArgsConstructor
public class EntityDataRepresentationModelAssembler implements RepresentationModelContextAssembler<EntityInstance, EntityDataRepresentationModel, EntityContext> {

    private final SlicedResourcesAssembler<EntityInstance> slicedResourcesAssembler;
    private final VersionConstraintArgumentResolver versionConstraintArgumentResolver;

    @Override
    public EntityDataRepresentationModel toModel(@NonNull EntityInstance entityData, @NonNull EntityContext context) {
        Entity entity = context.application().getRequiredEntityByName(context.entityName());
        var id = entityData.getIdentity().getEntityId();

        var model = EntityDataRepresentationModel.from(entityData);
        var selfLink = context.linkFactoryProvider()
                .toItem(entityData.getIdentity())
                .withSelfRel();

        var entityEtag = versionConstraintArgumentResolver.convert(entityData.getIdentity().getVersion());

        model.add(entityEtag != null ? new EtagLink(selfLink, entityEtag.toString()) : selfLink);

        if (entity.isVersioningEnabled()) {
            addVersionLinks(model, entityData.getIdentity(), context);
        }

        for (var relation : context.application().getRelationsForSourceEntity(entity)) {
            if (relation.getSourceEndPoint().getLinkName() != null && relation.getSourceEndPoint().getPathSegment() != null) {
                var relationIdentity = RelationIdentity.forRelation(entity.getName(), id, relation.getSourceEndPoint().getName());
                model.add(context.linkFactoryProvider().toRelation(relationIdentity).orElseThrow().withRel(ContentGridLinkRelations.RELATION))
                        .addTemplates(context.templateGenerator().generateRelationTemplates(relationIdentity));
            }
        }
        for (var content : entity.getContentAttributes()) {
            var baseContentLink = context.linkFactoryProvider().toContent(
                    entityData.getIdentity(),
                    content.getName()
            ).withRel(ContentGridLinkRelations.CONTENT);

            var contentLink = entityData.getContentVersion(content)
                    .map(versionConstraintArgumentResolver::convert)
                    .<Link>map(etag -> new EtagLink(baseContentLink, etag.toString()))
                    .orElse(baseContentLink);

            var contentTemplates = context.templateGenerator().generateContentTemplates(entity, content);
            model.add(contentLink).addTemplates(contentTemplates);
        }

        for (var entityDataLink : entityData.getLinks()) {
            var link = Link.of(entityDataLink.getHref(), entityDataLink.getIdentity().rel().toASCIIString());
            if(entityDataLink.getIdentity() instanceof NamedLink namedLink) {
                link = link
                        // Always render named links as an array of links
                        .withRel(RenderAsLinkRelation.array(link.getRel()))
                        .withName(namedLink.name());
            }
            if(entityDataLink.getProfile() != null) {
                link = link.withProfile(entityDataLink.getProfile().toASCIIString());
            }
            model.add(link);
        }
        return model.addTemplate(context.templateGenerator().generateUpdateTemplate(entity.getName(), entityData::hasContent))
                .addTemplate(getDeleteTemplate());
    }

    private void addVersionLinks(EntityDataRepresentationModel model, EntityIdentity identity, EntityContext context) {
        model.add(context.linkFactoryProvider()
                .toVersionHistory(identity)
                .withRel(ContentGridLinkRelations.VERSION_HISTORY));

        if (context.currentRevisionNumber() != null) {
            model.add(context.linkFactoryProvider()
                    .toVersion(identity, context.currentRevisionNumber())
                    .withRel(ContentGridLinkRelations.CURRENT_VERSION));
        }
    }

    /**
     * Builds the read-only representation of one historical revision of an entity.
     * <p>
     * Its content links point at the files of that snapshot, so a file that was replaced or removed since then is
     * still served from its own revision. The representation has no write templates and no relation links.
     *
     * @param revision the readable revision to represent
     * @param context the context of the entity the revision belongs to
     * @return the HAL representation of the historical item
     */
    public EntityDataRepresentationModel toHistoricalModel(EntityRevision revision, EntityContext context) {
        var entity = context.application().getRequiredEntityByName(context.entityName());
        var identity = EntityIdentity.forEntity(context.entityName(), revision.getEntity().getIdentity().getEntityId());
        var revisionNumber = revision.getRevisionNumber();

        var model = EntityDataRepresentationModel.from(revision.getEntity(), revision);

        model.add(context.linkFactoryProvider()
                .toVersion(identity, revisionNumber)
                .withSelfRel());
        model.add(context.linkFactoryProvider()
                .toItem(identity)
                .withRel(ContentGridLinkRelations.CURRENT_ITEM));
        model.add(context.linkFactoryProvider()
                .toProfile(entity.getName())
                .withRel(IanaLinkRelations.PROFILE));

        for (var content : entity.getContentAttributes()) {
            if (revision.getEntity().getContentVersion(content).isEmpty()) {
                // A file that is absent from this snapshot has no link, so it can not be confused with the current file
                continue;
            }
            model.add(context.linkFactoryProvider()
                    .toVersionContent(identity, revisionNumber, content.getName())
                    .withRel(ContentGridLinkRelations.CONTENT));
        }

        return model;
    }

    public CollectionModel<EntityDataRepresentationModel> toSlicedModel(ResultSlice slice, EntityContext context) {
        if (slice.current() instanceof EncodedCursorPagination pagination) {
            // use current pagination instead of pagination from request
            context = context.withPagination(pagination);
        }
        Link selfLink = getCollectionSelfLink(context);
        var slicedModel = slicedResourcesAssembler.toModel(slice, this.withContext(context), Optional.of(selfLink));
        slicedModel.add(getEntityProfileLink(context));
        var pageMetadata = getPageMetadata(slice);

        // Add pageMetadata to slicedModel by wrapping it in a PagedModel
        return PagedModel.of(wrap(slicedModel.getContent()), pageMetadata, slicedModel.getLinks());
    }

    private Collection<EntityDataRepresentationModel> wrap(Collection<EntityDataRepresentationModel> content) {
        // Yes, this is casting to a type that it really isn't, but that's the only way to make spring hateoas
        // properly make this object always present and have an 'item' linkrel
        return (Collection)List.of(new EntityDataCollectionRepresentationModelEmbeddedWrapper(content));
    }

    @Override
    public CollectionModel<EntityDataRepresentationModel> toCollectionModel(Iterable<? extends EntityInstance> entities,
            EntityContext context) {
        if (entities instanceof ResultSlice slice) {
            return toSlicedModel(slice, context);
        }
        var result = RepresentationModelContextAssembler.super.toCollectionModel(entities, context)
                .withFallbackType(EntityDataRepresentationModel.class);
        result.add(getCollectionSelfLink(context))
                .add(getEntityProfileLink(context));
        return result;
    }

    /**
     * Creates the context of a single item of an entity, without pagination and without a resolved current revision.
     */
    public EntityContext context(Application application, EntityName entityName, UserLocales userLocales,
            LinkFactoryProvider linkFactoryProvider) {
        return new EntityContext(
                application,
                entityName,
                userLocales,
                linkFactoryProvider,
                MultiValueMap.fromSingleValue(Map.of()),
                null,
                null
        );
    }

    public RepresentationModelAssembler<EntityInstance, EntityDataRepresentationModel> withContext(Application application, EntityName entityName, UserLocales userLocales, LinkFactoryProvider linkFactoryProvider) {
        return withContext(application, entityName, userLocales, linkFactoryProvider, null);
    }

    /**
     * @param currentRevisionNumber the revision number that matches the current state of the entity, or {@code null}
     * when it is not resolved for this response
     */
    public RepresentationModelAssembler<EntityInstance, EntityDataRepresentationModel> withContext(
            Application application,
            EntityName entityName,
            UserLocales userLocales,
            LinkFactoryProvider linkFactoryProvider,
            Long currentRevisionNumber
    ) {
        return withContext(application, entityName, userLocales, linkFactoryProvider, MultiValueMap.fromSingleValue(Map.of()), null, currentRevisionNumber);
    }

    public RepresentationModelAssembler<EntityInstance, EntityDataRepresentationModel> withContext(
            Application application,
            EntityName entityName,
            UserLocales userLocales,
            LinkFactoryProvider linkFactoryProvider,
            MultiValueMap<String, String> params,
            EncodedCursorPagination pagination
    ) {
        return withContext(application, entityName, userLocales, linkFactoryProvider, params, pagination, null);
    }

    public RepresentationModelAssembler<EntityInstance, EntityDataRepresentationModel> withContext(
            Application application,
            EntityName entityName,
            UserLocales userLocales,
            LinkFactoryProvider linkFactoryProvider,
            MultiValueMap<String, String> params,
            EncodedCursorPagination pagination,
            Long currentRevisionNumber
    ) {
        return withContext(new EntityContext(
                application,
                entityName,
                userLocales,
                linkFactoryProvider,
                params,
                pagination,
                currentRevisionNumber
        ));
    }

    private Link getCollectionSelfLink(EntityContext context) {
        return context.linkFactoryProvider().toCollection(context.entityName(), CollectionParameters.defaults()
                .withSearchParams(context.params())
                .withCursor(context.pagination())
        ).withSelfRel();
    }

    private Link getEntityProfileLink(EntityContext context) {
        return context.linkFactoryProvider().toProfile(context.entityName())
                .withRel(IanaLinkRelations.PROFILE);
    }

    private HalFormsTemplate getDeleteTemplate() {
        return HalFormsTemplate.builder()
                .key("delete")
                .httpMethod(HttpMethod.DELETE)
                .build();
    }

    private ItemCountPageMetadata getPageMetadata(ResultSlice slice) {
        int limit = slice.getLimit() != null ? slice.getLimit() : slice.getSize();
        return getPageMetadata(limit, slice.getTotalItemCount(), slice);
    }

    /**
     * Builds the page metadata of a slice, for every collection that is assembled through a
     * {@link SlicedResourcesAssembler}.
     */
    static ItemCountPageMetadata getPageMetadata(int limit, ItemCount totalItemCount, Slice<?> slice) {
        // Fake numbers because we lost page context in domain-layer
        var pageMetadata = new PageMetadata(limit, 0, totalItemCount.count());
        var cursorMetadata = getCursorPageMetadata(slice);
        return new ItemCountPageMetadata(pageMetadata, totalItemCount, cursorMetadata);
    }

    private static CursorPageMetadata getCursorPageMetadata(Slice<?> slice) {
        var nextCursor = slice.next()
                .filter(EncodedCursorPagination.class::isInstance)
                .map(EncodedCursorPagination.class::cast)
                .map(EncodedCursorPagination::getCursor)
                .orElse(null);
        var prevCursor = slice.previous()
                .filter(EncodedCursorPagination.class::isInstance)
                .map(EncodedCursorPagination.class::cast)
                .map(EncodedCursorPagination::getCursor)
                .orElse(null);
        return new CursorPageMetadata(prevCursor, nextCursor);
    }

    public record EntityContext(
            Application application,
            EntityName entityName,
            UserLocales userLocales,
            LinkFactoryProvider linkFactoryProvider,
            MultiValueMap<String, String> params,
            @With EncodedCursorPagination pagination,
            Long currentRevisionNumber
    ) {
        HalFormsTemplateGenerator templateGenerator() {
            return new HalFormsTemplateGenerator(application, userLocales, linkFactoryProvider);
        }
    }

    @RequiredArgsConstructor
    private static class EntityDataCollectionRepresentationModelEmbeddedWrapper implements EmbeddedWrapper {

        private final Collection<EntityDataRepresentationModel> contents;

        @Override
        public Optional<LinkRelation> getRel() {
            return Optional.of(IanaLinkRelations.ITEM);
        }

        @Override
        public boolean hasRel(LinkRelation rel) {
            return IanaLinkRelations.ITEM.isSameAs(rel);
        }

        @Override
        public boolean isCollectionValue() {
            return true;
        }

        @Override
        public Object getValue() {
            return contents;
        }

        @Override
        public Class<?> getRelTargetType() {
            return EntityDataRepresentationModel.class;
        }
    }
}
