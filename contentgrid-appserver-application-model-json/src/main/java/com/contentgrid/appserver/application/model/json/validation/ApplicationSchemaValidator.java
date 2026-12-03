package com.contentgrid.appserver.application.model.json.validation;

import com.contentgrid.appserver.application.model.json.exceptions.SchemaValidationException;
import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.util.stream.Collectors;

public class ApplicationSchemaValidator {

    /* package-private for testing */
    static final Schema schema = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12, builder -> builder.schemaIdResolvers(
                    schemaIdResolvers -> schemaIdResolvers.mapPrefix("https://contentgrid.cloud/schemas/", "classpath:/schemas/")))
            .getSchema(SchemaLocation.of("https://contentgrid.cloud/schemas/application-schema.json"));


    public void validate(String json) throws SchemaValidationException {
        var validationResult = schema.validate(json, InputFormat.JSON);
        if (!validationResult.isEmpty()) {
            String errorMessage = validationResult.stream()
                    .map(error -> String.format("Error at %s: %s", error.getInstanceLocation(), error.getMessage()))
                    .collect(Collectors.joining(", "));
            throw new SchemaValidationException("Invalid JSON schema: " + errorMessage);
        }
    }

}
