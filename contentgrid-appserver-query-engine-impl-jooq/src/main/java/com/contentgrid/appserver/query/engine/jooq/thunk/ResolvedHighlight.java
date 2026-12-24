package com.contentgrid.appserver.query.engine.jooq.thunk;

import com.contentgrid.appserver.application.model.values.EntityName;
import org.jooq.Field;

/**
 * A highlight that can be selected for each row of the root entity.
 *
 * @param field with the marked text of the attribute, or, when {@code relatedEntity} is set, a multiset of
 *         (related entity id, marked text) rows for the related entities that match
 * @param relatedEntity the entity at the end of the relation path, or {@code null} for an attribute of the root entity
 */
public record ResolvedHighlight(Field<?> field, EntityName relatedEntity) {
}
