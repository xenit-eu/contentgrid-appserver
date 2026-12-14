package com.contentgrid.appserver.rest.profile.assembler.hal;

import com.contentgrid.appserver.application.model.searchfilters.BaseAttributeSearchFilter;
import com.contentgrid.appserver.application.model.searchfilters.SearchFilter;
import com.contentgrid.appserver.application.model.searchfilters.flags.HiddenSearchFilterFlag;
import com.contentgrid.appserver.rest.profile.assembler.hal.ProfileSearchParamRepresentationModel.ProfileSearchParamType;
import com.contentgrid.hateoas.spring.server.RepresentationModelContextAssembler;
import java.util.Objects;
import org.springframework.stereotype.Component;

@Component
public class ProfileSearchParamRepresentationModelAssembler implements RepresentationModelContextAssembler<SearchFilter, ProfileSearchParamRepresentationModel, PropertyContext> {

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
}
