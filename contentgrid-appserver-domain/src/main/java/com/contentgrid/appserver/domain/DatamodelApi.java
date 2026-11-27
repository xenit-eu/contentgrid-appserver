package com.contentgrid.appserver.domain;

import com.contentgrid.appserver.application.model.Application;
import com.contentgrid.appserver.application.model.Entity;
import com.contentgrid.appserver.application.model.relations.Relation;
import com.contentgrid.appserver.application.model.values.EntityName;
import com.contentgrid.appserver.domain.authorization.AuthorizationContext;
import com.contentgrid.appserver.domain.data.EntityInstance;
import com.contentgrid.appserver.domain.data.EntityRevision;
import com.contentgrid.appserver.domain.data.InvalidPropertyDataException;
import com.contentgrid.appserver.domain.data.RelationTarget;
import com.contentgrid.appserver.domain.data.RequestInputData;
import com.contentgrid.appserver.domain.paging.ResultSlice;
import com.contentgrid.appserver.domain.paging.RevisionSlice;
import com.contentgrid.appserver.domain.paging.cursor.CursorCodec.CursorDecodeException;
import com.contentgrid.appserver.domain.paging.cursor.EncodedCursorPagination;
import com.contentgrid.appserver.domain.values.EntityId;
import com.contentgrid.appserver.domain.values.EntityRequest;
import com.contentgrid.appserver.domain.values.RelationRequest;
import com.contentgrid.appserver.query.engine.api.exception.EntityIdNotFoundException;
import com.contentgrid.appserver.query.engine.api.exception.InvalidThunkExpressionException;
import com.contentgrid.appserver.query.engine.api.exception.QueryEngineException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.NonNull;

/**
 * The Datamodel API is the primary entrypoint for interacting with the data that lives in the application.
 * Primarily it relays operations to the QueryEngine, with arguments slightly transformed; as well as to the Content
 * service.
 */
public interface DatamodelApi {

    /**
     * Finds all entities that match the given params.
     *
     * @param application the application context
     * @param entity the entity type to query
     * @param params the parameters to filter entities
     * @param pagination pagination parameters for the query
     * @return a slice of entities matching the criteria
     * @throws QueryEngineException if an error occurs during the query operation
     */
    ResultSlice findAll(@NonNull Application application, @NonNull Entity entity, @NonNull Map<String, List<String>> params,
            @NonNull EncodedCursorPagination pagination,
            @NonNull AuthorizationContext authorizationContext)
            throws InvalidThunkExpressionException, CursorDecodeException;

    /**
     * Finds an entity that matches the given id.
     *
     * @param application the application context
     * @param entityRequest the identity of the entity to query
     * @return an Optional containing the entity data if found, empty otherwise
     */
    Optional<? extends EntityInstance> findById(@NonNull Application application, @NonNull EntityRequest entityRequest, @NonNull AuthorizationContext authorizationContext);

    /**
     * Finds the revisions of an entity that the caller may read, newest first.
     * <p>
     * A revision is only part of the result when the caller may read both the current item and the historical state of
     * that revision. Revisions of an entity without versioning are never exposed.
     *
     * @param application the application context
     * @param entityRequest the identity of the entity to query
     * @param pagination pagination parameters for the query
     * @param authorizationContext the authorization predicate and user information
     * @return a slice of readable revisions, newest first
     * @throws CursorDecodeException when the cursor of the pagination can not be decoded
     */
    RevisionSlice findRevisions(@NonNull Application application, @NonNull EntityRequest entityRequest,
            @NonNull EncodedCursorPagination pagination, @NonNull AuthorizationContext authorizationContext)
            throws CursorDecodeException;

    /**
     * Finds a single revision of an entity, when the caller may read both the current item and that revision.
     *
     * @param application the application context
     * @param entityRequest the identity of the entity to query
     * @param revisionNumber the number of the revision to query
     * @param authorizationContext the authorization predicate and user information
     * @return an Optional containing the revision if it is readable, empty otherwise
     */
    Optional<EntityRevision> findRevision(@NonNull Application application, @NonNull EntityRequest entityRequest,
            long revisionNumber, @NonNull AuthorizationContext authorizationContext);

