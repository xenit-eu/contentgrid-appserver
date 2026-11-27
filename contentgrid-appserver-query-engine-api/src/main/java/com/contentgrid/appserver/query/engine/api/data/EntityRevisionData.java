package com.contentgrid.appserver.query.engine.api.data;

import java.time.Instant;
import lombok.NonNull;
import lombok.Value;

/**
 * The data of one revision of an entity, taken from the historical state instead of the current state.
 * <p>
 * The revision number is independent of the entity version (ETag) in the identity of {@link #getEntity()}: revisions
 * are numbered, versions identify a concurrency state.
 */
@Value
public class EntityRevisionData {

    /**
     * The entity data of the historical state
     */
    @NonNull
    EntityData entity;

    /**
     * The number of the revision, positive and increasing per entity
     */
    long revisionNumber;

    /**
     * The server generated label describing the change that created this revision
     */
    @NonNull
    String label;

    /**
     * The server generated time at which this revision was created
     */
    @NonNull
    Instant createdAt;
}
