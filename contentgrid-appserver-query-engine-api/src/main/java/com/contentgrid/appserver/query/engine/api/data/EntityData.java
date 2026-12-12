package com.contentgrid.appserver.query.engine.api.data;

import com.contentgrid.appserver.application.model.exceptions.DuplicateElementException;
import com.contentgrid.appserver.application.model.values.AttributeName;
import com.contentgrid.appserver.application.model.values.EntityName;
import com.contentgrid.appserver.domain.values.EntityId;
import com.contentgrid.appserver.domain.values.EntityIdentity;
import com.contentgrid.appserver.domain.values.version.Version;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NonNull;
import lombok.Singular;
import lombok.Value;

@Value
public class EntityData implements HasAttributesData {
    @NonNull
    EntityIdentity identity;

    @Getter(AccessLevel.NONE)
    Map<AttributeName, AttributeData> attributes = new HashMap<>();

    /**
     * The HAL-FORMS action labels whose template permission the database projection evaluated to true for this
     * row. This is row metadata from the permission projection, never a document attribute or event input.
     */
    Set<String> allowedTemplateActions;

    @Builder
    EntityData(
            @NonNull EntityName name,
            @NonNull EntityId id,
            /* nullable */ Version version,
            @Singular List<AttributeData> attributes
    ) {
        this(
                EntityIdentity.forEntity(name, id)
                        .withVersion(Objects.requireNonNullElse(version, Version.unspecified())),
                attributes);
    }

    public EntityData(@NonNull EntityIdentity identity, Iterable<AttributeData> attributes) {
        this(identity, attributes, Set.of());
    }

    public EntityData(@NonNull EntityIdentity identity, Iterable<AttributeData> attributes,
            @NonNull Set<String> allowedTemplateActions) {
        this.identity = identity;
        this.allowedTemplateActions = Set.copyOf(allowedTemplateActions);
        for (var attribute : attributes) {
            var old = this.attributes.put(attribute.getName(), attribute);
            if (old != null) {
                throw new DuplicateElementException("Duplicate attribute with name '%s'".formatted(attribute.getName()));
            }
        }
    }

    /**
     * Returns a copy of this entity data that carries the projected template permissions. An empty set returns
     * this instance, so reads that did not project permissions keep their original data object.
     */
    public EntityData withAllowedTemplateActions(@NonNull Set<String> allowedTemplateActions) {
        if (this.allowedTemplateActions.equals(Set.copyOf(allowedTemplateActions))) {
            return this;
        }
        return new EntityData(this.identity, this.attributes.values(), allowedTemplateActions);
    }

    public EntityName getName() {
        return identity.getEntityName();
    }

    public EntityId getId() {
        return identity.getEntityId();
    }

    @Override
    public List<AttributeData> getAttributes() {
        return List.copyOf(attributes.values());
    }

    @Override
    public Optional<AttributeData> getAttributeByName(AttributeName name) {
        return Optional.ofNullable(attributes.get(name));
    }

}
