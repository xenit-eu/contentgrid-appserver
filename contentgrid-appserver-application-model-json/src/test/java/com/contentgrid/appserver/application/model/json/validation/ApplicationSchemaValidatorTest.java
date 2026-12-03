package com.contentgrid.appserver.application.model.json.validation;


import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.contentgrid.appserver.application.model.json.exceptions.SchemaValidationException;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import com.networknt.schema.dialect.DialectId;
import org.junit.jupiter.api.Test;

class ApplicationSchemaValidatorTest {
    @Test
    void jsonSchemaIsValid() {
        var schema = ApplicationSchemaValidator.schema;

        var metaSchemaValidation = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
                .getSchema(SchemaLocation.of(DialectId.DRAFT_2020_12))
                .validate(schema.getSchemaNode());
        assertThat(metaSchemaValidation, empty());
    }

    @Test
    void invalidJsonReportsErrors() {
        var validator = new ApplicationSchemaValidator();

        var exception = assertThrows(SchemaValidationException.class, () -> validator.validate("""
                {"applicationName": 5, "version": "1.0.0", "entities": []}
                """));
        assertThat(exception.getMessage(),
                equalTo("Invalid JSON schema: Error at /applicationName: integer found, string expected"));
    }

}