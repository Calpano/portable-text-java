package com.calpano.portabletext.html;

import com.calpano.portabletext.Block;
import com.calpano.portabletext.Keys;
import com.calpano.portabletext.Node;
import com.calpano.portabletext.ObjectNode;
import com.calpano.portabletext.PortableText;
import com.calpano.portabletext.html.HtmlToPortableText.Options;
import com.calpano.portabletext.html.HtmlToPortableText.Unknown;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Makes marks and blocks of the objects {@code html} that portable-text-markdown and adoc-java leave where there is HTML
 * in a text. They have an object for each tag in a line, so what is between {@code <u>} and {@code </u>} are nodes of
 * their own; and what is between {@code <details>} and {@code </details>} can be many blocks.
 */
public final class HtmlObjects {

    private final Options options;
    private final Reading reading;

    private HtmlObjects(Options options, Keys keys) {
        this.options = options;
        this.reading = new Reading(options, keys);
    }

    /** What Portable Text has nothing for stays as objects {@code html}. */
    public static List<Node> resolve(List<? extends Node> nodes) {
        return resolve(nodes, Options.defaults().withUnknown(Unknown.OBJECT));
    }

    /** The same nodes, also those in lists, tables and other objects, with their HTML read. All else keeps its keys. */
    public static List<Node> resolve(List<? extends Node> nodes, Options options) {
        Keys keys = new Keys(options.keys());
        for (Node node : nodes) reserve(node.toJson(), keys);
        return new HtmlObjects(options, keys).blocks(nodes);
    }

    private static void reserve(Object json, Keys keys) {
        if (json instanceof Map<?, ?> map) {
            if (map.get("_key") instanceof String key) keys.reserve(List.of(key));
            for (Object value : map.values()) reserve(value, keys);
        } else if (json instanceof List<?> list) {
            for (Object value : list) reserve(value, keys);
        }
    }

    private static boolean isHtml(Node node) {
        return node instanceof ObjectNode o && o.type().equals("html") && o.string("html") != null;
    }

    private static boolean hasHtml(List<? extends Node> nodes) {
        for (Node node : nodes) if (isHtml(node)) return true;
        return false;
    }

    private List<Node> blocks(List<? extends Node> nodes) {
        List<Node> inner = new ArrayList<>();
        for (Node node : nodes) {
            inner.add(node instanceof Block b ? block(b) : node instanceof ObjectNode o && !isHtml(o)
                    ? new ObjectNode(o.type(), o.key(), fields(o.fields())) : node);
        }
        return hasHtml(inner) ? reading.blocks(tree(inner, Token.Kind.BLOCK)) : inner;
    }

    private static HtmlNode tree(List<? extends Node> nodes, Token.Kind kind) {
        TreeBuilder builder = new TreeBuilder();
        for (Node node : nodes) {
            if (isHtml(node)) {
                builder.addAll(((ObjectNode) node).string("html"));
            } else {
                builder.add(Token.node(kind, node));
            }
        }
        return builder.root();
    }

    private Node block(Block b) {
        b = b.withMore(fields(b.more()));
        if (!hasHtml(b.children())) return b;
        List<ObjectNode> definitions = new ArrayList<>();
        List<Node> children = reading.inline(tree(b.children(), Token.Kind.INLINE), definitions);
        definitions.addAll(b.markDefsOrNone());
        // As an image that is alone in a paragraph of Markdown.
        if (children.size() == 1 && children.get(0) instanceof ObjectNode o && o.type().equals("image") && o.marks().isEmpty()
                && b.styleOrNormal().equals("normal") && !b.isListItem() && b.more().isEmpty()) {
            return o;
        }
        return b.withChildren(children).withMarkDefs(definitions);
    }

    private Map<String, Object> fields(Map<String, Object> fields) {
        Map<String, Object> out = new LinkedHashMap<>();
        fields.forEach((name, value) -> out.put(name, value(value)));
        return out;
    }

    private Object value(Object value) {
        if (!(value instanceof List<?> list) || list.isEmpty()) return value;
        List<Node> nodes = PortableText.nodes(list);
        return nodes.size() == list.size() ? Reading.json(blocks(nodes)) : value;
    }
}
