package com.contentgrid.appserver.domain.data;

import com.contentgrid.appserver.application.model.attributes.ContentAttribute;
import com.contentgrid.appserver.application.model.propertypath.AttributePath;
import com.contentgrid.appserver.domain.data.DataEntry.MapDataEntry;
import com.contentgrid.appserver.domain.data.DataEntry.PlainDataEntry;
import com.contentgrid.appserver.domain.values.EntityIdentity;
import com.contentgrid.appserver.domain.values.version.Version;
import java.util.Collection;
import java.util.Optional;
import java.util.SequencedMap;
import java.util.Set;

public interface EntityInstance {

    EntityIdentity getIdentity();

    SequencedMap<String, PlainDataEntry> getData();

    Collection<EntityLinkData> getLinks();

    Optional<Version> getContentVersion(ContentAttribute contentAttribute);

    /**
     * The HAL-FORMS action labels whose template permission was projected as true for this entity instance.
     * This is representation metadata, not part of the entity data.
     */
    default Set<String> getAllowedTemplateActions() {
        return Set.of();
    }

    default boolean hasContent(AttributePath attributePath) {
        // Content data is only mapped to a map when content is present, otherwise it is null
        return getData().get(attributePath.getFirst().getValue()) instanceof MapDataEntry;
    }
}
