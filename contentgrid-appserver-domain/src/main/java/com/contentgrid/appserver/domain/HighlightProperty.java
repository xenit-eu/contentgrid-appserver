package com.contentgrid.appserver.domain;

import com.contentgrid.appserver.application.model.values.AttributeName;
import com.contentgrid.appserver.application.model.values.RelationName;
import org.jspecify.annotations.Nullable;

public sealed interface HighlightProperty {
    /**
     * @param property the matched sub-attribute when this is a composite attribute
     */
    record AttributeProperty(AttributeName name, @Nullable AttributeProperty property) implements HighlightProperty {
        public AttributeProperty(AttributeName name) {
            this(name, null);
        }
    }
    record ContentProperty(AttributeName name) implements HighlightProperty {}
    record RelationProperty(RelationName name, HighlightProperty property) implements HighlightProperty {}
}
