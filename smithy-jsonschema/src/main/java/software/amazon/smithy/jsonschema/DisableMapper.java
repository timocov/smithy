/*
 * Copyright Amazon.com, Inc. or its affiliates. All Rights Reserved.
 * SPDX-License-Identifier: Apache-2.0
 */
package software.amazon.smithy.jsonschema;

import java.util.Set;
import software.amazon.smithy.model.shapes.Shape;

/**
 * Removes keywords from a Schema builder, and from the schemas nested in it,
 * that have been disabled using {@link JsonSchemaConfig#setDisableFeatures}.
 */
final class DisableMapper implements JsonSchemaMapper {
    @Override
    public byte getOrder() {
        return 120;
    }

    @Override
    public Schema.Builder updateSchema(Shape shape, Schema.Builder schema, JsonSchemaConfig config) {
        Set<String> features = config.getDisableFeatures();
        if (!features.isEmpty()) {
            features.forEach(schema::disableProperty);
            schema.applyRecursively(nested -> removeKeywords(nested, features));
        }
        return schema;
    }

    private static Schema removeKeywords(Schema schema, Set<String> keywords) {
        if (keywords.stream().noneMatch(schema::hasKeyword)) {
            return schema;
        }
        Schema.Builder builder = schema.toBuilder();
        keywords.forEach(builder::disableProperty);
        return builder.build();
    }
}
