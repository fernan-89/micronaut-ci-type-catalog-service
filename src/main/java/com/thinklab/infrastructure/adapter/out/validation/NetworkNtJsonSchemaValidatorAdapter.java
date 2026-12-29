package com.thinklab.infrastructure.adapter.out.validation;

import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import com.thinklab.domain.exception.InvalidJsonSchemaDefinitionException;
import com.thinklab.domain.port.JsonSchemaValidatorPort;
import jakarta.inject.Singleton;

/**
 * Validates that a supplied string is a well-formed JSON Schema document, using
 * {@code networknt/json-schema-validator} (draft 2020-12). Compiling the schema, with everything it
 * refers to, is enough to catch malformed JSON and structurally invalid schemas eagerly, at write
 * time — before a definition can ever become ACTIVE and silently break every future validation call
 * against it. A schema refers only to itself: the library does not fetch documents from other addresses.
 */
@Singleton
public class NetworkNtJsonSchemaValidatorAdapter implements JsonSchemaValidatorPort {

    private final SchemaRegistry registry = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12);

    @Override
    public void validateSyntax(String jsonSchema) {
        try {
            registry.getSchema(jsonSchema).initializeValidators();
        } catch (RuntimeException e) {
            throw new InvalidJsonSchemaDefinitionException(
                    "The supplied text is not a valid JSON Schema document: " + e.getMessage(), e);
        }
    }
}
