package com.calpano.portabletext;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * A block of text, such as a paragraph, a heading or an item of a list.
 *
 * @param type usually {@code block}
 * @param style what the block as a whole looks like, such as {@code normal} or {@code h1}; {@code null} when not given
 * @param children spans, and objects among them
 * @param markDefs the data that the keys in the spans' marks stand for; {@code null} when not given
 * @param listItem the kind of list that this is an item of, or {@code null}
 * @param level how deep the item is nested, from 1; {@code null} when not given
 * @param more further fields
 */
public record Block(
        String type,
        String key,
        String style,
        List<Node> children,
        List<ObjectNode> markDefs,
        String listItem,
        Integer level,
        Map<String, Object> more)
        implements Node {

    public static final String TYPE = "block";

    public Block {
        if (type == null) {
            throw new IllegalArgumentException("a block needs a type");
        }
        children = List.copyOf(children);
        markDefs = markDefs == null ? null : List.copyOf(markDefs);
        more = Json.copy(more);
    }

    public static Block of(String style, Node... children) {
        return new Block(TYPE, null, style, List.of(children), List.of(), null, null, Map.of());
    }

    public static Block item(String listItem, int level, Node... children) {
        return new Block(TYPE, null, "normal", List.of(children), List.of(), listItem, level, Map.of());
    }

    public boolean isListItem() {
        return listItem != null;
    }

    public int levelOrFirst() {
        return level == null ? 1 : level;
    }

    public String styleOrNormal() {
        return style == null ? "normal" : style;
    }

    public List<ObjectNode> markDefsOrNone() {
        return markDefs == null ? List.of() : markDefs;
    }

    /** The definition that a mark is the key of, or {@code null} when the mark is a decorator. */
    public ObjectNode markDef(String mark) {
        for (ObjectNode definition : markDefsOrNone()) {
            if (mark.equals(definition.key())) {
                return definition;
            }
        }
        return null;
    }

    @Override
    public Block withKey(String replacement) {
        return new Block(type, replacement, style, children, markDefs, listItem, level, more);
    }

    public Block withStyle(String replacement) {
        return new Block(type, key, replacement, children, markDefs, listItem, level, more);
    }

    public Block withChildren(List<? extends Node> replacement) {
        return new Block(type, key, style, List.copyOf(replacement), markDefs, listItem, level, more);
    }

    public Block withMarkDefs(List<ObjectNode> replacement) {
        return new Block(type, key, style, children, replacement, listItem, level, more);
    }

    public Block withList(String kind, Integer depth) {
        return new Block(type, key, style, children, markDefs, kind, depth, more);
    }

    public Block withMore(Map<String, Object> replacement) {
        return new Block(type, key, style, children, markDefs, listItem, level, replacement);
    }

    /** The same with a further field set. */
    public Block with(String name, Object value) {
        Map<String, Object> changed = new LinkedHashMap<>(more);
        changed.put(name, value);
        return withMore(changed);
    }

    static boolean readable(Map<String, ?> json) {
        return !((String) json.get("_type")).startsWith("@")
                && json.get("children") instanceof List<?> children
                && children.stream().allMatch(Block::isNode)
                && (json.get("markDefs") == null
                        || json.get("markDefs") instanceof List<?> definitions
                                && definitions.stream().allMatch(it ->
                                        isNode(it) && ((Map<?, ?>) it).get("_key") instanceof String))
                && text(json.get("style"))
                && text(json.get("listItem"))
                && (json.get("level") == null || json.get("level") instanceof Integer
                        || json.get("level") instanceof Long level && level == level.intValue());
    }

    private static boolean isNode(Object value) {
        return value instanceof Map<?, ?> map && map.get("_type") instanceof String;
    }

    private static boolean text(Object value) {
        return value == null || value instanceof String;
    }

    static Block read(Map<String, ?> json) {
        Map<String, Object> more = new LinkedHashMap<>(json);
        List.of("_type", "_key", "style", "children", "markDefs", "listItem", "level").forEach(more::remove);
        List<ObjectNode> markDefs = null;
        if (json.get("markDefs") instanceof List<?> list) {
            markDefs = new ArrayList<>();
            for (Object it : list) {
                markDefs.add(ObjectNode.read(Json.object(it)));
            }
        }
        return new Block(
                (String) json.get("_type"),
                (String) json.get("_key"),
                (String) json.get("style"),
                PortableText.nodes((List<?>) json.get("children")),
                markDefs,
                (String) json.get("listItem"),
                json.get("level") == null ? null : ((Number) json.get("level")).intValue(),
                more);
    }

    @Override
    public Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("_type", type);
        if (key != null) {
            json.put("_key", key);
        }
        if (style != null) {
            json.put("style", style);
        }
        if (listItem != null) {
            json.put("listItem", listItem);
        }
        if (level != null) {
            json.put("level", (long) level);
        }
        json.put("children", children.stream().map(Node::toJson).collect(Collectors.toUnmodifiableList()));
        if (markDefs != null) {
            json.put("markDefs", markDefs.stream().map(Node::toJson).collect(Collectors.toUnmodifiableList()));
        }
        json.putAll(more);
        return json;
    }
}
