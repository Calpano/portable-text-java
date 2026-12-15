package com.calpano.portabletext;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Says what in Portable Text is not as the specification, or a schema, has it. */
public final class Validator {

    /** @param path where, from the top: positions in arrays and names of fields */
    public record Problem(String path, String message) {

        @Override
        public String toString() {
            return path + ": " + message;
        }
    }

    private final Schema schema;
    private final List<Problem> problems = new ArrayList<>();

    private Validator(Schema schema) {
        this.schema = schema;
    }

    /** @param schema what there may be, or {@code null} for anything */
    public static List<Problem> validate(List<? extends Node> nodes, Schema schema) {
        Validator validator = new Validator(schema);
        validator.keys(nodes, "");
        for (int i = 0; i < nodes.size(); i++) {
            validator.node(nodes.get(i), "[" + i + "]");
        }
        return validator.problems;
    }

    private void problem(String path, String message) {
        problems.add(new Problem(path, message));
    }

    private void node(Node node, String path) {
        switch (node) {
            case Span span -> problem(path, "a span is outside a block");
            case Block block -> block(block, path);
            case ObjectNode object -> {
                if (object.type().equals(Block.TYPE)) {
                    problem(path, "a block is malformed");
                } else if (schema != null) {
                    object(object, schema.blockObject(object.type()), "block object", path);
                }
            }
        }
    }

    private void block(Block block, String path) {
        if (block.type().isEmpty()) {
            problem(path, "the type is empty");
        }
        if (block.level() != null && block.level() < 1) {
            problem(path, "the level is below 1");
        }
        keys(block.children(), path + ".children");
        keys(block.markDefsOrNone(), path + ".markDefs");
        if (schema != null) {
            known(schema.styles(), block.style(), "style", path);
            known(schema.lists(), block.listItem(), "list", path);
            block.more().keySet().stream().filter(field -> !schema.hasBlockField(field))
                    .forEach(field -> problem(path, "the schema has no block field " + field));
            for (int i = 0; i < block.markDefsOrNone().size(); i++) {
                ObjectNode definition = block.markDefsOrNone().get(i);
                object(definition, schema.annotation(definition.type()), "annotation", path + ".markDefs[" + i + "]");
            }
        }
        for (int i = 0; i < block.children().size(); i++) {
            String at = path + ".children[" + i + "]";
            switch (block.children().get(i)) {
                case Span span -> {
                    for (String mark : span.marksOrNone()) {
                        if (schema != null && block.markDef(mark) == null && !schema.decorators().contains(mark)) {
                            problem(at, "the mark " + mark + " is neither a decorator nor defined");
                        }
                    }
                }
                case Block inner -> problem(at, "a block is in a block");
                case ObjectNode object -> {
                    if (object.type().equals(Span.TYPE)) {
                        problem(at, "a span is malformed");
                    } else if (schema != null) {
                        object(object, schema.inlineObject(object.type()), "inline object", at);
                    }
                }
            }
        }
    }

    private void known(List<String> names, String name, String what, String path) {
        if (name != null && !names.contains(name)) {
            problem(path, "the schema has no " + what + " " + name);
        }
    }

    private void object(ObjectNode object, Schema.Type type, String what, String path) {
        if (type == null) {
            problem(path, "the schema has no " + what + " " + object.type());
            return;
        }
        object.fields().forEach((name, value) -> field(type, name, value, path));
    }

    private void field(Schema.Type type, String name, Object value, String path) {
        Schema.Field field = type.fields().stream().filter(it -> it.name().equals(name)).findFirst().orElse(null);
        if (field == null) {
            problem(path, "the schema has no field " + name + " of " + type.name());
            return;
        }
        boolean fits = value == null || switch (field.kind()) {
            case STRING -> value instanceof String;
            case NUMBER -> value instanceof Number;
            case BOOLEAN -> value instanceof Boolean;
            case OBJECT -> value instanceof Map<?, ?>;
            case ARRAY -> value instanceof List<?>;
        };
        if (!fits) {
            problem(path + "." + name, "this is not of the kind " + field.kind().name().toLowerCase(java.util.Locale.ROOT));
        }
        if (fits && value instanceof List<?> list && !field.of().isEmpty()) {
            List<Node> nodes = PortableText.nodes(list);
            keys(nodes, path + "." + name);
            for (int i = 0; i < nodes.size(); i++) {
                member(nodes.get(i), field, path + "." + name + "[" + i + "]");
            }
        }
    }

    private void member(Node node, Schema.Field field, String path) {
        Schema.Type type = field.of().stream().filter(it -> it.name().equals(node.type())).findFirst().orElse(null);
        if (node instanceof Block block && type != null) {
            block(block, path);
        } else if (node instanceof ObjectNode object && type != null) {
            // A type that is named without its fields is one of the schema's.
            Schema.Type declared = type.fields().isEmpty() ? schema.blockObject(type.name()) : type;
            if (declared != null) {
                object(object, declared, "block object", path);
            }
        } else {
            problem(path, "the schema does not allow " + node.type() + " here");
        }
    }

    private void keys(List<? extends Node> siblings, String path) {
        Set<String> seen = new HashSet<>();
        for (Node node : siblings) {
            if (node.key() != null && !seen.add(node.key())) {
                problem(path.isEmpty() ? "[]" : path, "the key " + node.key() + " is there twice");
            }
        }
    }
}
