package com.calpano.portabletext;

import java.util.Map;

/** Anything with a {@code _type}: a block of text, a span in one, or an object of any other kind. */
public sealed interface Node permits Block, Span, ObjectNode {

    /** The {@code _type}. */
    String type();

    /** The {@code _key}, or {@code null} when there is none. */
    String key();

    Node withKey(String key);

    /** As JSON: maps, lists, strings, {@code Long}, {@code BigDecimal}, {@code Boolean} and {@code null}. */
    Map<String, Object> toJson();

    /** What the JSON object is, or {@code null} when it has no {@code _type} and so is no node. */
    static Node of(Map<String, ?> json) {
        if (!(json.get("_type") instanceof String type)) {
            return null;
        }
        Object key = json.get("_key");
        if (key == null || key instanceof String) {
            if (type.equals("span") && json.get("text") instanceof String && strings(json.get("marks"))) {
                return Span.read(json);
            }
            if (Block.readable(json)) {
                return Block.read(json);
            }
        }
        return ObjectNode.read(json);
    }

    private static boolean strings(Object value) {
        return value == null
                || value instanceof java.util.List<?> list && list.stream().allMatch(it -> it instanceof String);
    }
}
