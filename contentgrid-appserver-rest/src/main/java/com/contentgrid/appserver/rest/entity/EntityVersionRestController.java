package com.contentgrid.appserver.rest.entity;

import com.contentgrid.appserver.application.model.Application;
import com.contentgrid.appserver.application.model.Entity;
import com.contentgrid.appserver.application.model.i18n.UserLocales;
import com.contentgrid.appserver.application.model.values.AttributeName;
import com.contentgrid.appserver.application.model.values.PathSegmentName;
import com.contentgrid.appserver.domain.ContentApi;
import com.contentgrid.appserver.domain.DatamodelApi;
import com.contentgrid.appserver.domain.authorization.AuthorizationContext;
import com.contentgrid.appserver.domain.data.EntityRevision;
import com.contentgrid.appserver.domain.paging.cursor.EncodedCursorPagination;
import com.contentgrid.appserver.domain.values.EntityId;
import com.contentgrid.appserver.domain.values.EntityIdentity;
import com.contentgrid.appserver.domain.values.EntityRequest;
import com.contentgrid.appserver.query.engine.api.data.SortData;
import com.contentgrid.appserver.query.engine.api.exception.EntityIdNotFoundException;
import com.contentgrid.appserver.rest.entity.assembler.EntityDataRepresentationModel;
import com.contentgrid.appserver.rest.entity.assembler.EntityDataRepresentationModelAssembler;
import com.contentgrid.appserver.rest.entity.assembler.EntityVersionRepresentationModel;
import com.contentgrid.appserver.rest.entity.assembler.EntityVersionRepresentationModelAssembler;
import com.contentgrid.appserver.rest.exception.ContentNotFoundException;
import com.contentgrid.appserver.rest.hal.links.factory.LinkFactoryProvider;
import com.contentgrid.appserver.rest.mapping.SpecializedOnEntity;
import com.contentgrid.appserver.rest.mapping.SpecializedOnPropertyType;
import com.contentgrid.appserver.rest.mapping.SpecializedOnPropertyType.PropertyType;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.hateoas.CollectionModel;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

/**
 * Serves the read-only version history of an opted-in entity and the metadata and files of its historical revisions.
 * <p>
 * Everything is authorized through the entity's normal read predicate, applied to the current item and to the
 * historical snapshot separately. A revision the caller may not read is reported as not found, so a denied revision
 * does not reveal that it exists. There are no write endpoints here: the version numbers are assigned by the write
 * path of the current item.
 */
@RestController
@SpecializedOnEntity(entityPathVariable = "entityName")
@RequestMapping("/{entityName}/{id}/" + Application.VERSION_HISTORY_PATH_SEGMENT)
@RequiredArgsConstructor
public class EntityVersionRestController {

    private final DatamodelApi datamodelApi;
    private final ContentApi contentApi;
    private final EntityDataRepresentationModelAssembler assembler;
    private final EntityVersionRepresentationModelAssembler versionAssembler;

    /**
     * Lists the revisions of one entity that the caller may read, newest first.
     */
    @GetMapping
    public CollectionModel<EntityVersionRepresentationModel> listVersions(
            Application application,
            @PathVariable PathSegmentName entityName,
            @PathVariable EntityId id,
            EncodedCursorPagination pagination,
            AuthorizationContext authorizationContext,
            UserLocales userLocales,
            LinkFactoryProvider linkFactoryProvider
    ) {
        var entity = getVersionedEntityOrThrow(application, entityName, id);
        var request = EntityRequest.forEntity(entity.getName(), id);
        var identity = EntityIdentity.forEntity(entity.getName(), id);

        var slice = datamodelApi.findRevisions(application, request, pagination, authorizationContext);

        var context = assembler.context(application, entity.getName(), userLocales, linkFactoryProvider);
        var currentRevisionNumber = findCurrentRevisionNumber(application, request, authorizationContext);

        return versionAssembler.toCollectionModel(slice, identity, currentRevisionNumber, context);
    }