    /**
     * Creates an entity with the given data and relations.
     *
     * @param application the application context
     * @param entityName the name of the entity to update
     * @param data the data for the new entity
     * @return the value of the primary key for the newly created entity
     * @throws QueryEngineException if an error occurs during the create operation
     * @throws InvalidPropertyDataException when any part of the {@code data} is not valid
     */
    EntityInstance create(@NonNull Application application, @NonNull EntityName entityName, @NonNull RequestInputData data,
            @NonNull AuthorizationContext authorizationContext
    )
            throws QueryEngineException, InvalidPropertyDataException;

    /**
     * Updates an entity with the given data. Fully replaces the existing data in the entity with the given data.
     *
     * @param application the application context
     * @param entityRequest the identity of the entity to query
     * @param data the updated data for the entity
     * @throws QueryEngineException if an error occurs during the update operation
     * @throws InvalidPropertyDataException when any part of the {@code data} is not valid
     */
    default EntityInstance update(@NonNull Application application, @NonNull EntityRequest entityRequest,
            @NonNull RequestInputData data,
            @NonNull AuthorizationContext authorizationContext
    )
            throws QueryEngineException, InvalidPropertyDataException {
        var original = findById(application, entityRequest, authorizationContext)
                .orElseThrow(() -> new EntityIdNotFoundException(entityRequest));
        return update(application, original, data, authorizationContext);
    }

    /**
     * Updates an entity with the given data. Fully replaces the existing data in the entity with the given data.
     *
     * @param application the application context
     * @param original the original data of the entity to update
     * @param data the updated data for the entity
     * @throws QueryEngineException if an error occurs during the update operation
     * @throws InvalidPropertyDataException when any part of the {@code data} is not valid
     */
    EntityInstance update(@NonNull Application application, @NonNull EntityInstance original,
            @NonNull RequestInputData data,
            @NonNull AuthorizationContext authorizationContext
    )
            throws QueryEngineException, InvalidPropertyDataException;

    /**
     * Updates an entity with the given data. Replaces only the attributes present in the given data, other attributes
     * keep their previous value.
     *
     * @param application the application context
     * @param entityRequest the identity of the entity to query
     * @param data the updated data for the entity
     * @throws QueryEngineException if an error occurs during the update operation
     * @throws InvalidPropertyDataException when any part of the {@code data} is not valid
     */
    default EntityInstance updatePartial(@NonNull Application application, @NonNull EntityRequest entityRequest,
            @NonNull RequestInputData data,
            @NonNull AuthorizationContext authorizationContext
    )
            throws QueryEngineException, InvalidPropertyDataException {
        var original = findById(application, entityRequest, authorizationContext)
                .orElseThrow(() -> new EntityIdNotFoundException(entityRequest));
        return updatePartial(application, original, data, authorizationContext);
    }

    /**
     * Updates an entity with the given data. Replaces only the attributes present in the given data, other attributes
     * keep their previous value.
     *
     * @param application the application context
     * @param original the original data of the entity to update
     * @param data the updated data for the entity
     * @throws QueryEngineException if an error occurs during the update operation
     * @throws InvalidPropertyDataException when any part of the {@code data} is not valid
     */
    EntityInstance updatePartial(@NonNull Application application, @NonNull EntityInstance original,
            @NonNull RequestInputData data,
            @NonNull AuthorizationContext authorizationContext
    )
            throws QueryEngineException, InvalidPropertyDataException;

    /**
     * Deletes the entity with the given id.
     *
     * @param application the application context
     * @param entityRequest the id of the entity to query
     * @return the entity data that was deleted
     * @throws EntityIdNotFoundException if there's no id with this entity
     */
    EntityInstance deleteEntity(@NonNull Application application, @NonNull EntityRequest entityRequest, @NonNull AuthorizationContext authorizationContext) throws EntityIdNotFoundException;

    /**
     * Determines whether the given source and target entities are linked by the specified relation.
     *
     * @param application the application context
     * @param relation the relation type to check
     * @param sourceId the primary key of the source entity
     * @param targetId the primary key of the target entity
     * @return true if the entities are linked, false otherwise
     * @throws QueryEngineException if an error occurs during the check operation
     */
    default boolean hasRelationTarget(@NonNull Application application, @NonNull Relation relation, @NonNull EntityId sourceId, @NonNull EntityId targetId, @NonNull AuthorizationContext authorizationContext) throws QueryEngineException {
        return hasRelationTarget(application, RelationRequest.forRelation(
                relation.getSourceEndPoint().getEntity(),
                sourceId,
                relation.getSourceEndPoint().getName()
        ), targetId, authorizationContext);
    }

