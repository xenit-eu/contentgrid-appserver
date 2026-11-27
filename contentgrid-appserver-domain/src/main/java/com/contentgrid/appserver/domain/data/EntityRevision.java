package com.contentgrid.appserver.domain.data;

import java.time.Instant;
import lombok.NonNull;
import lombok.Value;

/**
 * One readable revision of an entity, with its historical data and the server generated revision metadata.
 */
@Value
public class EntityRevision {

    /**
     * The entity data of the historical state of this revision
     */
    @NonNull
    EntityInstance entity;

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
