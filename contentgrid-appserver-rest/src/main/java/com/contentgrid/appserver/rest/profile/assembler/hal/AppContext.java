package com.contentgrid.appserver.rest.profile.assembler.hal;

import com.contentgrid.appserver.application.model.Application;
import com.contentgrid.appserver.application.model.i18n.UserLocales;
import com.contentgrid.appserver.application.model.values.EntityName;
import com.contentgrid.appserver.rest.hal.forms.HalFormsTemplateGenerator;
import com.contentgrid.appserver.rest.hal.links.factory.LinkFactoryProvider;
import lombok.NonNull;
import lombok.Value;
import lombok.experimental.Accessors;
import lombok.experimental.NonFinal;

@Value
@Accessors(fluent = true)
@NonFinal
public class AppContext {

    @NonNull
    Application application;

    @NonNull
    UserLocales userLocales;

    @NonNull
    LinkFactoryProvider linkFactoryProvider;

    public HalFormsTemplateGenerator templateGenerator() {
        return new HalFormsTemplateGenerator(application(), userLocales(), linkFactoryProvider());
    }

    public EntityContext withEntity(@NonNull EntityName entityName) {
        return new EntityContext(application, userLocales, linkFactoryProvider, entityName, null);
    }

}
