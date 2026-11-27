package com.contentgrid.appserver.rest.entity.assembler;

import com.contentgrid.appserver.domain.data.EntityRevision;
import java.time.Instant;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NonNull;
import org.springframework.hateoas.RepresentationModel;

/**
 * One entry of the version history collection of a versioned entity.
 * <p>
 * The entry only carries the revision metadata; the metadata and the files of that revision are served by the
 * historical item that its {@code self} link points to.
 */
@Getter
@EqualsAndHashCode(callSuper = true)
public class EntityVersionRepresentationModel extends RepresentationModel<EntityVersionRepresentationModel> {

    private final long revisionNumber;

    @NonNull
    private final String label;

    @NonNull
    private final Instant createdAt;

    private EntityVersionRepresentationModel(long revisionNumber, @NonNull String label, @NonNull Instant createdAt) {
        this.revisionNumber = revisionNumber;
        this.label = label;
        this.createdAt = createdAt;
    }

    public static EntityVersionRepresentationModel from(@NonNull EntityRevision revision) {
        return new EntityVersionRepresentationModel(
                revision.getRevisionNumber(),
                revision.getLabel(),
                revision.getCreatedAt()
        );
    }
}
