package com.contentgrid.appserver.domain.data.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.contentgrid.appserver.application.model.attributes.CompositeAttribute;
import com.contentgrid.appserver.application.model.attributes.CompositeAttributeImpl;
import com.contentgrid.appserver.application.model.attributes.ContentAttribute;
import com.contentgrid.appserver.application.model.attributes.SimpleAttribute;
import com.contentgrid.appserver.application.model.attributes.SimpleAttribute.Type;
import com.contentgrid.appserver.application.model.attributes.flags.IgnoredFlag;
import com.contentgrid.appserver.application.model.propertypath.CompositeAttributePath;
import com.contentgrid.appserver.application.model.propertypath.SimpleAttributePath;
import com.contentgrid.appserver.application.model.values.AttributeName;
import com.contentgrid.appserver.application.model.values.ColumnName;
import com.contentgrid.appserver.domain.data.DataEntry.FileDataEntry;
import com.contentgrid.appserver.domain.data.DataEntry.MapDataEntry;
import com.contentgrid.appserver.domain.data.DataEntry.StringDataEntry;
import com.contentgrid.appserver.domain.data.InvalidPropertyDataException;
import java.io.InputStream;
import org.junit.jupiter.api.Test;

class SingleDataEntryToDataEntryMapperTest {

    private static final SimpleAttribute TITLE = SimpleAttribute.builder()
            .name(AttributeName.of("title"))
            .column(ColumnName.of("title"))
            .type(Type.TEXT)
            .build();

    private static final SimpleAttribute TEXT = SimpleAttribute.builder()
            .name(AttributeName.of("text"))
            .column(ColumnName.of("outer__inner__text"))
            .type(Type.TEXT)
            .build();

    private static final SimpleAttribute OTHER = SimpleAttribute.builder()
            .name(AttributeName.of("other"))
            .column(ColumnName.of("outer__other"))
            .type(Type.TEXT)
            .build();

    private static final ContentAttribute PDF = ContentAttribute.builder()
            .name(AttributeName.of("pdf"))
            .idColumn(ColumnName.of("outer__pdf__id"))
            .filenameColumn(ColumnName.of("outer__pdf__filename"))
            .mimetypeColumn(ColumnName.of("outer__pdf__mimetype"))
            .lengthColumn(ColumnName.of("outer__pdf__length"))
            .flag(IgnoredFlag.INSTANCE)
            .build();

    private static final CompositeAttribute INNER = CompositeAttributeImpl.builder()
            .name(AttributeName.of("inner"))
            .attribute(TEXT)
            .build();

    // outer { inner { text }, other, pdf }
    private static final CompositeAttribute OUTER = CompositeAttributeImpl.builder()
            .name(AttributeName.of("outer"))
            .attribute(INNER)
            .attribute(OTHER)
            .attribute(PDF)
            .build();

    private static final StringDataEntry INPUT = new StringDataEntry("value");

    @Test
    void simpleTopLevelTarget() throws InvalidPropertyDataException {
        var mapper = new SingleDataEntryToDataEntryMapper(new SimpleAttributePath(TITLE.getName()));

        assertThat(mapper.mapAttribute(TITLE, INPUT)).contains(INPUT);
        assertThat(mapper.mapAttribute(OUTER, INPUT)).isEmpty();
    }

    @Test
    void simpleTargetNestedTwoLevelsDeep() throws InvalidPropertyDataException {
        var mapper = new SingleDataEntryToDataEntryMapper(new CompositeAttributePath(OUTER.getName(),
                new CompositeAttributePath(INNER.getName(), new SimpleAttributePath(TEXT.getName()))));

        assertThat(mapper.mapAttribute(OUTER, INPUT)).contains(MapDataEntry.builder()
                .item("inner", MapDataEntry.builder()
                        .item("text", INPUT)
                        .build())
                .build());
        assertThat(mapper.mapAttribute(TITLE, INPUT)).isEmpty();
    }

    @Test
    void compositeTargetIsReturnedAsIs() throws InvalidPropertyDataException {
        var mapper = new SingleDataEntryToDataEntryMapper(new CompositeAttributePath(OUTER.getName(),
                new SimpleAttributePath(PDF.getName())));
        var file = new FileDataEntry("file.pdf", "application/pdf", InputStream::nullInputStream);

        assertThat(mapper.mapAttribute(OUTER, file)).contains(MapDataEntry.builder()
                .item("pdf", file)
                .build());
    }

    @Test
    void compositeWithoutTargetIsOmitted() throws InvalidPropertyDataException {
        var mapper = new SingleDataEntryToDataEntryMapper(new SimpleAttributePath(TITLE.getName()));

        assertThat(mapper.mapAttribute(OUTER, INPUT)).isEmpty();
        assertThat(mapper.mapAttribute(INNER, INPUT)).isEmpty();
        assertThat(mapper.mapAttribute(PDF, INPUT)).isEmpty();
    }

    @Test
    void nonTargetSimpleAttributeIsOmitted() throws InvalidPropertyDataException {
        var mapper = new SingleDataEntryToDataEntryMapper(new CompositeAttributePath(OUTER.getName(),
                new SimpleAttributePath(OTHER.getName())));

        assertThat(mapper.mapAttribute(TITLE, INPUT)).isEmpty();
        // sibling composites of the target are not emitted either
        assertThat(mapper.mapAttribute(OUTER, INPUT)).contains(MapDataEntry.builder()
                .item("other", INPUT)
                .build());
    }
}
