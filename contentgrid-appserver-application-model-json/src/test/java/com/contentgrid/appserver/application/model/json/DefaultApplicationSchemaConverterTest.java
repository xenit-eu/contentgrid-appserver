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
import com.contentgrid.appserver.application.model.values.LinkName;
import com.contentgrid.appserver.application.model.values.PathSegmentName;
import com.contentgrid.appserver.application.model.values.RelationName;
import com.contentgrid.appserver.application.model.values.SchemaName;
import com.contentgrid.appserver.application.model.values.TableName;
import com.contentgrid.appserver.application.model.exceptions.InvalidArgumentModelException;
import com.contentgrid.appserver.application.model.json.exceptions.InvalidAttributeTypeException;
import com.contentgrid.appserver.application.model.json.exceptions.InvalidJsonException;
import com.contentgrid.appserver.application.model.json.exceptions.SchemaValidationException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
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

    private static final String VERSIONING_ENABLED_ENTITY_JSON = """
            {
                "$schema": "https://contentgrid.cloud/schemas/application-schema.json",
                "applicationName": "versioned-application",
                "version": "1.0.0",
                "entities": [
                    {
                        "name": "company_invoice",
                        "table": "company_invoice",
                        "pathSegment": "company-invoices",
                        "linkName": "company-invoices",
                        "versioningEnabled": %s,
                        "primaryKey": {
                            "name": "id",
                            "type": "simple",
                            "columnName": "id",
                            "dataType": "uuid",
                            "flags": [
                                "readOnly"
                            ]
                        },
                        "attributes": [
                            {
                                "name": "number",
                                "type": "simple",
                                "columnName": "number",
                                "dataType": "text"
                            }
                        ]
                    }
                ],
                "relations": [],
                "settings": {}
            }
            """;

    @Test
    void versioningEnabledIsReadFromJson() throws Exception {
        var app = convert(VERSIONING_ENABLED_ENTITY_JSON.formatted(true));

        var entity = app.getRequiredEntityByName(EntityName.of("company_invoice"));
        assertTrue(entity.isVersioningEnabled());
    }

    @Test
    void versioningIsDisabledWhenAbsentFromJson() throws Exception {
        var app = convert(VERSIONING_ENABLED_ENTITY_JSON.formatted(false));

        var entity = app.getRequiredEntityByName(EntityName.of("company_invoice"));
        assertFalse(entity.isVersioningEnabled());
    }

    @Test
    void versioningOptInRoundTripsJson() throws Exception {
        var jsonSource = VERSIONING_ENABLED_ENTITY_JSON.formatted(true);
        var converter = new DefaultApplicationSchemaConverter();
        var app = converter.convert(new ByteArrayInputStream(jsonSource.getBytes(StandardCharsets.UTF_8)));

        var out = new ByteArrayOutputStream();
        converter.toJson(app, out);

        assertThat(out.toString(StandardCharsets.UTF_8), sameJSONAs(jsonSource));
    }

    @Test
    void versioningOptOutIsOmittedFromJson() throws Exception {
        var jsonSource = VERSIONING_ENABLED_ENTITY_JSON.formatted(false).replace("\"versioningEnabled\": false,", "");
        var converter = new DefaultApplicationSchemaConverter();
        var app = converter.convert(new ByteArrayInputStream(jsonSource.getBytes(StandardCharsets.UTF_8)));

        var out = new ByteArrayOutputStream();
        converter.toJson(app, out);

        assertThat(out.toString(StandardCharsets.UTF_8), sameJSONAs(jsonSource));
    }

    @Test
    void versioningIsRejectedOnRelationEndpoint() {
        var json = """
                {
                    "$schema": "https://contentgrid.cloud/schemas/application-schema.json",
                    "applicationName": "versioned-relation-application",
                    "version": "1.0.0",
                    "entities": [
                        {
                            "name": "company",
                            "table": "company",
                            "pathSegment": "companies",
                            "linkName": "companies",
                            "versioningEnabled": true,
                            "primaryKey": {
                                "name": "id",
                                "type": "simple",
                                "columnName": "id",
                                "dataType": "uuid",
                                "flags": [
                                    "readOnly"
                                ]
                            },
                            "attributes": [
                                {
                                    "name": "name",
                                    "type": "simple",
                                    "columnName": "name",
                                    "dataType": "text"
                                }
                            ]
                        },
                        {
                            "name": "personal_bill",
                            "table": "personal_bill",
                            "pathSegment": "personal-bills",
                            "linkName": "personal-bills",
                            "primaryKey": {
                                "name": "id",
                                "type": "simple",
                                "columnName": "id",
                                "dataType": "uuid",
                                "flags": [
                                    "readOnly"
                                ]
                            }
                        }
                    ],
                    "relations": [
                        {
                            "type": "one-to-many",
                            "sourceEndpoint": {
                                "entityName": "company"
                            },
                            "targetEndpoint": {
                                "entityName": "personal_bill",
                                "name": "personalBills",
                                "pathSegment": "personal-bills",
                                "linkName": "personal-bills"
                            },
                            "sourceReference": "company_id"
                        }
                    ]
                }
                """;

        var exception = assertThrows(InvalidArgumentModelException.class, () -> convert(json));
        assertTrue(exception.getMessage().contains("company"));
        assertTrue(exception.getMessage().contains("relation"));
    }

    private static Application convert(String json) throws InvalidJsonException {
        return new DefaultApplicationSchemaConverter().convert(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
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
