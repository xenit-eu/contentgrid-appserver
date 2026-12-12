package com.contentgrid.appserver.query.engine.api;

import com.contentgrid.appserver.application.model.Application;
import com.contentgrid.appserver.application.model.Entity;
import com.contentgrid.appserver.domain.values.EntityId;
import com.contentgrid.appserver.domain.values.EntityRequest;
import com.contentgrid.appserver.domain.values.ItemCount;
import com.contentgrid.appserver.domain.values.RelationRequest;
import com.contentgrid.appserver.query.engine.api.data.EntityCreateData;
import com.contentgrid.appserver.query.engine.api.data.EntityData;
import com.contentgrid.appserver.query.engine.api.data.QueryPageData;
import com.contentgrid.appserver.query.engine.api.data.SliceData;
import com.contentgrid.appserver.query.engine.api.data.SortData;
import com.contentgrid.appserver.query.engine.api.exception.QueryEngineException;
import com.contentgrid.thunx.predicates.model.ThunkExpression;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.NonNull;

/**
 * The QueryEngine interface defines operations for querying and manipulating entities
 * and their relationships within a ContentGrid application.
 * <p>
 * This interface provides methods for:
 * <ul>
 *   <li>Finding and retrieving entities</li>
 *   <li>Creating, updating, and deleting entities</li>
 *   <li>Managing relationships between entities</li>
 * </ul>
 * <p>
 * Implementations of this interface handle the underlying database operations
 * and data conversions necessary to support these operations.
 */
public interface QueryEngine {

    /**
     * Finds all entities that match the given expression.
     *
     * @param application the application context
     * @param entity the entity type to query
     * @param expression the predicate expression to filter entities
     * @param sortData sorting parameters for the query
     * @param page pagination parameters for the query
     * @return a slice of entities matching the criteria
     * @throws QueryEngineException if an error occurs during the query operation
     */
    SliceData findAll(@NonNull Application application, @NonNull Entity entity, @NonNull ThunkExpression<Boolean> expression,
            SortData sortData, @NonNull QueryPageData page) throws QueryEngineException;

    /**
     * Finds all entities that match the given expression, projecting the labeled template permissions as row
     * metadata on each returned {@link EntityData}.
     * <p>
     * The default implementation delegates without projecting, so a query engine that does not support the
     * projection still answers the same entities; their allowed template actions are simply empty.
     *
     * @param templatePredicates the HAL-FORMS action labels and the permission predicate each label requires
     * @see #findAll(Application, Entity, ThunkExpression, SortData, QueryPageData)
     */
    default SliceData findAll(@NonNull Application application, @NonNull Entity entity,
            @NonNull ThunkExpression<Boolean> expression, SortData sortData, @NonNull QueryPageData page,
            @NonNull Map<String, ThunkExpression<Boolean>> templatePredicates) throws QueryEngineException {
        return findAll(application, entity, expression, sortData, page);
    }

    /**
     * Finds an entity that matches the requested identity
     *
     * @param application the application context
     * @param entityRequest the identity of the entity to query
     * @param permitReadPredicate predicate that has to pass for the entity to be allowed to be read
     * @return an Optional containing the entity data if found, empty otherwise
     */
    Optional<EntityData> findById(@NonNull Application application, @NonNull EntityRequest entityRequest,
            @NonNull ThunkExpression<Boolean> permitReadPredicate)
            throws QueryEngineException;

    /**
     * Finds an entity that matches the requested identity, projecting the labeled template permissions as row
     * metadata on the returned {@link EntityData}.
     * <p>
     * The default implementation delegates without projecting, so a query engine that does not support the
     * projection still answers the same entity; its allowed template actions are simply empty.
     *
     * @param templatePredicates the HAL-FORMS action labels and the permission predicate each label requires
     * @see #findById(Application, EntityRequest, ThunkExpression)
     */
    default Optional<EntityData> findById(@NonNull Application application, @NonNull EntityRequest entityRequest,
            @NonNull ThunkExpression<Boolean> permitReadPredicate,
            @NonNull Map<String, ThunkExpression<Boolean>> templatePredicates) throws QueryEngineException {
        return findById(application, entityRequest, permitReadPredicate);
    }

    /**
     * Creates an entity with the given data and relations.
     *
     * @param application the application context
     * @param data the data for the new entity
     * @param permitCreatePredicate predicate that has to pass for the entity to be allowed to be created
     * @return The entity data that was inserted
     * @throws QueryEngineException if an error occurs during the create operation
     */
    EntityData create(@NonNull Application application, @NonNull EntityCreateData data,
            @NonNull ThunkExpression<Boolean> permitCreatePredicate,
            @NonNull CreateEventConsumer createEventConsumer) throws QueryEngineException;

    /**
     * Creates an entity with the given data and relations, projecting the labeled template permissions as row
     * metadata on the returned {@link EntityData}.
     * <p>
     * The default implementation delegates without projecting, so a query engine that does not support the
     * projection still creates the same entity; its allowed template actions are simply empty.
     *
     * @param templatePredicates the HAL-FORMS action labels and the permission predicate each label requires
     * @see #create(Application, EntityCreateData, ThunkExpression, CreateEventConsumer)
     */
    default EntityData create(@NonNull Application application, @NonNull EntityCreateData data,
            @NonNull ThunkExpression<Boolean> permitCreatePredicate,
            @NonNull CreateEventConsumer createEventConsumer,
            @NonNull Map<String, ThunkExpression<Boolean>> templatePredicates) throws QueryEngineException {
        return create(application, data, permitCreatePredicate, createEventConsumer);
    }

