package com.contentgrid.appserver.rest.profile.assembler.hal;

import com.contentgrid.appserver.application.model.Application;
import com.contentgrid.appserver.application.model.Entity;
import com.contentgrid.appserver.application.model.i18n.UserLocales;
import com.contentgrid.appserver.application.model.propertypath.PropertyPath;
import com.contentgrid.appserver.application.model.values.EntityName;
import com.contentgrid.appserver.rest.hal.links.factory.LinkFactoryProvider;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NonNull;
import lombok.experimental.Accessors;
import lombok.experimental.FieldDefaults;

@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
@Getter
@Accessors(fluent = true)
@EqualsAndHashCode(callSuper = true)
public class EntityContext extends AppContext {
    @NonNull
    EntityName entityName;

    PropertyPath property;

    public EntityContext(
            Application application,
            UserLocales userLocales,
            LinkFactoryProvider linkFactoryProvider,
            EntityName entityName,
            PropertyPath property
    ) {
        super(application, userLocales, linkFactoryProvider);
        this.entityName = entityName;
        this.property = property;
    }

    public Entity entity() {
        return application().getRequiredEntityByName(entityName);
    }

    public EntityContext withProperty(@NonNull PropertyPath property) {
        return new EntityContext(application(), userLocales(), linkFactoryProvider(), entityName(), property);
    }

}
