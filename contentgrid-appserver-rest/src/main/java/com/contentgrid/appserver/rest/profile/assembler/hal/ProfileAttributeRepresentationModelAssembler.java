package com.contentgrid.appserver.rest.profile.assembler.hal;

import com.contentgrid.appserver.application.model.Constraint;
import com.contentgrid.appserver.application.model.Constraint.AllowedValuesConstraint;
import com.contentgrid.appserver.application.model.Constraint.RegexPatternConstraint;
import com.contentgrid.appserver.application.model.Constraint.RequiredConstraint;
import com.contentgrid.appserver.application.model.Constraint.UniqueConstraint;
import com.contentgrid.appserver.application.model.attributes.Attribute;
import com.contentgrid.appserver.application.model.attributes.CompositeAttribute;
import com.contentgrid.appserver.application.model.attributes.ContentAttribute;
import com.contentgrid.appserver.application.model.attributes.MultivalueAttribute;
import com.contentgrid.appserver.application.model.attributes.SimpleAttribute;
import com.contentgrid.appserver.application.model.attributes.UserAttribute;
import com.contentgrid.appserver.application.model.attributes.flags.AttributeFlag;
import com.contentgrid.appserver.application.model.attributes.flags.CreatedDateFlag;
import com.contentgrid.appserver.application.model.attributes.flags.CreatorFlag;
import com.contentgrid.appserver.application.model.attributes.flags.ModifiedDateFlag;
import com.contentgrid.appserver.application.model.attributes.flags.ModifierFlag;
import com.contentgrid.appserver.application.model.searchfilters.SearchFilter;
import com.contentgrid.appserver.application.model.propertypath.AttributePath;
import com.contentgrid.appserver.application.model.propertypath.SimpleAttributePath;
import com.contentgrid.hateoas.spring.server.RepresentationModelContextAssembler;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NonNull;
import org.springframework.hateoas.CollectionModel;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
public class ProfileAttributeRepresentationModelAssembler extends FilteredRepresentationModelContextAssembler<Attribute, ProfileAttributeRepresentationModel, EntityContext> {

    private final RepresentationModelContextAssembler<SearchFilter, ProfileSearchParamRepresentationModel, PropertyContext> searchParamAssembler;

    @Override
    public ProfileAttributeRepresentationModel toModel(Attribute attribute, EntityContext context) {
        return toModel(context, new SimpleAttributePath(attribute.getName()), attribute).orElse(null);
    }

    private Optional<ProfileAttributeRepresentationModel> toModel(EntityContext context, AttributePath path, Attribute attribute) {
        if (attribute.isIgnored()) {
            return Optional.empty();
        }

        var model = switch (attribute) {
            case SimpleAttribute simpleAttribute -> attributeToModel(context, path, simpleAttribute,
                    simpleAttribute.getConstraints(), simpleAttribute.hasConstraint(RequiredConstraint.class),
                    ProfileAttributeType.from(simpleAttribute.getType()));
            case MultivalueAttribute multivalueAttribute -> attributeToModel(context, path,
                    multivalueAttribute, multivalueAttribute.getConstraints(), false,
                    ProfileAttributeType.setOf(multivalueAttribute.getItemType()));
            case UserAttribute userAttribute -> userAttributeToModel(context, path, userAttribute);
            case ContentAttribute contentAttribute -> compositeAttributeToModel(context, path, contentAttribute);
            case CompositeAttribute compositeAttribute -> compositeAttributeToModel(context, path, compositeAttribute);
        };
        return Optional.of(model);
    }