    boolean hasRelationTarget(@NonNull Application application, @NonNull RelationRequest relation, @NonNull EntityId targetId, @NonNull AuthorizationContext authorizationContext) throws QueryEngineException;

    /**
     * Returns the target entity id that is linked with the entity having the given id.
     * This operation can only be used for many-to-one or one-to-one relationships.
     *
     * @param application the application context
     * @param relation the *-to-one relation to query
     * @param id the primary key of the source entity
     * @return optional with the linked target entity, empty otherwise
     * @throws QueryEngineException if an error occurs during the query operation
     */
    default Optional<EntityId> findRelationTarget(@NonNull Application application, @NonNull Relation relation, @NonNull EntityId id, @NonNull AuthorizationContext authorizationContext) throws QueryEngineException {
        return findRelationTarget(
                application,
                RelationRequest.forRelation(
                        relation.getSourceEndPoint().getEntity(),
                        id,
                        relation.getSourceEndPoint().getName()
                ), authorizationContext
        ).map(rt -> rt.getTargetEntityIdentity().getEntityId());
    }

    Optional<RelationTarget> findRelationTarget(@NonNull Application application, @NonNull RelationRequest relation, @NonNull AuthorizationContext authorizationContext) throws QueryEngineException;

    /**
     * Link the target entity id with the given source id.
     * This operation can only be used for many-to-one or one-to-one relationships.
     *
     * @param application the application context
     * @param relation the relation to set
     * @param targetId the primary key of the target entity to link
     * @param authorizationContext the authorization predicate and user information
     * @return the updated target entity
     * @throws QueryEngineException if an error occurs during the set operation
     */
    RelationTarget setRelation(@NonNull Application application, @NonNull RelationRequest relation, @NonNull EntityId targetId, @NonNull AuthorizationContext authorizationContext) throws QueryEngineException;

    /**
     * Removes all links from the entity with the given id for the specified relation.
     *
     * @param application the application context
     * @param relation the relation for which to remove links
     * @throws QueryEngineException if an error occurs during the unset operation
     */
    void deleteRelation(@NonNull Application application, @NonNull RelationRequest relation, @NonNull AuthorizationContext authorizationContext) throws QueryEngineException;

    /**
     * Adds the target entity links to the entity with the given id.
     * This operation can only be used for many-to-many or one-to-many relationships.
     *
     * @param application the application context
     * @param relation the relation to add links to
     * @param targetIds the primary keys of the target entities to link
     * @throws QueryEngineException if an error occurs during the add operation
     */
    void addRelationItems(@NonNull Application application, @NonNull RelationRequest relation, @NonNull Set<EntityId> targetIds, @NonNull AuthorizationContext authorizationContext) throws QueryEngineException;

    /**
     * Removes the target entity links from the entity with the given id.
     * This operation can only be used for many-to-many or one-to-many relationships.
     *
     * @param application the application context
     * @param relation the relation to remove links from
     * @param targetIds the primary keys of the target entities to unlink
     * @throws QueryEngineException if an error occurs during the remove operation
     */
    void removeRelationItems(@NonNull Application application, @NonNull RelationRequest relation, @NonNull Set<EntityId> targetIds, @NonNull AuthorizationContext authorizationContext) throws QueryEngineException;

    /**
     * Unlink the given target id from the given source id of the given relation.
     * This operation can only be used for many-to-many or one-to-many relationships.
     *
     * @param application the application context
     * @param relation the relation to remove an item from
     * @param targetId the primary key of the target entity
     * @throws QueryEngineException if an error occurs during the remove operation
     */
    default void removeRelationItem(@NonNull Application application, @NonNull RelationRequest relation, @NonNull EntityId targetId, @NonNull AuthorizationContext authorizationContext) throws QueryEngineException {
        removeRelationItems(application, relation, Set.of(targetId), authorizationContext);
    }

}
