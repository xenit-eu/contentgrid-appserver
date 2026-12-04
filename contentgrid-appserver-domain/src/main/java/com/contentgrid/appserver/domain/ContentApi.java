package com.contentgrid.appserver.domain;

import com.contentgrid.appserver.application.model.Application;
import com.contentgrid.appserver.application.model.values.AttributeName;
import com.contentgrid.appserver.application.model.values.EntityName;
import com.contentgrid.appserver.domain.authorization.AuthorizationContext;
import com.contentgrid.appserver.domain.data.DataEntry.FileDataEntry;
import com.contentgrid.appserver.domain.data.InvalidPropertyDataException;
import com.contentgrid.appserver.domain.values.EntityId;
import com.contentgrid.appserver.domain.values.version.Version;
import com.contentgrid.appserver.domain.values.version.VersionConstraint;
import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;
import lombok.NonNull;

public interface ContentApi {
    Optional<Content> find(
            @NonNull Application application,
            @NonNull EntityName entityName,
            @NonNull EntityId id,
            @NonNull AttributeName attributeName,
            @NonNull AuthorizationContext authorizationContext
    );

    /**
     * Finds the content of one historical revision of an entity.
     * <p>
     * The content is read from the snapshot of that revision, never from the current state of the entity. Only a
     * revision that the caller may read is returned: both the current item and the historical state have to pass the
     * entity's read policy.
     *
     * @param application the application context
     * @param entityName the name of the entity to read
     * @param id the id of the entity to read
     * @param revisionNumber the number of the revision to read
     * @param attributeName the name of the content attribute to read
     * @param authorizationContext the authorization predicate and user information
     * @return the content of the revision, or empty when the revision is not readable, does not exist or has no
     * content in that attribute
     */
    Optional<Content> findRevision(
            @NonNull Application application,
            @NonNull EntityName entityName,
            @NonNull EntityId id,
            long revisionNumber,
            @NonNull AttributeName attributeName,
            @NonNull AuthorizationContext authorizationContext
    );

    Content update(
            @NonNull Application application,
            @NonNull EntityName entityName,
            @NonNull EntityId id,
            @NonNull AttributeName attributeName,
            @NonNull VersionConstraint versionConstraint,
            @NonNull FileDataEntry file,
            @NonNull AuthorizationContext authorizationContext
    ) throws InvalidPropertyDataException;

    void delete(
            @NonNull Application application,
            @NonNull EntityName entityName,
            @NonNull EntityId id,
            @NonNull AttributeName attributeName,
            @NonNull VersionConstraint versionConstraint,
            @NonNull AuthorizationContext authorizationContext
    ) throws InvalidPropertyDataException;

    /**
     * Representation of a content object.
     * <p>
     * The stored content is not retrieved until {@link #getInputStream()} is called; all other information is retrieved from metadata
     */
    interface Content {

        /**
         * Create a new content object that only covers the byte-range between {@code start} and {@code endInclusive}
         * @param start The position of the first byte of the range
         * @param endInclusive The position of the last byte of the range (inclusive)
         * @return A new content object whose {@link #getInputStream()} is limited to the given range
         */
        Content withByteRange(long start, long endInclusive);

        /**
         * @return Description
         */
        String getDescription();

        String getFilename();

        long getLength();

        String getMimeType();

        InputStream getInputStream() throws IOException;

        Version getVersion();
    }

}
