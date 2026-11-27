package com.contentgrid.appserver.query.engine.api.data;

import java.util.List;
import lombok.Builder;
import lombok.Singular;
import lombok.Value;

/**
 * A page of {@link EntityRevisionData} of a single entity, in descending revision number order.
 */
@Value
@Builder
public class RevisionSliceData {

    @Singular
    List<EntityRevisionData> revisions;
}
