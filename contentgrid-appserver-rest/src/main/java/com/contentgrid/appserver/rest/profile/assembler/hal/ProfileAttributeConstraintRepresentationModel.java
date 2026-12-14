package com.contentgrid.appserver.rest.profile.assembler.hal;

import com.contentgrid.appserver.rest.profile.assembler.BlueprintLinkRelations;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import lombok.EqualsAndHashCode;
import lombok.NonNull;
import lombok.Value;
import org.springframework.hateoas.RepresentationModel;
import org.springframework.hateoas.server.core.Relation;

@Relation(collectionRelation = BlueprintLinkRelations.CONSTRAINT_STRING)
public abstract sealed class ProfileAttributeConstraintRepresentationModel extends RepresentationModel<ProfileAttributeConstraintRepresentationModel> {

    @JsonProperty
    abstract String getType();

    static AllowedValuesConstraintRepresentationModel allowedValues(List<String> values) {
        return new AllowedValuesConstraintRepresentationModel(values);
    }

    static PatternAttributeConstraintRepresentationModel pattern(@NonNull String pattern) {
        return new PatternAttributeConstraintRepresentationModel(pattern);
    }

    static ProfileAttributeConstraintRepresentationModel required() {
        return new FlagConstraintRepresentationModel("required");
    }

    static ProfileAttributeConstraintRepresentationModel unique() {
        return new FlagConstraintRepresentationModel("unique");
    }

    static ProfileAttributeConstraintRepresentationModel createdDate() {
        return new FlagConstraintRepresentationModel("created-date");
    }

    static ProfileAttributeConstraintRepresentationModel createdBy() {
        return new FlagConstraintRepresentationModel("created-by");
    }

    static ProfileAttributeConstraintRepresentationModel modifiedDate() {
        return new FlagConstraintRepresentationModel("modified-date");
    }

    static ProfileAttributeConstraintRepresentationModel modifiedBy() {
        return new FlagConstraintRepresentationModel("modified-by");
    }

    @Value
    @EqualsAndHashCode(callSuper = true)
    @Relation(collectionRelation = BlueprintLinkRelations.CONSTRAINT_STRING)
    static class AllowedValuesConstraintRepresentationModel extends ProfileAttributeConstraintRepresentationModel {

        List<String> values;

        @Override
        public String getType() {
            return "allowed-values";
        }
    }

    @Value
    @EqualsAndHashCode(callSuper = true)
    @Relation(collectionRelation = BlueprintLinkRelations.CONSTRAINT_STRING)
    static class PatternAttributeConstraintRepresentationModel extends ProfileAttributeConstraintRepresentationModel {
        String pattern;

        @Override
        public String getType() {
            return "pattern";
        }
    }

    @Value
    @EqualsAndHashCode(callSuper = true)
    @Relation(collectionRelation = BlueprintLinkRelations.CONSTRAINT_STRING)
    static class FlagConstraintRepresentationModel extends ProfileAttributeConstraintRepresentationModel {
        String type;
    }
}
