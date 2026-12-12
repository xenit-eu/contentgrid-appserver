package com.contentgrid.appserver.domain;

import com.contentgrid.appserver.application.model.attributes.ContentAttribute;
import com.contentgrid.appserver.application.model.values.AttributeName;
import com.contentgrid.appserver.domain.data.DataEntry.PlainDataEntry;
import com.contentgrid.appserver.domain.data.EntityInstance;
import com.contentgrid.appserver.domain.data.EntityLinkData;
import com.contentgrid.appserver.domain.values.EntityIdentity;
import com.contentgrid.appserver.domain.values.version.Version;
import com.contentgrid.appserver.query.engine.api.data.AttributeData;
import com.contentgrid.appserver.query.engine.api.data.CompositeAttributeData;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.SequencedMap;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Value;

@Value
class InternalEntityInstance implements EntityInstance {
    EntityIdentity identity;
    SequencedMap<String, PlainDataEntry> data;
    Collection<EntityLinkData> links;
    @Getter(value = AccessLevel.PACKAGE)
    List<AttributeData> attributeData;
    Set<String> allowedTemplateActions;

    InternalEntityInstance(EntityIdentity identity, SequencedMap<String, PlainDataEntry> data,
            Collection<EntityLinkData> links, List<AttributeData> attributeData,
            Set<String> allowedTemplateActions) {
        this.identity = identity;
        this.data = data;
        this.links = links;
        this.attributeData = attributeData;
        this.allowedTemplateActions = Set.copyOf(allowedTemplateActions);
    }

    InternalEntityInstance(EntityIdentity identity, SequencedMap<String, PlainDataEntry> data,
            Collection<EntityLinkData> links, List<AttributeData> attributeData) {
        this(identity, data, links, attributeData, Set.of());
    }

    /* package-private */ Optional<AttributeData> getByAttributeName(AttributeName attributeName) {
        for (var attributeDatum : attributeData) {
            if(Objects.equals(attributeDatum.getName(), attributeName)) {
                return Optional.of(attributeDatum);
            }
        }
        return Optional.empty();
    }

    /* package-private */ <T extends AttributeData> Optional<T> getByAttributeName(AttributeName attributeName, Class<T> expectedType) {
        return getByAttributeName(attributeName)
                .map(expectedType::cast);
    }

    @Override
    public Optional<Version> getContentVersion(ContentAttribute contentAttribute) {
        return getByAttributeName(contentAttribute.getName(), CompositeAttributeData.class)
                .flatMap(contentData -> ContentVersion.calculate(contentAttribute, contentData));
    }
}