    /**
     * Serves the metadata and the links of one historical revision. The links to the content attributes point at the
     * files of that revision.
     */
    @GetMapping("/{revisionNumber}")
    public ResponseEntity<EntityDataRepresentationModel> getVersion(
            Application application,
            @PathVariable PathSegmentName entityName,
            @PathVariable EntityId id,
            @PathVariable long revisionNumber,
            AuthorizationContext authorizationContext,
            UserLocales userLocales,
            LinkFactoryProvider linkFactoryProvider
    ) {
        var entity = getVersionedEntityOrThrow(application, entityName, id);

        var revision = datamodelApi.findRevision(application, EntityRequest.forEntity(entity.getName(), id),
                        revisionNumber, authorizationContext)
                .orElseThrow(() -> new EntityIdNotFoundException(entity.getName(), id));

        var context = assembler.context(application, entity.getName(), userLocales, linkFactoryProvider);

        return ResponseEntity.ok()
                .body(assembler.toHistoricalModel(revision, context));
    }

    /**
     * Serves the bytes of one content attribute of one historical revision.
     */
    @GetMapping("/{revisionNumber}/content/{propertyName}")
    @SpecializedOnPropertyType(type = PropertyType.CONTENT_ATTRIBUTE, entityPathVariable = "entityName",
            propertyPathVariable = "propertyName")
    public ResponseEntity<Resource> getVersionContent(
            @RequestHeader HttpHeaders httpHeaders,
            Application application,
            @PathVariable PathSegmentName entityName,
            @PathVariable EntityId id,
            @PathVariable long revisionNumber,
            @PathVariable PathSegmentName propertyName,
            AuthorizationContext authorizationContext
    ) {
        var content = findVersionContent(application, entityName, id, revisionNumber, propertyName,
                authorizationContext);

        return ContentResponses.toResponse(content, ContentResponses.parseRanges(httpHeaders), null);
    }

    /**
     * Same as {@link #getVersionContent}, but without retrieving the file from the content store.
     */
    @RequestMapping(value = "/{revisionNumber}/content/{propertyName}", method = {RequestMethod.HEAD})
    @SpecializedOnPropertyType(type = PropertyType.CONTENT_ATTRIBUTE, entityPathVariable = "entityName",
            propertyPathVariable = "propertyName")
    public ResponseEntity<Resource> headVersionContent(
            @RequestHeader HttpHeaders httpHeaders,
            Application application,
            @PathVariable PathSegmentName entityName,
            @PathVariable EntityId id,
            @PathVariable long revisionNumber,
            @PathVariable PathSegmentName propertyName,
            AuthorizationContext authorizationContext
    ) {
        var response = getVersionContent(httpHeaders, application, entityName, id, revisionNumber, propertyName,
                authorizationContext);

        return ContentResponses.withoutBody(response);
    }

    private ContentApi.Content findVersionContent(
            Application application,
            PathSegmentName entityName,
            EntityId id,
            long revisionNumber,
            PathSegmentName propertyName,
            AuthorizationContext authorizationContext
    ) {
        var entity = getVersionedEntityOrThrow(application, entityName, id);
        AttributeName attributeName = entity.getContentByPathSegment(propertyName).orElseThrow().getName();

        // A revision the caller may not read is not distinguishable from a revision that does not exist
        return contentApi.findRevision(application, entity.getName(), id, revisionNumber, attributeName,
                        authorizationContext)
                .orElseThrow(() -> new ContentNotFoundException(
                        EntityIdentity.forEntity(entity.getName(), id),
                        attributeName
                ));
    }

    private Entity getVersionedEntityOrThrow(Application application, PathSegmentName entityName, EntityId id) {
        var entity = application.getEntityByPathSegment(entityName).orElseThrow();
        if (!entity.isVersioningEnabled()) {
            // An entity without versioning has no history to expose
            throw new EntityIdNotFoundException(entity.getName(), id);
        }
        return entity;
    }

    /**
     * Resolves the revision that matches the current state of the entity, which is the newest revision the caller may
     * read: the current state is readable whenever the current item is readable.
     */
    private Optional<Long> findCurrentRevisionNumber(Application application, EntityRequest request,
            AuthorizationContext authorizationContext) {
        return datamodelApi.findRevisions(application, request, new EncodedCursorPagination(null, 1, SortData.unsorted()),
                        authorizationContext)
                .getContent()
                .stream()
                .map(EntityRevision::getRevisionNumber)
                .findFirst();
    }
}
