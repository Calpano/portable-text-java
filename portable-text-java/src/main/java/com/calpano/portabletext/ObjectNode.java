package com.calpano.portabletext;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * An object that is neither a block of text nor a span: an image, code, a table, the definition of a
 * mark, or any data.
 *
 * @param fields all but {@code _type} and {@code _key}, as JSON
 */
public record ObjectNode(String type, String key, Map<String, Object> fields) implements Node {

    public ObjectNode {
        if (type == null) {
            throw new IllegalArgumentException("an object needs a type");
        }
        fields = Json.copy(fields);
    }

    @Override
    public ObjectNode withKey(String replacement) {
        return new ObjectNode(type, replacement, fields);
    }

    /** The same with a field set, or removed when the value is {@code null}. */
    public ObjectNode with(String name, Object value) {
        Map<String, Object> changed = new LinkedHashMap<>(fields);
        if (value == null) {
            changed.remove(name);
        } else {
            changed.put(name, value);
        }
        return new ObjectNode(type, key, changed);
    }

    public Object get(String name) {
        return fields.get(name);
    }

    /** A field that is a string, or {@code null}. */
    public String string(String name) {
        return fields.get(name) instanceof String value ? value : null;
    }

    /** A field that is a whole number, or the fallback. */
    /** The marks on this, where it is among spans: an extension, since the specification has them on spans only. */
    public List<String> marks() {
        return get("marks") instanceof List<?> list
                ? list.stream().filter(it -> it instanceof String).map(it -> (String) it)
                        .collect(Collectors.toUnmodifiableList()) : List.of();
    }

    public int integer(String name, int fallback) {
        return fields.get(name) instanceof Number value ? value.intValue() : fallback;
    }

    /** The nodes in a field that is a list, without what is in there and is none. */
    public List<Node> nodes(String name) {
        return fields.get(name) instanceof List<?> list ? PortableText.nodes(list) : List.of();
    }

    /** {@link #nodes} that are objects. */
    public List<ObjectNode> objects(String name) {
        List<ObjectNode> objects = new ArrayList<>();
        for (Node node : nodes(name)) {
            if (node instanceof ObjectNode object) {
                objects.add(object);
            }
        }
        return objects;
    }

    static ObjectNode read(Map<String, ?> json) {
        Map<String, Object> fields = new LinkedHashMap<>(json);
        fields.remove("_type");
        Object key = json.get("_key");
        if (key instanceof String) {
            fields.remove("_key");
        }
        return new ObjectNode((String) json.get("_type"), key instanceof String name ? name : null, fields);
    }

    @Override
    public Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("_type", type);
        if (key != null) {
            json.put("_key", key);
        }
        json.putAll(fields);
        return json;
    }
}
