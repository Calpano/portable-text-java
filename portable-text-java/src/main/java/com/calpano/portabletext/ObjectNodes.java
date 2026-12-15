package com.calpano.portabletext;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/** Replaces objects of Portable Text by others, wherever they are. */
public final class ObjectNodes {

    private ObjectNodes() {}

    /**
     * The same text with each object, what is in it first, replaced by what {@code replacement} makes of it: by an
     * image a diagram, for one. An object may be in a field of a block or of another object, such as a cell of a
     * table, what is attached to a list item, or a footnote.
     */
    public static List<Node> replace(List<? extends Node> nodes, UnaryOperator<ObjectNode> replacement) {
        List<Node> out = new ArrayList<>(nodes.size());
        for (Node n : nodes) out.add(replace(n, replacement));
        return out;
    }

    private static Node replace(Node node, UnaryOperator<ObjectNode> f) {
        return switch (node) {
            case Span s -> s;
            case Block b -> b.withChildren(replace(b.children(), f)).withMore(fields(b.more(), f));
            case ObjectNode o -> f.apply(new ObjectNode(o.type(), o.key(), fields(o.fields(), f)));
        };
    }

    private static Map<String, Object> fields(Map<?, ?> fields, UnaryOperator<ObjectNode> f) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : fields.entrySet()) out.put((String) e.getKey(), value(e.getValue(), f));
        return out;
    }

    private static Object value(Object value, UnaryOperator<ObjectNode> f) {
        if (value instanceof List<?> list) {
            List<Object> out = new ArrayList<>(list.size());
            for (Object it : list) out.add(value(it, f));
            return out;
        }
        if (value instanceof Map<?, ?> map) {
            List<Node> node = PortableText.nodes(List.of(map));
            return node.isEmpty() ? fields(map, f) : replace(node.get(0), f);
        }
        return value;
    }
}
