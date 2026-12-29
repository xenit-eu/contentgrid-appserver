package com.contentgrid.appserver.query.engine.api.data;

import com.contentgrid.appserver.domain.values.EntityIdentity;
import java.util.List;

/**
 * @param contextItem the related entity the context was taken from, or {@code null} when the match is on an attribute
 *         of the entity itself
 */
public record MatchContext(
        String context,
        int contextStart,
        Integer contextEnd,
        List<Range> highlights,
        EntityIdentity contextItem
) {
}
