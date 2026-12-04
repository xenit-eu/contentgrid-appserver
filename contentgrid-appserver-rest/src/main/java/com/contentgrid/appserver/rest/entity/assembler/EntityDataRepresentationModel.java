package com.contentgrid.appserver.rest.entity.assembler;

import com.contentgrid.appserver.domain.data.DataEntry.MissingDataEntry;
import com.contentgrid.appserver.domain.data.DataEntry.PlainDataEntry;
import com.contentgrid.appserver.domain.data.EntityInstance;
import com.contentgrid.appserver.domain.data.EntityRevision;
import com.contentgrid.appserver.rest.hal.forms.RepresentationModelWithTemplates;
import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Map.Entry;
import java.util.SequencedMap;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.hateoas.IanaLinkRelations;
import org.springframework.hateoas.server.core.Relation;

@Getter
@EqualsAndHashCode(callSuper = true)
@Relation(collectionRelation = IanaLinkRelations.ITEM_VALUE)
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public class EntityDataRepresentationModel extends RepresentationModelWithTemplates<EntityDataRepresentationModel> {

    private final String id;

    @JsonAnyGetter
    private final Map<String, PlainDataEntry> attributes;

    /**
     * The revision metadata of a historical item, {@code null} for the current item of an entity
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private final Revision revision;

    public static EntityDataRepresentationModel from(EntityInstance entityData) {
        return new EntityDataRepresentationModel(
                entityData.getIdentity().getEntityId().getValue().toString(),
                withoutMissingData(entityData.getData()),
                null
        );
    }

    public static EntityDataRepresentationModel from(EntityInstance entityData, @NonNull EntityRevision revision) {
        return new EntityDataRepresentationModel(
                entityData.getIdentity().getEntityId().getValue().toString(),
                withoutMissingData(entityData.getData()),
                Revision.from(revision)
        );
    }

    private static Map<String, PlainDataEntry> withoutMissingData(SequencedMap<String, PlainDataEntry> data) {
        var map = new LinkedHashMap<>(data);
        var toRemove = map.entrySet()
                .stream()
                .filter(e -> e.getValue() instanceof MissingDataEntry)
                .map(Entry::getKey)
                .collect(Collectors.toSet());
        toRemove.forEach(map::remove);
        return map;
    }

    /**
     * The server generated revision metadata that is grouped under {@code revision} on a historical item.
     */
    public record Revision(long revisionNumber, @NonNull String label, @NonNull Instant createdAt) {

        public static Revision from(@NonNull EntityRevision revision) {
            return new Revision(revision.getRevisionNumber(), revision.getLabel(), revision.getCreatedAt());
        }
    }

}
