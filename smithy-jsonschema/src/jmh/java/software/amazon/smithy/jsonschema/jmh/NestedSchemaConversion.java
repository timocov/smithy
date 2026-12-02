/*
 * Copyright Amazon.com, Inc. or its affiliates. All Rights Reserved.
 * SPDX-License-Identifier: Apache-2.0
 */
package software.amazon.smithy.jsonschema.jmh;

import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;
import software.amazon.smithy.jsonschema.JsonSchemaConfig;
import software.amazon.smithy.jsonschema.JsonSchemaConverter;
import software.amazon.smithy.jsonschema.SchemaDocument;
import software.amazon.smithy.model.Model;
import software.amazon.smithy.model.loader.ModelAssembler;
import software.amazon.smithy.model.node.Node;
import software.amazon.smithy.model.shapes.EnumShape;
import software.amazon.smithy.model.shapes.ListShape;
import software.amazon.smithy.model.shapes.MapShape;
import software.amazon.smithy.model.shapes.OperationShape;
import software.amazon.smithy.model.shapes.ServiceShape;
import software.amazon.smithy.model.shapes.ShapeId;
import software.amazon.smithy.model.shapes.StringShape;
import software.amazon.smithy.model.shapes.StructureShape;
import software.amazon.smithy.model.shapes.UnionShape;
import software.amazon.smithy.model.traits.DefaultTrait;
import software.amazon.smithy.model.traits.InputTrait;
import software.amazon.smithy.model.traits.OutputTrait;
import software.amazon.smithy.model.traits.PatternTrait;
import software.amazon.smithy.utils.SetUtils;

/**
 * Converts a model whose schemas have nested schemas (properties, items,
 * additionalProperties, allOf, oneOf) with and without disabled features.
 */
@Warmup(iterations = 5, time = 2)
@Measurement(iterations = 5, time = 2)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Fork(2)
public class NestedSchemaConversion {

    private static final ShapeId SERVICE = ShapeId.from("smithy.benchmark#BenchmarkService");

    @State(Scope.Thread)
    public static class ConversionState {

        @Param({"50", "200"})
        public int operationCount;

        @Param({"false", "true"})
        public boolean disableFeatures;

        public Model model;
        public JsonSchemaConfig config;

        @Setup
        public void prepare() {
            model = buildModel(operationCount);
            config = new JsonSchemaConfig();
            config.setService(SERVICE);
            config.setUnionStrategy(JsonSchemaConfig.UnionStrategy.ONE_OF);
            config.setDisableFeatures(disableFeatures
                    ? SetUtils.of("default", "pattern", "propertyNames")
                    : SetUtils.of());
        }

        private static Model buildModel(int numOperations) {
            ModelAssembler assembler = new ModelAssembler();
            String ns = SERVICE.getNamespace();

            // Enum used for member defaults (converted to allOf with a default)
            EnumShape kind = EnumShape.builder()
                    .id(ShapeId.fromParts(ns, "Kind"))
                    .addMember("A", "A")
                    .addMember("B", "B")
                    .addMember("C", "C")
                    .build();
            assembler.addShape(kind);

            // Map key with a pattern (converted to propertyNames)
            StringShape tagKey = StringShape.builder()
                    .id(ShapeId.fromParts(ns, "TagKey"))
                    .addTrait(new PatternTrait("^[a-z]+$"))
                    .build();
            assembler.addShape(tagKey);

            ServiceShape.Builder serviceBuilder = ServiceShape.builder()
                    .id(SERVICE)
                    .version("2024-01-01");

            for (int i = 0; i < numOperations; i++) {
                String opName = "Operation" + i;
                ShapeId inputId = ShapeId.fromParts(ns, opName + "Input");
                ShapeId outputId = ShapeId.fromParts(ns, opName + "Output");
                ShapeId itemListId = ShapeId.fromParts(ns, opName + "Items");
                ShapeId itemId = ShapeId.fromParts(ns, opName + "Item");
                ShapeId tagsId = ShapeId.fromParts(ns, opName + "Tags");
                ShapeId choiceId = ShapeId.fromParts(ns, opName + "Choice");
                ShapeId opId = ShapeId.fromParts(ns, opName);

                // Item structure with a pattern and an enum default
                StructureShape item = StructureShape.builder()
                        .id(itemId)
                        .addMember("id",
                                ShapeId.from("smithy.api#String"),
                                b -> b.addTrait(new PatternTrait("^[0-9]+$")))
                        .addMember("kind",
                                kind.getId(),
                                b -> b.addTrait(new DefaultTrait(Node.from("B"))))
                        .build();
                assembler.addShape(item);

                // List shape (converted to items)
                ListShape itemList = ListShape.builder()
                        .id(itemListId)
                        .member(itemId)
                        .build();
                assembler.addShape(itemList);

                // Map shape (converted to propertyNames and additionalProperties)
                MapShape tags = MapShape.builder()
                        .id(tagsId)
                        .key(tagKey.getId())
                        .value(ShapeId.from("smithy.api#String"))
                        .build();
                assembler.addShape(tags);

                // Union shape (converted to oneOf)
                UnionShape choice = UnionShape.builder()
                        .id(choiceId)
                        .addMember("first", ShapeId.from("smithy.api#String"))
                        .addMember("second", itemId)
                        .build();
                assembler.addShape(choice);

                // Input structure with patterns, defaults and nested shapes
                StructureShape input = StructureShape.builder()
                        .id(inputId)
                        .addTrait(new InputTrait())
                        .addMember("name",
                                ShapeId.from("smithy.api#String"),
                                b -> b.addTrait(new PatternTrait("^[a-z]+$")))
                        .addMember("kind",
                                kind.getId(),
                                b -> b.addTrait(new DefaultTrait(Node.from("A"))))
                        .addMember("count",
                                ShapeId.from("smithy.api#Integer"),
                                b -> b.addTrait(new DefaultTrait(Node.from(0))))
                        .addMember("items", itemListId)
                        .addMember("tags", tagsId)
                        .addMember("choice", choiceId)
                        .build();
                assembler.addShape(input);

                // Output structure
                StructureShape output = StructureShape.builder()
                        .id(outputId)
                        .addTrait(new OutputTrait())
                        .addMember("result", ShapeId.from("smithy.api#String"))
                        .build();
                assembler.addShape(output);

                // Operation
                OperationShape operation = OperationShape.builder()
                        .id(opId)
                        .input(inputId)
                        .output(outputId)
                        .build();
                assembler.addShape(operation);

                serviceBuilder.addOperation(opId);
            }

            assembler.addShape(serviceBuilder.build());
            return assembler.disableValidation().assemble().unwrap();
        }
    }

    @Benchmark
    public SchemaDocument convert(ConversionState state) {
        return JsonSchemaConverter.builder()
                .model(state.model)
                .config(state.config)
                .rootShape(SERVICE)
                .build()
                .convert();
    }
}