    private ProfileAttributeRepresentationModel compositeAttributeToModel(EntityContext context, AttributePath path, CompositeAttribute compositeAttribute) {
        var attributes = compositeAttribute.getAttributes().stream()
                .map(attribute -> toModel(context, path.withSuffix(attribute.getName()), attribute))
                .flatMap(Optional::stream)
                .toList();

        var translations = compositeAttribute.getTranslations(context.userLocales());
        return ProfileAttributeRepresentationModel.builder()
                .name(compositeAttribute.getName().getValue())
                .title(translations.getName())
                .type(ProfileAttributeType.OBJECT)
                .description(translations.getDescription())
                .readOnly(compositeAttribute.isReadOnly())
                .attributes(attributes)
                .searchParams(searchParams(context, path))
                .build();
    }

    private ProfileAttributeRepresentationModel userAttributeToModel(EntityContext context, AttributePath path, UserAttribute userAttribute) {
        var translations = userAttribute.getTranslations(context.userLocales());
        var constraints = userAttribute.getFlags().stream()
                .map(this::attributeFlagToModel)
                .flatMap(Optional::stream)
                .toList();

        return ProfileAttributeRepresentationModel.builder()
                .name(userAttribute.getName().getValue())
                .title(translations.getName())
                .type(ProfileAttributeType.STRING)
                .description(translations.getDescription())
                .readOnly(true)
                .constraints(constraints)
                .searchParams(searchParams(context, path))
                .build();
    }

    private ProfileAttributeRepresentationModel attributeToModel(EntityContext context, AttributePath path,
            Attribute attribute, List<Constraint> attributeConstraints, boolean required, ProfileAttributeType type) {
        var constraints = Stream.concat(
                attributeConstraints.stream()
                        .map(this::attributeConstraintToModel),
                attribute.getFlags().stream()
                        .map(this::attributeFlagToModel)
                        .flatMap(Optional::stream)
                ).toList();

        var translations = attribute.getTranslations(context.userLocales());

        return ProfileAttributeRepresentationModel.builder()
                .name(attribute.getName().getValue())
                .title(translations.getName())
                .description(translations.getDescription())
                .type(type)
                .required(required)
                .readOnly(attribute.isReadOnly())
                .constraints(constraints)
                .searchParams(searchParams(context, path))
                .build();
    }

    private @NonNull CollectionModel<ProfileSearchParamRepresentationModel> searchParams(EntityContext context,
            AttributePath path) {
        return searchParamAssembler.toCollectionModel(context.entity().getSearchFilters(), context.withProperty(path));
    }

    private ProfileAttributeConstraintRepresentationModel attributeConstraintToModel(Constraint constraint) {
        return switch (constraint) {
            case RequiredConstraint ignored -> ProfileAttributeConstraintRepresentationModel.required();
            case UniqueConstraint ignored -> ProfileAttributeConstraintRepresentationModel.unique();
            case AllowedValuesConstraint allowedValuesConstraint ->
                ProfileAttributeConstraintRepresentationModel.allowedValues(allowedValuesConstraint.getValues());
            case RegexPatternConstraint regexPatternConstraint ->
                ProfileAttributeConstraintRepresentationModel.pattern(regexPatternConstraint.getHtmlPattern());
        };
    }

    private Optional<ProfileAttributeConstraintRepresentationModel> attributeFlagToModel(AttributeFlag flag) {
        return switch (flag) {
            case CreatedDateFlag createdDateFlag -> Optional.of(ProfileAttributeConstraintRepresentationModel.createdDate());
            case CreatorFlag creatorFlag -> Optional.of(ProfileAttributeConstraintRepresentationModel.createdBy());
            case ModifiedDateFlag modifiedDateFlag -> Optional.of(ProfileAttributeConstraintRepresentationModel.modifiedDate());
            case ModifierFlag modifierFlag -> Optional.of(ProfileAttributeConstraintRepresentationModel.modifiedBy());
            default -> Optional.empty();
        };
    }

    @Override
    public CollectionModel<ProfileAttributeRepresentationModel> toCollectionModel(
            Iterable<? extends Attribute> entities, EntityContext context) {
        return super.toCollectionModel(entities, context).withFallbackType(ProfileAttributeRepresentationModel.class);
    }
}
