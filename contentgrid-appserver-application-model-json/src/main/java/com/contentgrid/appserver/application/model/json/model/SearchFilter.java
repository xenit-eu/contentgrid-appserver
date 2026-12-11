package com.contentgrid.appserver.application.model.json.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import java.util.List;
import java.util.Locale;

import lombok.Getter;
import lombok.NonNull;
import lombok.Setter;

@Getter
@Setter
@JsonInclude(JsonInclude.Include.NON_NULL)
public class SearchFilter {

    @NonNull
    private String name;

    @NonNull
    private List<PropertyPathElement> attributePath;

    /**
     * The virtual owner path
     * Contrary to other property paths, there are multiple options here:
     * <ul>
     *     <li>The field is {@code null} or absent: The virtual owner is equal to {@link #attributePath}
     *     <li>The field is an empty list: The virtual owner is the entity itself
     *     <li>The field is a filled list: The virtual owner is the property that is referenced by the path
     * </ul>
     */
    @JsonInclude(Include.NON_NULL)
    private List<PropertyPathElement> virtualOwnerPath;

    @JsonInclude(value = Include.CUSTOM, valueFilter = Translations.EmptyTranslation.class)
    private Translations title;
    @JsonInclude(value = Include.CUSTOM, valueFilter = Translations.EmptyTranslation.class)
    private Translations description;

    @NonNull
    private String type; // exact, prefix, ...

    private Locale locale;

    @JsonInclude(Include.NON_EMPTY)
    private List<String> flags;
}
