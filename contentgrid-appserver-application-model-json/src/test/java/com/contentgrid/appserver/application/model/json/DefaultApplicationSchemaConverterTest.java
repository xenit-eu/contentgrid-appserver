package com.contentgrid.appserver.application.model.json;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static uk.co.datumedge.hamcrest.json.SameJSONAs.sameJSONAs;

import com.contentgrid.appserver.application.model.Application;
import com.contentgrid.appserver.application.model.Constraint;
import com.contentgrid.appserver.application.model.propertypath.AttributePath;
import com.contentgrid.appserver.application.model.propertypath.PropertyPath;
import com.contentgrid.appserver.application.model.searchfilters.AttributeSearchFilter;
import com.contentgrid.appserver.application.model.searchfilters.AttributeSearchFilter.Operation;
import com.contentgrid.appserver.application.model.searchfilters.SearchFilter;
import com.contentgrid.appserver.application.model.settings.ApplicationSettings;
import com.contentgrid.appserver.application.model.settings.database.DatabaseSettings;
import com.contentgrid.appserver.application.model.settings.encryption.ContentEncryptionSettings;
import com.contentgrid.appserver.application.model.Entity;
import com.contentgrid.appserver.application.model.attributes.MultivalueAttribute;
import com.contentgrid.appserver.application.model.attributes.SimpleAttribute;
import com.contentgrid.appserver.application.model.attributes.SimpleAttribute.Type;
import com.contentgrid.appserver.application.model.attributes.flags.ReadOnlyFlag;
import com.contentgrid.appserver.application.model.relations.ManyToOneRelation;
import com.contentgrid.appserver.application.model.relations.Relation;
import com.contentgrid.appserver.application.model.relations.TargetOneToOneRelation;
import com.contentgrid.appserver.application.model.relations.flags.HiddenEndpointFlag;
import com.contentgrid.appserver.application.model.values.ApplicationName;
import com.contentgrid.appserver.application.model.values.AttributeName;
import com.contentgrid.appserver.application.model.values.ColumnName;
import com.contentgrid.appserver.application.model.values.EntityName;
import com.contentgrid.appserver.application.model.values.FilterName;
import com.contentgrid.appserver.application.model.values.LinkName;
import com.contentgrid.appserver.application.model.values.PathSegmentName;
import com.contentgrid.appserver.application.model.values.RelationName;
import com.contentgrid.appserver.application.model.values.SchemaName;
import com.contentgrid.appserver.application.model.values.TableName;
import com.contentgrid.appserver.application.model.json.exceptions.InvalidAttributeTypeException;
import com.contentgrid.appserver.application.model.json.exceptions.InvalidJsonException;
import com.contentgrid.appserver.application.model.json.exceptions.SchemaValidationException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class DefaultApplicationSchemaConverterTest {

    @Test
    void testConvertSampleApplicationJson() throws Exception {
        try (InputStream is = getClass().getClassLoader().getResourceAsStream("sample-application.json")) {
            Application app = new DefaultApplicationSchemaConverter().convert(is);
            assertNotNull(app);
            assertEquals("HR application", app.getName().getValue());
            assertTrue(app.getSettings().getContentEncryption().isEmpty());
            assertFalse(app.getEntities().isEmpty());
            assertFalse(app.getRelations().isEmpty());

            var department = app.getRequiredEntityByName(EntityName.of("department"));
            var labels = department.getAttributeByName(AttributeName.of("labels")).orElseThrow();
            var multivalueAttribute = assertInstanceOf(MultivalueAttribute.class, labels);
            assertEquals(Type.TEXT, multivalueAttribute.getItemType());
            assertEquals(ColumnName.of("dept_labels"), multivalueAttribute.getColumn());
            var allowedValues = multivalueAttribute.getConstraint(Constraint.AllowedValuesConstraint.class)
                    .orElseThrow();
            assertEquals(List.of("hr", "it", "finance"), allowedValues.getValues());
        }
    }


    @Test
    void testToJsonWritesOutput() throws Exception {
        try (InputStream is = getClass().getClassLoader().getResourceAsStream("sample-application.json")) {
            assertNotNull(is);
            var jsonSource = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            DefaultApplicationSchemaConverter converter = new DefaultApplicationSchemaConverter();
            Application app = converter.convert(new ByteArrayInputStream(jsonSource.getBytes(StandardCharsets.UTF_8)));
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            converter.toJson(app, out);
            String jsonTarget = out.toString(java.nio.charset.StandardCharsets.UTF_8);
            assertNotNull(jsonTarget);
            assertTrue(jsonTarget.contains("HR application")); // basic check for content
            assertTrue(jsonTarget.contains("entities"));
            assertTrue(jsonTarget.contains("relations"));

            assertThat(jsonTarget, sameJSONAs(jsonSource));
        }
    }

    @Test
    void testInvalidJson() {
        var invalidJson = "{ \"invalid\": \"json\" }";
        var converter = new DefaultApplicationSchemaConverter();
        assertThrows(InvalidJsonException.class, () -> {
            converter.convert(new ByteArrayInputStream(invalidJson.getBytes(StandardCharsets.UTF_8)));
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void testConvertContentEncryption(boolean enabled) throws Exception {
        var json = """
                {
                    "$schema": "https://contentgrid.cloud/schemas/application-schema.json",
                    "applicationName": "test",
                    "version": "1.0.0",
                    "entities": [],
                    "relations": [],
                    "settings": {
                        "contentEncryption": {
                            "enabled": %s
                        }
                    }
                }
                """.formatted(enabled);
        var app = new DefaultApplicationSchemaConverter().convert(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
        var settings = app.getSettings().getContentEncryption();
        assertTrue(settings.isPresent());
        assertEquals(enabled, settings.get().isEnabled());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void testSerializeContentEncryption(boolean enabled) {
        var app = Application.builder()
                .name(ApplicationName.of("test"))
                .settings(ApplicationSettings.builder()
                        .contentEncryption(ContentEncryptionSettings.builder()
                                .enabled(enabled)
                                .build())
                        .build())
                .build();

        var out = new ByteArrayOutputStream();
        new DefaultApplicationSchemaConverter().toJson(app, out);
        var jsonOutput = out.toString(StandardCharsets.UTF_8);

        assertThat(jsonOutput, sameJSONAs("""
                {
                    "$schema": "https://contentgrid.cloud/schemas/application-schema.json",
                    "applicationName": "test",
                    "version": "1.0.0",
                    "entities": [],
                    "relations": [],
                    "settings": {
                        "contentEncryption": {
                            "enabled": %s
                        }
                    }
                }
                """.formatted(enabled)));
    }

    @Test
    void testDatabaseSettingsDeserialization() throws Exception {
        var json = """
                {
                    "$schema": "https://contentgrid.cloud/schemas/application-schema.json",
                    "applicationName": "test",
                    "version": "1.0.0",
                    "entities": [],
                    "relations": [],
                    "settings": {
                        "database": {
                            "schema": "V1"
                        }
                    }
                }
                """;
        var app = new DefaultApplicationSchemaConverter().convert(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
        var settings = app.getSettings().getDatabase();
        assertTrue(settings.isPresent());
        assertEquals(SchemaName.of("V1"), settings.get().getSchema());
    }

    @Test
    void testDatabaseSettingsSerialization() {
        var app = Application.builder()
                .name(ApplicationName.of("test"))
                .settings(ApplicationSettings.builder()
                        .database(DatabaseSettings.builder()
                                .schema(SchemaName.of("V1"))
                                .build())
                        .build())
                .build();

        var out = new ByteArrayOutputStream();
        new DefaultApplicationSchemaConverter().toJson(app, out);
        var jsonOutput = out.toString(StandardCharsets.UTF_8);

        assertThat(jsonOutput, sameJSONAs("""
                {
                    "$schema": "https://contentgrid.cloud/schemas/application-schema.json",
                    "applicationName": "test",
                    "version": "1.0.0",
                    "entities": [],
                    "relations": [],
                    "settings": {
                        "database": {
                            "schema": "V1"
                        }
                    }
                }
                """));
    }

    @Test
    void testDatabaseSettingsSerialization_noSchema() {
        var app = Application.builder()
                .name(ApplicationName.of("test"))
                .settings(ApplicationSettings.builder()
                        .database(DatabaseSettings.builder().build())
                        .build())
                .build();

        var out = new ByteArrayOutputStream();
        new DefaultApplicationSchemaConverter().toJson(app, out);
        var jsonOutput = out.toString(StandardCharsets.UTF_8);

        assertThat(jsonOutput, sameJSONAs("""
                {
                    "$schema": "https://contentgrid.cloud/schemas/application-schema.json",
                    "applicationName": "test",
                    "version": "1.0.0",
                    "entities": [],
                    "relations": [],
                    "settings": {
                        "database": {}
                    }
                }
                """));
    }

    @Test
    void testUnknownFlag() {
        var jsonWithUnknownFlag = """
                {
                    "$schema": "https://contentgrid.cloud/schemas/application-schema.json",
                    "applicationName": "HR application",
                    "version": "1.0.0",
                    "entities": [
                        {
                            "name": "Employee",
                            "description": "An employee of the company",
                            "table": "employees",
                            "pathSegment": "employee",
                            "linkName": "employee",
                            "primaryKey":
                                {
                                    "name": "id",
                                    "description": "Unique identifier for the employee",
                                    "type": "simple",
                                    "dataType": "uuid",
                                    "columnName": "id",
                                    "flags": ["readOnly", "unknownFlag"]
                                }
                        }
                    ]
                }
                """;

        var converter = new DefaultApplicationSchemaConverter();
        assertThrows(SchemaValidationException.class, () -> converter.convert(
                new ByteArrayInputStream(jsonWithUnknownFlag.getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void testMultivaluePrimaryKeyRejected() {
        var jsonWithMultivaluePrimaryKey = """
                {
                    "$schema": "https://contentgrid.cloud/schemas/application-schema.json",
                    "applicationName": "HR application",
                    "version": "1.0.0",
                    "entities": [
                        {
                            "name": "Employee",
                            "table": "employees",
                            "pathSegment": "employee",
                            "linkName": "employee",
                            "primaryKey":
                                {
                                    "name": "id",
                                    "type": "simple",
                                    "dataType": "text_set",
                                    "columnName": "id",
                                    "flags": ["readOnly"]
                                }
                        }
                    ]
                }
                """;

        var converter = new DefaultApplicationSchemaConverter();
        var exception = assertThrows(InvalidAttributeTypeException.class, () -> converter.convert(
                new ByteArrayInputStream(jsonWithMultivaluePrimaryKey.getBytes(StandardCharsets.UTF_8))));
        assertTrue(exception.getMessage().contains("must be a scalar attribute"));
    }

    @Test
    void testTargetOneToOneSerialization() {
        var sourceEntity = getEntity("source", "source entity", "source_table");

        var targetEntity = getEntity("target", "target entity", "target_table");

        var relation = TargetOneToOneRelation.builder()
                .sourceEndPoint(Relation.RelationEndPoint.builder()
                        .entity(sourceEntity.getName())
                        .build())
                .targetEndPoint(Relation.RelationEndPoint.builder()
                        .entity(targetEntity.getName())
                        .name(RelationName.of("source"))
                        .pathSegment(PathSegmentName.of("source"))
                        .linkName(LinkName.of("source"))
                        .build())
                .sourceReference(ColumnName.of("source_ref"))
                .build();

        var app = Application.builder()
                .name(ApplicationName.of("Test Application"))
                .entities(List.of(sourceEntity, targetEntity))
                .relations(List.of(relation))
                .build();

        var converter = new DefaultApplicationSchemaConverter();

        var out = new ByteArrayOutputStream();
        converter.toJson(app, out);
        var json = out.toString(StandardCharsets.UTF_8);

        assertThat(json, sameJSONAs("""
                {
                    "$schema": "https://contentgrid.cloud/schemas/application-schema.json",
                    "applicationName": "Test Application",
                    "version": "1.0.0",
                    "entities": [
                        {
                            "name": "source",
                            "description": "source entity",
                            "table": "source_table",
                            "pathSegment": "source",
                            "linkName": "source",
                            "primaryKey":
                                {
                                    "name": "id",
                                    "description": "Unique identifier for the source entity",
                                    "type": "simple",
                                    "dataType": "uuid",
                                    "columnName": "source_id",
                                    "flags": [
                                        "readOnly"
                                    ],
                                    "constraints": [
                                        {
                                            "type": "required"
                                        },
                                        {
                                            "type": "unique"
                                        }
                                    ]
                                }
                        },
                        {
                            "name": "target",
                            "description": "target entity",
                            "table": "target_table",
                            "pathSegment": "target",
                            "linkName": "target",
                            "primaryKey":
                                {
                                    "name": "id",
                                    "description": "Unique identifier for the source entity",
                                    "type": "simple",
                                    "dataType": "uuid",
                                    "columnName": "source_id",
                                    "flags": [
                                        "readOnly"
                                    ],
                                    "constraints": [
                                        {
                                            "type": "required"
                                        },
                                        {
                                            "type": "unique"
                                        }
                                    ]
                                }
                        }
                    ],
                    "relations": [
                        {
                            "type": "one-to-one",
                            "sourceEndpoint":
                                {
                                    "entityName": "target",
                                    "name": "source",
                                    "pathSegment": "source",
                                    "linkName": "source"
                                },
                            "targetEndpoint":
                                {
                                    "entityName": "source",
                                    "flags": ["hidden"]
                                },
                            "targetReference":"source_ref"
                        }
                    ],
                    "settings": {}
                }
                """));
    }

    @Test
    void testManyToOneSerialization() {
        var sourceEntity = getEntity("source", "source entity", "source_table");

        var targetEntity = getEntity("target", "target entity", "target_table");

        var relation = ManyToOneRelation.builder()
                .sourceEndPoint(Relation.RelationEndPoint.builder()
                        .entity(sourceEntity.getName())
                        .name(RelationName.of("__internal_target_source"))
                        .flag(HiddenEndpointFlag.INSTANCE)
                        .build())
                .targetEndPoint(Relation.RelationEndPoint.builder()
                        .entity(targetEntity.getName())
                        .name(RelationName.of("source"))
                        .pathSegment(PathSegmentName.of("source"))
                        .linkName(LinkName.of("source"))
                        .build())
                .targetReference(ColumnName.of("target_ref"))
                .build();

        var app = Application.builder()
                .name(ApplicationName.of("Test Application"))
                .entities(List.of(sourceEntity, targetEntity))
                .relations(List.of(relation))
                .build();

        var converter = new DefaultApplicationSchemaConverter();

        var out = new ByteArrayOutputStream();
        converter.toJson(app, out);
        var json = out.toString(StandardCharsets.UTF_8);

        assertThat(json, sameJSONAs("""
                {
                    "$schema": "https://contentgrid.cloud/schemas/application-schema.json",
                    "applicationName": "Test Application",
                    "version": "1.0.0",
                    "entities": [
                        {
                            "name": "source",
                            "description": "source entity",
                            "table": "source_table",
                            "pathSegment": "source",
                            "linkName": "source",
                            "primaryKey":
                                {
                                    "name": "id",
                                    "description": "Unique identifier for the source entity",
                                    "type": "simple",
                                    "dataType": "uuid",
                                    "columnName": "source_id",
                                    "flags": [
                                        "readOnly"
                                    ],
                                    "constraints": [
                                        {
                                            "type": "required"
                                        },
                                        {
                                            "type": "unique"
                                        }
                                    ]
                                }
                        },
                        {
                            "name": "target",
                            "description": "target entity",
                            "table": "target_table",
                            "pathSegment": "target",
                            "linkName": "target",
                            "primaryKey":
                                {
                                    "name": "id",
                                    "description": "Unique identifier for the source entity",
                                    "type": "simple",
                                    "dataType": "uuid",
                                    "columnName": "source_id",
                                    "flags": [
                                        "readOnly"
                                    ],
                                    "constraints": [
                                        {
                                            "type": "required"
                                        },
                                        {
                                            "type": "unique"
                                        }
                                    ]
                                }
                        }
                    ],
                    "relations": [
                        {
                            "type": "one-to-many",
                            "sourceEndpoint":
                                {
                                    "entityName": "target",
                                    "name": "source",
                                    "pathSegment": "source",
                                    "linkName": "source"
                                },
                            "targetEndpoint":
                                {
                                    "entityName": "source",
                                    "name": "__internal_target_source",
                                    "flags": [ "hidden" ]
                                },
                            "sourceReference":"target_ref"
                        }
                    ],
                    "settings": {}
                }
                """));
    }

    public static Stream<Arguments> searchFilter_ownerPath() {
        return Stream.of(
                Arguments.argumentSet("default ownerPath", PropertyPath.toAttribute(AttributeName.of("test_attr")), ""),
                Arguments.argumentSet("ownerPath to entity itself", null, "\"virtualOwnerPath\": [],"),
                Arguments.argumentSet("ownerPath to other attribute", PropertyPath.toAttribute(AttributeName.of("second_attr")), "\"virtualOwnerPath\": [{ \"type\": \"attr\", \"name\": \"second_attr\" }],")
        );
    }

    @ParameterizedTest
    @MethodSource
    void searchFilter_ownerPath(PropertyPath ownerPath, String jsonData) {
        var app = Application.builder()
                .name(ApplicationName.of("Test Application"))
                .entity(Entity.builder()
                        .name(EntityName.of("test"))
                        .table(TableName.of("test"))
                        .pathSegment(PathSegmentName.of("tests"))
                        .linkName(LinkName.of("test"))
                        .attribute(SimpleAttribute.builder()
                                .name(AttributeName.of("test_attr"))
                                .type(Type.TEXT)
                                .column(ColumnName.of("test_column"))
                                .build())
                        .attribute(SimpleAttribute.builder()
                                .name(AttributeName.of("second_attr"))
                                .type(Type.TEXT)
                                .column(ColumnName.of("second_column"))
                                .build())
                        .searchFilter(AttributeSearchFilter.builder()
                                .name(FilterName.of("test_attr~eq"))
                                .attributePath(PropertyPath.toAttribute(AttributeName.of("test_attr")))
                                .ownerPath(ownerPath)
                                .operation(Operation.EXACT)
                                .build()
                        )
                        .build())
                .build();

        var converter = new DefaultApplicationSchemaConverter();

        var out = new ByteArrayOutputStream();
        converter.toJson(app, out);
        var json = out.toString(StandardCharsets.UTF_8);

        assertThat(json, sameJSONAs("""
                {
                    "$schema": "https://contentgrid.cloud/schemas/application-schema.json",
                    "applicationName": "Test Application",
                    "version": "1.0.0",
                    "entities": [
                        {
                            "name": "test",
                            "table": "test",
                            "pathSegment": "tests",
                            "linkName": "test",
                            "primaryKey":
                                {
                                    "name": "id",
                                    "type": "simple",
                                    "dataType": "uuid",
                                    "columnName": "id",
                                    "flags": [
                                        "readOnly"
                                    ]
                                },
                            "attributes": [
                              {
                                  "type": "simple",
                                  "dataType": "text",
                                  "name": "test_attr",
                                  "columnName": "test_column"
                              },
                              {
                                  "type": "simple",
                                  "dataType": "text",
                                  "name": "second_attr",
                                  "columnName": "second_column"
                              }
                            ],
                            "searchFilters": [
                              {
                                "name": "test_attr~eq",
                                %s
                                "attributePath": [{"type":  "attr", "name": "test_attr"}],
                                "type": "exact"
                              }
                            ]
                        }
                    ],
                    "relations": [],
                    "settings": {}
                }
                """.formatted(jsonData)));
    }

    private static Entity getEntity(String name, String description, String table) {
        return Entity.builder()
                .name(EntityName.of(name))
                .description(description)
                .table(TableName.of(table))
                .pathSegment(PathSegmentName.of(name))
                .linkName(LinkName.of(name))
                .primaryKey(
                        getPrimaryKey()
                )
                .build();
    }

    private static SimpleAttribute getPrimaryKey() {
        return SimpleAttribute.builder()
                .name(AttributeName.of("id"))
                .description("Unique identifier for the source entity")
                .type(Type.UUID)
                .column(ColumnName.of("source_id"))
                .flag(ReadOnlyFlag.INSTANCE)
                .constraint(Constraint.required())
                .constraint(Constraint.unique())
                .build();
    }
}
