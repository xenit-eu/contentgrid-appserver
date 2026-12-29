package com.contentgrid.appserver.rest.entity.assembler;

import com.contentgrid.appserver.domain.data.DataEntry.MissingDataEntry;
import com.contentgrid.appserver.domain.data.DataEntry.PlainDataEntry;
import com.contentgrid.appserver.domain.data.EntityInstance;
import com.contentgrid.appserver.rest.hal.forms.RepresentationModelWithTemplates;
import com.contentgrid.appserver.rest.hal.links.ContentGridLinkRelations;
import com.fasterxml.jackson.annotation.JsonAnyGetter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.SequencedMap;
import java.util.stream.Collectors;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import org.springframework.hateoas.CollectionModel;
import org.springframework.hateoas.IanaLinkRelations;
import org.springframework.hateoas.Link;
import org.springframework.hateoas.server.core.EmbeddedWrapper;
import org.springframework.hateoas.server.core.EmbeddedWrappers;
import org.springframework.hateoas.server.core.Relation;

@Getter
@EqualsAndHashCode(callSuper = true)
@Relation(collectionRelation = IanaLinkRelations.ITEM_VALUE)
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public class EntityDataRepresentationModel extends RepresentationModelWithTemplates<EntityDataRepresentationModel> {

    private final String id;

    @JsonAnyGetter
    private final Map<String, PlainDataEntry> attributes;

    @JsonIgnore
    @Setter
    private List<HighlightRepresentationModel> highlights;

    @JsonUnwrapped
    @JsonProperty
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public CollectionModel<EmbeddedWrapper> getEmbeddeds() {
        if (highlights == null) return null;

        var embeddedWrappers = new EmbeddedWrappers(true);
        return new CollectionModel<>(List.of(
            embeddedWrappers.wrap(highlights, ContentGridLinkRelations.HIGHLIGHT)
        )) {

            /**
             * Overriding this to make sure that the marker link added to signal the need for curie-ing is added to the
             * outer representation model.
             * <p>
             * Copied from {@code org.springframework.hateoas.mediatype.hal.HalModelBuilder.HalRepresentationModel}
             *
             * @see <a href=https://github.com/spring-projects/spring-hateoas/commit/08bc96493e074f345566522216594df48db380a9>https://github.com/spring-projects/spring-hateoas/commit/08bc96493e074f345566522216594df48db380a9</a>
             */
            @Override
            public CollectionModel<EmbeddedWrapper> add(Link link) {
                EntityDataRepresentationModel.this.add(link);
                return this;
            }
        };
    }

    public static EntityDataRepresentationModel from(EntityInstance entityData) {
        return new EntityDataRepresentationModel(
                entityData.getIdentity().getEntityId().getValue().toString(),
                withoutMissingData(entityData.getData())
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

}
