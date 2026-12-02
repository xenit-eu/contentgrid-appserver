package com.contentgrid.appserver.query.engine.api.data;

import static org.assertj.core.api.Assertions.assertThat;

import com.contentgrid.appserver.application.model.propertypath.AttributePath;
import com.contentgrid.appserver.application.model.propertypath.CompositeAttributePath;
import com.contentgrid.appserver.application.model.propertypath.SimpleAttributePath;
import com.contentgrid.appserver.application.model.values.AttributeName;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class CompositeAttributeDataTest {

    private static final SimpleAttributeData<String> TOP_LEVEL_ATTRIBUTE = new SimpleAttributeData<>(AttributeName.of("topLevelAttribute"), "top level");
    private static final SimpleAttributeData<String> NESTED_SIMPLE_ATTRIBUTE = new SimpleAttributeData<>(AttributeName.of("nestedSimpleAttribute"), "nestedSimple");
    private static final CompositeAttributeData EMPTY_NESTED_COMPOSITE = new CompositeAttributeData(AttributeName.of("nestedComposite"), List.of());
    private static final CompositeAttributeData COMPOSITE = new CompositeAttributeData(AttributeName.of("composite"), List.of(
            NESTED_SIMPLE_ATTRIBUTE, EMPTY_NESTED_COMPOSITE));
    private static final  CompositeAttributeData ROOT = new CompositeAttributeData(AttributeName.of("data"), List.of(
            TOP_LEVEL_ATTRIBUTE,
            COMPOSITE));


    @ParameterizedTest
    @MethodSource
    void testHasAttributes_returnsEmpty(AttributePath attributePath) {
        assertThat(ROOT.getNestedAttributeByPath(attributePath)).isEmpty();
    }

    private static Stream<Arguments> testHasAttributes_returnsEmpty() {
        return Stream.of(
                Arguments.argumentSet("empty", new SimpleAttributePath(AttributeName.of(""))),
                Arguments.argumentSet("non-existing", new SimpleAttributePath(AttributeName.of("non-existing"))),
                Arguments.argumentSet("nested simple attribute", new SimpleAttributePath(NESTED_SIMPLE_ATTRIBUTE.getName())),
                Arguments.argumentSet("composite attribute", new CompositeAttributePath(COMPOSITE.getName(), new SimpleAttributePath(AttributeName.of("non-existing"))))
        );
    }

    @ParameterizedTest
    @MethodSource
    void testHasAttributes_returnsData(AttributePath path, AttributeData expected) {
        assertThat(ROOT.getNestedAttributeByPath(path))
                .get()
                .isEqualTo(expected);
    }

    private static Stream<Arguments> testHasAttributes_returnsData() {
        return Stream.of(
                Arguments.argumentSet("Top level simple",
                        new SimpleAttributePath(TOP_LEVEL_ATTRIBUTE.getName()),
                        TOP_LEVEL_ATTRIBUTE),
                Arguments.argumentSet("Nested simple",
                        new CompositeAttributePath(COMPOSITE.getName(), new SimpleAttributePath(NESTED_SIMPLE_ATTRIBUTE.getName())),
                        NESTED_SIMPLE_ATTRIBUTE),
                Arguments.argumentSet("Top level composite",
                        new SimpleAttributePath(COMPOSITE.getName()),
                        COMPOSITE),
                Arguments.argumentSet("nested composite",
                        new CompositeAttributePath(COMPOSITE.getName(), new SimpleAttributePath(EMPTY_NESTED_COMPOSITE.getName())),
                        EMPTY_NESTED_COMPOSITE)
        );
    }
}
