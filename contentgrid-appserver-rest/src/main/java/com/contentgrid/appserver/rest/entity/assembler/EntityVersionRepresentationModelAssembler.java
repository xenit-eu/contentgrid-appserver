package com.contentgrid.appserver.rest.entity.assembler;

import com.contentgrid.appserver.domain.data.EntityRevision;
import com.contentgrid.appserver.domain.paging.RevisionSlice;
import com.contentgrid.appserver.domain.values.EntityIdentity;
import com.contentgrid.appserver.rest.entity.assembler.EntityDataRepresentationModelAssembler.EntityContext;
import com.contentgrid.appserver.rest.hal.links.ContentGridLinkRelations;
import com.contentgrid.hateoas.spring.pagination.SlicedResourcesAssembler;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.hateoas.CollectionModel;
import org.springframework.hateoas.Link;
import org.springframework.hateoas.LinkRelation;
import org.springframework.hateoas.PagedModel;
import org.springframework.hateoas.server.core.EmbeddedWrapper;
import org.springframework.stereotype.Component;

/**
 * Assembles the HAL version history collection of a versioned entity.
 * <p>
 * The collection embeds one {@link EntityVersionRepresentationModel} per readable revision, newest first, and
 * advertises which of them is the current state through the {@code cg:current-version} link. That link is present on
 * every page of the collection, so a client never has to derive the current revision from the highest visible number.
 */
@Component
@RequiredArgsConstructor
public class EntityVersionRepresentationModelAssembler {

    @NonNull
    private final SlicedResourcesAssembler<EntityRevision> slicedResourcesAssembler;

    public EntityVersionRepresentationModel toModel(@NonNull EntityRevision revision, @NonNull EntityIdentity identity,
            @NonNull EntityContext context) {
        return EntityVersionRepresentationModel.from(revision)
                .add(context.linkFactoryProvider()
                        .toVersion(identity, revision.getRevisionNumber())
                        .withSelfRel());
    }

    public CollectionModel<EntityVersionRepresentationModel> toCollectionModel(@NonNull RevisionSlice slice,
            @NonNull EntityIdentity identity, Optional<Long> currentRevisionNumber, @NonNull EntityContext context) {
        Link selfLink = context.linkFactoryProvider().toVersionHistory(identity).withSelfRel();

        var slicedModel = slicedResourcesAssembler.toModel(slice,
                revision -> toModel(revision, identity, context), Optional.of(selfLink));

        int limit = slice.current().getLimit() != null ? slice.current().getLimit() : slice.getContent().size();
        var pageMetadata = EntityDataRepresentationModelAssembler.getPageMetadata(limit, slice.getTotalItemCount(),
                slice);

        // Add pageMetadata to slicedModel by wrapping it in a PagedModel
        var result = PagedModel.of(wrap(slicedModel.getContent()), pageMetadata, slicedModel.getLinks());
        currentRevisionNumber.ifPresent(revisionNumber -> result.add(context.linkFactoryProvider()
                .toVersion(identity, revisionNumber)
                .withRel(ContentGridLinkRelations.CURRENT_VERSION)));
        return result;
    }

    private Collection<EntityVersionRepresentationModel> wrap(Collection<EntityVersionRepresentationModel> content) {
        // Yes, this is casting to a type that it really isn't, but that's the only way to make spring hateoas
        // properly render the revision entries under the 'cg:version' relation of the _embedded object
        return (Collection) List.of(new EntityVersionCollectionRepresentationModelEmbeddedWrapper(content));
    }

    @RequiredArgsConstructor
    private static class EntityVersionCollectionRepresentationModelEmbeddedWrapper implements EmbeddedWrapper {

        private final Collection<EntityVersionRepresentationModel> contents;

        @Override
        public Optional<LinkRelation> getRel() {
            return Optional.of(ContentGridLinkRelations.VERSION);
        }

        @Override
        public boolean hasRel(LinkRelation rel) {
            return ContentGridLinkRelations.VERSION.isSameAs(rel);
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
            return EntityVersionRepresentationModel.class;
        }
    }
}
