package com.contentgrid.appserver.rest.profile.assembler.hal;

import com.contentgrid.appserver.rest.hal.forms.RepresentationModelWithTemplates;
import com.contentgrid.appserver.rest.profile.assembler.BlueprintLinkRelations;
import com.contentgrid.hateoas.spring.embedded.Embedded;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NonNull;
import lombok.With;
import org.springframework.hateoas.CollectionModel;
import org.springframework.hateoas.server.core.Relation;

@Builder
@Getter
@AllArgsConstructor(access = AccessLevel.PACKAGE) // package instead of private because linkTo(methodOn(...)) needs to construct a dummy result
@EqualsAndHashCode(callSuper = true)
@Relation(collectionRelation = BlueprintLinkRelations.ENTITY_STRING)
public class ProfileEntityRepresentationModel extends
        RepresentationModelWithTemplates<ProfileEntityRepresentationModel> {

    @NonNull
    private final String name;
    @JsonInclude(Include.NON_EMPTY)
    private final String title;

    private final String description;

    @JsonIgnore
    @With
    @Builder.Default
    private final CollectionModel<ProfileAttributeRepresentationModel> attributes = CollectionModel.empty(ProfileAttributeRepresentationModel.class);

    @JsonIgnore
    @With
    @Builder.Default
    private final CollectionModel<ProfileRelationRepresentationModel> relations = CollectionModel.empty(ProfileRelationRepresentationModel.class);

    @JsonIgnore
    @With
    @Builder.Default
    private final CollectionModel<ProfileSearchParamRepresentationModel> searchParams = CollectionModel.empty(ProfileSearchParamRepresentationModel.class);

    @JsonUnwrapped
    @JsonProperty
    public Embedded getEmbeddeds() {
        return Embedded.in(this, false)
                .add(attributes)
                .add(relations)
                .add(searchParams)
                .build();
    }
}
