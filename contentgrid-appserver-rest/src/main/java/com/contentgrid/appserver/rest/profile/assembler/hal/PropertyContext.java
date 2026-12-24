package com.contentgrid.appserver.rest.profile.assembler.hal;

import com.contentgrid.appserver.application.model.Application;
import com.contentgrid.appserver.application.model.i18n.UserLocales;
import com.contentgrid.appserver.application.model.propertypath.PropertyPath;
import com.contentgrid.appserver.application.model.values.EntityName;
import com.contentgrid.appserver.rest.hal.links.factory.LinkFactoryProvider;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.experimental.Accessors;
import lombok.experimental.FieldDefaults;

@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
@Getter
@Accessors(fluent = true)
public class PropertyContext extends EntityContext {
    private final PropertyPath propertyPath;

    public PropertyContext(
            Application application,
            UserLocales userLocales,
            LinkFactoryProvider linkFactoryProvider,
            EntityName entityName,
            PropertyPath propertyPath
    ) {
        super(application, userLocales, linkFactoryProvider, entityName);
        this.propertyPath = propertyPath;
    }
}
