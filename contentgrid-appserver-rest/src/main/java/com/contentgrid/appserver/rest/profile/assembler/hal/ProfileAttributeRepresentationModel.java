package com.contentgrid.appserver.rest.profile.assembler.hal;

import com.contentgrid.appserver.rest.profile.assembler.BlueprintLinkRelations;
import com.contentgrid.hateoas.spring.embedded.Embedded;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import java.util.Collection;
import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NonNull;
import org.springframework.hateoas.CollectionModel;
import org.springframework.hateoas.RepresentationModel;
import org.springframework.hateoas.server.core.Relation;

@Builder
@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@EqualsAndHashCode(callSuper = true)
@Relation(collectionRelation = BlueprintLinkRelations.ATTRIBUTE_STRING)
public class ProfileAttributeRepresentationModel extends RepresentationModel<ProfileAttributeRepresentationModel> {

    @NonNull
    private final String name;
    @JsonInclude(Include.NON_EMPTY)
    private final String title;

    @JsonIgnore
    private final ProfileAttributeType type;

    private final String description;

    private final boolean readOnly;

    private final boolean required;

    @JsonIgnore
    @Builder.Default
    private final Collection<ProfileAttributeConstraintRepresentationModel> constraints = List.of();

    @JsonIgnore
    @Builder.Default
    private final CollectionModel<ProfileSearchParamRepresentationModel> searchParams = CollectionModel.empty(ProfileSearchParamRepresentationModel.class);

    @JsonIgnore
    @Builder.Default
    private final Collection<ProfileAttributeRepresentationModel> attributes = List.of();

    @JsonProperty
    public String getType() {
        return type == null ? null : type.name().toLowerCase();
    }

    @JsonProperty
    @JsonUnwrapped
    public Embedded getEmbeddeds() {
        return Embedded.in(this, false)
                .add(constraints, ProfileAttributeConstraintRepresentationModel.class)
                .add(searchParams)
                .add(attributes, ProfileAttributeRepresentationModel.class)
                .build();
    }

}
