package com.contentgrid.appserver.query.engine.api.exception;

import lombok.experimental.StandardException;

/**
 * Thrown when a versioned entity is written while its revision history is not available.
 * <p>
 * The history table and its baseline revision are created by bootstrap mode or by a deployment migration. When neither
 * provided them, the write is refused instead of silently dropping the revision.
 */
@StandardException
public class EntityHistoryUnavailableException extends QueryEngineException {

}
