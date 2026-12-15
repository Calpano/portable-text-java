package com.calpano.portabletext;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Portable Text as a whole: a list of blocks and other objects. */
public final class PortableText {

    private PortableText() {}

    /**
     * Reads JSON: an array of nodes, or a single one.
     *
     * @throws IllegalArgumentException when it is no JSON, or something in it has no {@code _type}
     */
    public static List<Node> parse(String json) {
        Object value = Json.parse(json);
        List<?> items = value instanceof List<?> list ? list : List.of(value == null ? "null" : value);
        List<Node> nodes = nodes(items);
        if (nodes.size() < items.size()) {
            throw new IllegalArgumentException("not all of it has a _type");
        }
        return nodes;
    }

    public static String write(List<? extends Node> nodes) {
        return Json.write(nodes);
    }

    public static String writePretty(List<? extends Node> nodes) {
        return Json.writePretty(nodes);
    }

    /** What of a JSON array are nodes. */
    public static List<Node> nodes(List<?> json) {
        List<Node> nodes = new ArrayList<>();
        for (Object item : json) {
            Node node = item instanceof Node it ? it : item instanceof Map<?, ?> map ? Node.of(Json.object(map)) : null;
            if (node != null) {
                nodes.add(node);
            }
        }
        return nodes;
    }

    /**
     * The text of the blocks, which are separated by an empty line. An object among the spans counts as
     * a space. Text in objects of other kinds is not included.
     */
    public static String toPlainText(List<? extends Node> nodes) {
        StringBuilder out = new StringBuilder();
        for (Node node : nodes) {
            if (node instanceof Block block) {
                out.append(out.length() == 0 ? "" : "\n\n").append(toPlainText(block));
            }
        }
        return out.toString();
    }

    public static String toPlainText(Block block) {
        StringBuilder out = new StringBuilder();
        boolean pad = false;
        for (Node child : block.children()) {
            if (child instanceof Span span) {
                String text = span.text();
                boolean spaced = out.length() == 0 || Character.isWhitespace(out.charAt(out.length() - 1))
                        || text.isEmpty() || Character.isWhitespace(text.charAt(0));
                out.append(pad && !spaced ? " " : "").append(text);
                pad = false;
            } else {
                pad = true;
            }
        }
        return out.toString();
    }

    /**
     * The JSON without keys: two values that only differ in how their parts are identified are equal
     * this way. A mark that stands for a definition is replaced by what it stands for.
     */
    public static Object withoutKeys(Object json) {
        return Neutral.of(json);
    }
}
