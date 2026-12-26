package com.contentgrid.appserver.rest.profile.assembler.hal;

import com.contentgrid.appserver.application.model.searchfilters.BaseAttributeSearchFilter;
import com.contentgrid.appserver.application.model.searchfilters.SearchFilter;
import com.contentgrid.appserver.application.model.searchfilters.flags.HiddenSearchFilterFlag;
import com.contentgrid.appserver.rest.profile.assembler.hal.ProfileSearchParamRepresentationModel.ProfileSearchParamType;
import java.util.Objects;
import org.springframework.hateoas.CollectionModel;
import org.springframework.stereotype.Component;

@Component
public class ProfileSearchParamRepresentationModelAssembler extends FilteredRepresentationModelContextAssembler<SearchFilter, ProfileSearchParamRepresentationModel, PropertyContext> {

    @Override
    public ProfileSearchParamRepresentationModel toModel(SearchFilter filter, PropertyContext context) {
        if (filter.hasFlag(HiddenSearchFilterFlag.class)) {
            return null;
        }

        if(!(filter instanceof BaseAttributeSearchFilter baseAttributeSearchFilter)) {
            return null;
        }

        if (!Objects.equals(baseAttributeSearchFilter.getAttributePath(), context.propertyPath())) {
            return null;
        }

        var type = ProfileSearchParamType.from(baseAttributeSearchFilter);

        if (type == null) {
            return null;
        }

        var translations = filter.getTranslations(context.userLocales());

        return ProfileSearchParamRepresentationModel.builder()
                .name(filter.getName().getValue())
                .title(translations.getName())
                .type(type)
                .build();
    }

    @Override
    public CollectionModel<ProfileSearchParamRepresentationModel> toCollectionModel(
            Iterable<? extends SearchFilter> entities, PropertyContext context) {
        return super.toCollectionModel(entities, context).withFallbackType(ProfileSearchParamRepresentationModel.class);
    }
}
