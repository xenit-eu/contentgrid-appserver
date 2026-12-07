package com.contentgrid.appserver.domain.data.mapper;

import com.contentgrid.appserver.application.model.attributes.Attribute;
import com.contentgrid.appserver.application.model.attributes.CompositeAttribute;
import com.contentgrid.appserver.application.model.propertypath.AttributePath;
import com.contentgrid.appserver.application.model.propertypath.SimpleAttributePath;
import com.contentgrid.appserver.domain.data.DataEntry;
import com.contentgrid.appserver.domain.data.DataEntry.MapDataEntry;
import com.contentgrid.appserver.domain.data.InvalidPropertyDataException;
import java.util.Optional;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class SingleDataEntryToDataEntryMapper implements AttributeMapper<DataEntry, Optional<DataEntry>> {

    @NonNull
    private final AttributePath targetAttribute;

    @Override
    public Optional<DataEntry> mapAttribute(Attribute attribute, DataEntry inputData)
            throws InvalidPropertyDataException {
        return mapAttribute(new SimpleAttributePath(attribute.getName()), attribute, inputData);
    }

    protected Optional<DataEntry> mapAttribute(AttributePath path, Attribute attribute, DataEntry inputData) {
        if (targetAttribute.equals(path)) {
            return Optional.of(inputData);
        }
        if (attribute instanceof CompositeAttribute compositeAttribute) {
            return mapCompositeAttribute(path, compositeAttribute, inputData);
        }
        return Optional.empty();
    }


    protected Optional<DataEntry> mapCompositeAttribute(
            AttributePath path,
            CompositeAttribute compositeAttribute,
            DataEntry inputData
    ) {
        var builder = MapDataEntry.builder();
        for (var attribute : compositeAttribute.getAttributes()) {
            mapAttribute(path.withSuffix(attribute.getName()), attribute, inputData)
                    .ifPresent(dataEntry -> builder.item(attribute.getName().getValue(), dataEntry));
        }
        var result = builder.build();
        if (result.size() == 0) {
            // target attribute is not nested in this composite; leave it untouched
            return Optional.empty();
        }
        return Optional.of(result);
    }
}
