package com.contentgrid.appserver.rest.entity.assembler;

import com.contentgrid.appserver.application.model.Application;
import com.contentgrid.appserver.application.model.Entity;
import com.contentgrid.appserver.application.model.i18n.UserLocales;
import com.contentgrid.appserver.application.model.links.LinkIdentity.NamedLink;
import com.contentgrid.appserver.application.model.values.EntityName;
import com.contentgrid.appserver.domain.data.EntityInstance;
import com.contentgrid.appserver.domain.paging.ResultSlice;
import com.contentgrid.appserver.domain.paging.cursor.EncodedCursorPagination;
import com.contentgrid.appserver.domain.values.RelationIdentity;
import com.contentgrid.appserver.rest.VersionConstraintArgumentResolver;
import com.contentgrid.appserver.rest.entity.assembler.EntityDataRepresentationModelAssembler.EntityContext;
import com.contentgrid.appserver.rest.hal.forms.HalFormsTemplateGenerator;
import com.contentgrid.appserver.rest.hal.links.ContentGridLinkRelations;
import com.contentgrid.appserver.rest.hal.links.EtagLink;
import com.contentgrid.appserver.rest.hal.links.factory.LinkFactoryProvider;
import com.contentgrid.appserver.rest.hal.links.factory.LinkFactoryProvider.CollectionParameters;
import com.contentgrid.appserver.rest.hal.serializer.RenderAsLinkRelation;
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
        var templateActions = context.templateActions(entityData);

        var model = EntityDataRepresentationModel.from(entityData);
        var selfLink = context.linkFactoryProvider()
                .toItem(entityData.getIdentity())
                .withSelfRel();

        var entityEtag = versionConstraintArgumentResolver.convert(entityData.getIdentity().getVersion());

        model.add(entityEtag != null ? new EtagLink(selfLink, entityEtag.toString()) : selfLink);

        for (var relation : context.application().getRelationsForSourceEntity(entity)) {
            if (relation.getSourceEndPoint().getLinkName() != null && relation.getSourceEndPoint().getPathSegment() != null) {
                var relationIdentity = RelationIdentity.forRelation(entity.getName(), id, relation.getSourceEndPoint().getName());
                model.add(context.linkFactoryProvider().toRelation(relationIdentity).orElseThrow().withRel(ContentGridLinkRelations.RELATION))
                        .addTemplates(context.templateGenerator().generateRelationTemplates(relationIdentity, templateActions));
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
        return model.addTemplates(context.templateGenerator()
                .generateItemTemplates(entity.getName(), entityData::hasContent, templateActions));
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

    public RepresentationModelAssembler<EntityInstance, EntityDataRepresentationModel> withContext(Application application, EntityName entityName, UserLocales userLocales, LinkFactoryProvider linkFactoryProvider) {
        return withContext(application, entityName, userLocales, linkFactoryProvider, MultiValueMap.fromSingleValue(Map.of()), null, false);
    }

    public RepresentationModelAssembler<EntityInstance, EntityDataRepresentationModel> withContext(
            Application application,
            EntityName entityName,
            UserLocales userLocales,
            LinkFactoryProvider linkFactoryProvider,
            boolean restrictTemplates
    ) {
        return withContext(application, entityName, userLocales, linkFactoryProvider, MultiValueMap.fromSingleValue(Map.of()), null, restrictTemplates);
    }

    public RepresentationModelAssembler<EntityInstance, EntityDataRepresentationModel> withContext(
            Application application,
            EntityName entityName,
            UserLocales userLocales,
            LinkFactoryProvider linkFactoryProvider,
            MultiValueMap<String, String> params,
            EncodedCursorPagination pagination
    ) {
        return withContext(application, entityName, userLocales, linkFactoryProvider, params, pagination, false);
    }

    public RepresentationModelAssembler<EntityInstance, EntityDataRepresentationModel> withContext(
            Application application,
            EntityName entityName,
            UserLocales userLocales,
            LinkFactoryProvider linkFactoryProvider,
            MultiValueMap<String, String> params,
            EncodedCursorPagination pagination,
            boolean restrictTemplates
    ) {
        return withContext(new EntityContext(
                application,
                entityName,
                userLocales,
                linkFactoryProvider,
                params,
                pagination,
                restrictTemplates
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

    private ItemCountPageMetadata getPageMetadata(ResultSlice slice) {
        int limit = slice.getLimit() != null ? slice.getLimit() : slice.getSize();
        // Fake numbers because we lost page context in domain-layer
        var pageMetadata = new PageMetadata(limit, 0, slice.getTotalItemCount().count());
        var cursorMetadata = getCursorPageMetadata(slice);
        return new ItemCountPageMetadata(pageMetadata, slice.getTotalItemCount(), cursorMetadata);
    }

    private CursorPageMetadata getCursorPageMetadata(ResultSlice slice) {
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
            boolean restrictTemplates
    ) {
        HalFormsTemplateGenerator templateGenerator() {
            return new HalFormsTemplateGenerator(application, userLocales, linkFactoryProvider);
        }

        ItemTemplateActions templateActions(EntityInstance entityData) {
            return restrictTemplates
                    ? ItemTemplateActions.restrictedTo(entityData.getAllowedTemplateActions())
                    : ItemTemplateActions.unrestricted();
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
