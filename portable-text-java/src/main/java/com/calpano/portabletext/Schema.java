package com.calpano.portabletext;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

/**
 * Which styles, lists, marks and objects there are.
 *
 * @param blockFields fields of a block beyond those that the specification names
 * @param blockObjects objects between blocks
 * @param inlineObjects objects among the spans of a block
 */
public record Schema(
        List<Field> blockFields,
        List<String> styles,
        List<String> lists,
        List<String> decorators,
        List<Type> annotations,
        List<Type> blockObjects,
        List<Type> inlineObjects) {

    /** What a field of a {@link Type} holds. */
    public enum Kind {
        STRING,
        NUMBER,
        BOOLEAN,
        OBJECT,
        ARRAY
    }

    /** @param of the types that an array holds, with {@code block} for blocks of text; none when that is not said */
    public record Field(String name, Kind kind, List<Type> of) {

        public Field {
            of = List.copyOf(of);
        }

        public static Field string(String name) {
            return new Field(name, Kind.STRING, List.of());
        }

        public static Field number(String name) {
            return new Field(name, Kind.NUMBER, List.of());
        }

        public static Field bool(String name) {
            return new Field(name, Kind.BOOLEAN, List.of());
        }

        public static Field object(String name) {
            return new Field(name, Kind.OBJECT, List.of());
        }

        public static Field array(String name, Type... of) {
            return new Field(name, Kind.ARRAY, List.of(of));
        }
    }

    public record Type(String name, List<Field> fields) {

        public Type {
            fields = List.copyOf(fields);
        }

        public static Type of(String name, Field... fields) {
            return new Type(name, List.of(fields));
        }

        public boolean hasField(String field) {
            return fields.stream().anyMatch(it -> it.name().equals(field));
        }
    }

    public Schema {
        blockFields = List.copyOf(blockFields);
        styles = List.copyOf(styles);
        lists = List.copyOf(lists);
        decorators = List.copyOf(decorators);
        annotations = List.copyOf(annotations);
        blockObjects = List.copyOf(blockObjects);
        inlineObjects = List.copyOf(inlineObjects);
    }

    /** With nothing but the style {@code normal}. */
    public static Schema empty() {
        return new Schema(List.of(), List.of("normal"), List.of(), List.of(), List.of(), List.of(), List.of());
    }

    public boolean hasBlockField(String name) {
        return blockFields.stream().anyMatch(it -> it.name().equals(name));
    }

    /** The annotation, or {@code null}. */
    public Type annotation(String name) {
        return find(annotations, name);
    }

    /** The object between blocks, or {@code null}. */
    public Type blockObject(String name) {
        return find(blockObjects, name);
    }

    /** The object among spans, or {@code null}. */
    public Type inlineObject(String name) {
        return find(inlineObjects, name);
    }

    private static Type find(List<Type> types, String name) {
        return types.stream().filter(it -> it.name().equals(name)).findFirst().orElse(null);
    }

    public Schema withBlockFields(Field... fields) {
        return new Schema(List.of(fields), styles, lists, decorators, annotations, blockObjects, inlineObjects);
    }

    public Schema withStyles(String... names) {
        return new Schema(blockFields, List.of(names), lists, decorators, annotations, blockObjects, inlineObjects);
    }

    public Schema withLists(String... names) {
        return new Schema(blockFields, styles, List.of(names), decorators, annotations, blockObjects, inlineObjects);
    }

    public Schema withDecorators(String... names) {
        return new Schema(blockFields, styles, lists, List.of(names), annotations, blockObjects, inlineObjects);
    }

    public Schema withAnnotations(Type... types) {
        return new Schema(blockFields, styles, lists, decorators, List.of(types), blockObjects, inlineObjects);
    }

    public Schema withBlockObjects(Type... types) {
        return new Schema(blockFields, styles, lists, decorators, annotations, List.of(types), inlineObjects);
    }

    public Schema withInlineObjects(Type... types) {
        return new Schema(blockFields, styles, lists, decorators, annotations, blockObjects, List.of(types));
    }

    /** The same without some names, wherever they are. */
    public Schema without(String... names) {
        List<String> gone = List.of(names);
        UnaryOperator<List<String>> keep = it -> it.stream().filter(name -> !gone.contains(name)).collect(Collectors.toUnmodifiableList());
        UnaryOperator<List<Type>> keepTypes = it -> it.stream().filter(type -> !gone.contains(type.name())).collect(Collectors.toUnmodifiableList());
        List<Field> fields = new ArrayList<>(blockFields);
        fields.removeIf(field -> gone.contains(field.name()));
        return new Schema(fields, keep.apply(styles), keep.apply(lists), keep.apply(decorators),
                keepTypes.apply(annotations), keepTypes.apply(blockObjects), keepTypes.apply(inlineObjects));
    }
}