    /**
     * Updates an entity with the given data.
     *
     * @param application the application context
     * @param data the updated data for the entity, must include the entity's id
     * @param permitUpdatePredicate predicate that has to pass for the entity to be allowed to be updated
     * @return Result of the update, including old and new entity data objects
     * @throws QueryEngineException if an error occurs during the update operation
     */
    UpdateResult update(@NonNull Application application, @NonNull EntityData data,
            @NonNull ThunkExpression<Boolean> permitUpdatePredicate,
            @NonNull UpdateEventConsumer updateEventConsumer) throws QueryEngineException;

    /**
     * Deletes the entity that matches the given identity
     *
     * @param application the application context
     * @param entityRequest the identity of the entity to delete
     * @param permitDeletePredicate predicate that has to pass for the entity to be allowed to be updated
     * @return The entity data that was deleted, if any was deleted
     * @throws QueryEngineException if an error occurs during the delete operation
     */
    Optional<EntityData> delete(@NonNull Application application, @NonNull EntityRequest entityRequest,
            @NonNull ThunkExpression<Boolean> permitDeletePredicate,
            @NonNull DeleteEventConsumer deleteEventConsumer)
            throws QueryEngineException;

    /**
     * Determines whether the given source and target entities are linked by the specified relation.
     *
     * @param application the application context
     * @param relationRequest the relation to check
     * @param targetId the primary key of the target entity
     * @param permitReadPredicate predicate that has to pass for the relation to be allowed to be read
     * @return true if the entities are linked, false otherwise
     * @throws QueryEngineException if an error occurs during the check operation
     */
    boolean isLinked(@NonNull Application application, @NonNull RelationRequest relationRequest, @NonNull EntityId targetId, @NonNull ThunkExpression<Boolean> permitReadPredicate) throws QueryEngineException;

    /**
     * Returns the target entity id that is linked with the entity having the given id.
     * This operation can only be used for many-to-one or one-to-one relationships.
     *
     * @param application the application context
     * @param relationRequest the *-to-one relation to query
     * @param permitReadPredicate predicate that has to pass for the relation to be allowed to be read
     * @return optional with the linked target entity, empty otherwise
     * @throws QueryEngineException if an error occurs during the query operation
     */
    Optional<EntityIdAndVersion> findTarget(@NonNull Application application, @NonNull RelationRequest relationRequest, @NonNull ThunkExpression<Boolean> permitReadPredicate) throws QueryEngineException;

    /**
     * Link the target entity id provided in data with the given source id.
     * This operation can only be used for many-to-one or one-to-one relationships.
     *
     * @param application the application context
     * @param relationRequest the *-to-one relation for which to set the link
     * @param targetId the primary key of the target entity
     * @param permitUpdatePredicate predicate that has to pass for the relation to be allowed to be updated
     * @param linkEventConsumer consumer that will be called after the link is set
     * @return the updated target entity
     * @throws QueryEngineException if an error occurs during the set operation
     */
    EntityIdAndVersion setLink(@NonNull Application application, @NonNull RelationRequest relationRequest, @NonNull EntityId targetId, @NonNull ThunkExpression<Boolean> permitUpdatePredicate, @NonNull LinkEventConsumer linkEventConsumer) throws QueryEngineException;

    /**
     * Removes all links from the entity with the given id for the specified relation.
     *
     * @param application the application context
     * @param relationRequest the relation type for which to remove links
     * @param permitUpdatePredicate predicate that has to pass for the relation to be allowed to be updated
     * @param unlinkEventConsumer consumer that will be called after the link is unset
     * @throws QueryEngineException if an error occurs during the unset operation
     */
    void unsetLink(@NonNull Application application, @NonNull RelationRequest relationRequest, @NonNull ThunkExpression<Boolean> permitUpdatePredicate, @NonNull UnlinkEventConsumer unlinkEventConsumer) throws QueryEngineException;

    /**
     * Adds the links provided in data to the entity with the given id.
     * This operation can only be used for many-to-many or one-to-many relationships.
     *
     * @param application the application context
     * @param relationRequest the *-to-many relation to add links to
     * @param targetIds the primary keys of the target entities
     * @param permitUpdatePredicate predicate that has to pass for the relation to be allowed to be updated
     * @param linkEventConsumer consumer that will be called after the links are added
     * @throws QueryEngineException if an error occurs during the add operation
     */
    void addLinks(@NonNull Application application, @NonNull RelationRequest relationRequest, @NonNull Set<EntityId> targetIds, @NonNull ThunkExpression<Boolean> permitUpdatePredicate, @NonNull LinkEventConsumer linkEventConsumer) throws QueryEngineException;

    /**
     * Removes the links provided in data from the entity with the given id.
     * This operation can only be used for many-to-many or one-to-many relationships.
     *
     * @param application the application context
     * @param relationRequest the *-to-many relation to remove links from
     * @param targetIds the primary keys of the target entities
     * @param permitUpdatePredicate predicate that has to pass for the relation to be allowed to be updated
     * @param unlinkEventConsumer consumer that will be called after the links are removed
     * @throws QueryEngineException if an error occurs during the remove operation
     */
    void removeLinks(@NonNull Application application, @NonNull RelationRequest relationRequest, @NonNull Set<EntityId> targetIds, @NonNull ThunkExpression<Boolean> permitUpdatePredicate, @NonNull UnlinkEventConsumer unlinkEventConsumer) throws QueryEngineException;

    /**
     * Counts how many entities exist that match the given expression.
     *
     * @param application the application context
     * @param entity the entity type to query
     * @param expression the predicate expression to filter entities
     * @return the amount of entities matching the criteria
     * @throws QueryEngineException if an error occurs during the query operation
     */
    ItemCount count(@NonNull Application application, @NonNull Entity entity, @NonNull ThunkExpression<Boolean> expression) throws QueryEngineException;
}
