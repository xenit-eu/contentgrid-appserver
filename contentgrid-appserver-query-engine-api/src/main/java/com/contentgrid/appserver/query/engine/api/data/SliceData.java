package com.contentgrid.appserver.query.engine.api.data;

import java.util.List;
import java.util.Map;

import com.contentgrid.appserver.domain.values.EntityId;
import lombok.Builder;
import lombok.Singular;
import lombok.Value;

@Value
@Builder
public class SliceData {

    @Singular
    List<EntityData> entities;

    // Empty unless highlights were requested. Entities without a match have no entry.
    @Singular
    Map<EntityId, List<HighlightResult>> highlights;
}
