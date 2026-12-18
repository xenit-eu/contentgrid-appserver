package com.contentgrid.appserver.rest.profile.assembler.hal;

import com.contentgrid.appserver.rest.profile.assembler.BlueprintLinkRelations;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NonNull;
import org.springframework.hateoas.RepresentationModel;
import org.springframework.hateoas.server.core.Relation;

@Builder
@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@EqualsAndHashCode(callSuper = true)
@Relation(collectionRelation = BlueprintLinkRelations.RELATION_STRING)
public class ProfileRelationRepresentationModel extends RepresentationModel<ProfileRelationRepresentationModel> {

    @NonNull
    private final String name;
    @JsonInclude(Include.NON_EMPTY)
    private final String title;

    private final String description;

    @JsonProperty("many_source_per_target")
    private final boolean manySourcePerTarget;
    @JsonProperty("many_target_per_source")
    private final boolean manyTargetPerSource;

    private final boolean required;
}
