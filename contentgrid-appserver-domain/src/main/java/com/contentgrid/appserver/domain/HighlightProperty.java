package com.contentgrid.appserver.domain;

import com.contentgrid.appserver.application.model.values.AttributeName;
import com.contentgrid.appserver.application.model.values.RelationName;

public sealed interface HighlightProperty {
    record AttributeProperty(AttributeName name) implements HighlightProperty {}
    record ContentProperty(AttributeName name) implements HighlightProperty {}
    record RelationProperty(RelationName name, HighlightProperty property) implements HighlightProperty {}
}
