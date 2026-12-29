package com.contentgrid.appserver.application.model.searchfilters;

import com.contentgrid.appserver.application.model.attributes.Attribute;
import com.contentgrid.appserver.application.model.attributes.CompositeAttribute;
import com.contentgrid.appserver.application.model.attributes.MultivalueAttribute;
import com.contentgrid.appserver.application.model.attributes.SimpleAttribute;
import com.contentgrid.appserver.application.model.attributes.SimpleAttribute.Type;
import com.contentgrid.appserver.application.model.exceptions.InvalidSearchFilterException;
import com.contentgrid.appserver.application.model.i18n.ConfigurableTranslatable;
import com.contentgrid.appserver.application.model.i18n.TranslatableImpl;
import com.contentgrid.appserver.application.model.i18n.TranslationBuilderSupport;
import com.contentgrid.appserver.application.model.propertypath.SimpleAttributePath;
import com.contentgrid.appserver.application.model.searchfilters.flags.SearchFilterFlag;
import com.contentgrid.appserver.application.model.values.FilterName;
import com.contentgrid.appserver.application.model.propertypath.PropertyPath;
import lombok.Builder;
import lombok.Getter;
import lombok.NonNull;
import lombok.Singular;

import java.util.Set;

/**
 * AttributeSearchFilter is a class representing search filters that operate on entity attributes.
 */
@Getter
public class AttributeSearchFilter extends BaseAttributeSearchFilter {

    @NonNull
    private final Operation operation;

    /**
     * Constructs an AttributeSearchFilter with the specified parameters.
     *
     * @param name the name of the search filter
     * @param attributePath the path to the attribute to apply the filter on
     * @param flags the flags of the search filter
     * @throws InvalidSearchFilterException if the attribute type is not supported
     */
    @Builder
    AttributeSearchFilter(
            @NonNull Operation operation,
            @NonNull FilterName name,
            @NonNull ConfigurableTranslatable<SearchFilterTranslations, ConfigurableSearchFilterTranslations> translations,
            @NonNull PropertyPath.ResolvesToAttribute attributePath,
            @NonNull @Singular Set<SearchFilterFlag> flags) {
        super(name, translations, attributePath, flags);

        this.operation = operation;
    }

    public static AttributeSearchFilterBuilder builder() {
        return new AttributeSearchFilterBuilder()
                .translations(new TranslatableImpl<>(ConfigurableSearchFilterTranslations::new));
    }

    @Override
    public boolean supports(Attribute attribute) {
        return operation.supports(attribute);
    }

    @Override
    public boolean supportsHighlighting(Attribute attribute) {
        // Highlighting is only supported for simple text attributes, on select operations.
        return operation.isHighlightable() && attribute instanceof SimpleAttribute s && s.getType() == Type.TEXT;
    }

    public enum Operation {
        EXACT(Set.of(Type.TEXT, Type.UUID, Type.LONG, Type.DOUBLE, Type.BOOLEAN, Type.DATE, Type.DATETIME), Set.of(), true),
        CONTAINS(Set.of(), Set.of(Type.TEXT), false),
        PREFIX(Set.of(Type.TEXT), Set.of(), true),
        GREATER_THAN(Set.of(Type.LONG, Type.DOUBLE, Type.DATE, Type.DATETIME), Set.of(), false),
        GREATER_THAN_OR_EQUAL(Set.of(Type.LONG, Type.DOUBLE, Type.DATE, Type.DATETIME), Set.of(), false),
        LESS_THAN(Set.of(Type.LONG, Type.DOUBLE, Type.DATE, Type.DATETIME), Set.of(), false),
        LESS_THAN_OR_EQUAL(Set.of(Type.LONG, Type.DOUBLE, Type.DATE, Type.DATETIME), Set.of(), false),
        ;

        private final Set<Type> supportedTypes;
        private final Set<Type> supportedItemTypes;
        @Getter
        private final boolean highlightable;

        Operation(Set<Type> supportedTypes, Set<Type> supportedItemTypes, boolean highlightable) {
            this.supportedTypes = supportedTypes;
            this.supportedItemTypes = supportedItemTypes;
            this.highlightable = highlightable;
        }

        public boolean supports(Attribute attribute) {
            return switch (attribute) {
                case SimpleAttribute simpleAttribute -> supportedTypes.contains(simpleAttribute.getType());
                case MultivalueAttribute multivalueAttribute ->
                        supportedItemTypes.contains(multivalueAttribute.getItemType());
                case CompositeAttribute ignored -> false;
            };
        }
    }

    public static class AttributeSearchFilterBuilder extends TranslationBuilderSupport<SearchFilterTranslations, ConfigurableSearchFilterTranslations, AttributeSearchFilterBuilder> {
        {
            getTranslations = () -> translations;
        }

        public AttributeSearchFilterBuilder attribute(@NonNull SimpleAttribute attribute) {
            this.attributePath = new SimpleAttributePath(attribute.getName());
            return this;
        }

        public AttributeSearchFilterBuilder attribute(@NonNull MultivalueAttribute attribute) {
            this.attributePath = new SimpleAttributePath(attribute.getName());
            return this;
        }
    }
}
