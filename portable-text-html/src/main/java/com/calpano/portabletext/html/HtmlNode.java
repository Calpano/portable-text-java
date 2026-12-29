package com.calpano.portabletext.html;

import com.calpano.portabletext.Node;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** A node of the tree that {@link TreeBuilder} makes: an element, or a leaf. */
final class HtmlNode {

    /** {@code START} for an element, otherwise as the {@link Token} it is from. */
    final Token.Kind kind;
    /** Of an element, or {@code svg} or {@code math}. */
    final String name;
    final Map<String, String> attributes;
    /** Of a text or comment; or the XML of {@code svg} and {@code math}. */
    final String text;
    /** Portable Text. */
    final Node leaf;
    final List<HtmlNode> children = new ArrayList<>();
    HtmlNode parent;

    HtmlNode(Token t) {
        this(t.kind(), t.name(), t.attributes(), t.text(), t.node());
    }

    private HtmlNode(Token.Kind kind, String name, Map<String, String> attributes, String text, Node leaf) {
        this.kind = kind;
        this.name = name;
        this.attributes = attributes;
        this.text = text;
        this.leaf = leaf;
    }

    static HtmlNode element(String name, Map<String, String> attributes) {
        return new HtmlNode(Token.Kind.START, name, attributes, null, null);
    }

    boolean is(String element) {
        return kind == Token.Kind.START && name.equals(element);
    }

    boolean isElement() {
        return kind == Token.Kind.START;
    }

    /** The value of an attribute, or {@code null}. */
    String get(String attribute) {
        return attributes.get(attribute);
    }

    void add(HtmlNode child) {
        child.parent = this;
        children.add(child);
    }

    void addBefore(HtmlNode sibling, HtmlNode child) {
        int at = children.size() - 1;
        while (at >= 0 && children.get(at) != sibling) at--;
        child.parent = this;
        children.add(at < 0 ? children.size() : at, child);
    }

    void detach() {
        if (parent == null) return;
        for (int i = parent.children.size() - 1; i >= 0; i--) {
            if (parent.children.get(i) == this) {
                parent.children.remove(i);
                break;
            }
        }
        parent = null;
    }

    /** All text in it, with each block in it on lines of its own. */
    String textContent() {
        StringBuilder out = new StringBuilder();
        for (HtmlNode child : children) child.text(out);
        return out.toString();
    }

    private void text(StringBuilder out) {
        if (kind == Token.Kind.TEXT) out.append(text);
        if (is("br")) out.append('\n');
        if (leaf instanceof com.calpano.portabletext.Span s) out.append(s.text());
        if (leaf instanceof com.calpano.portabletext.Block b) out.append(com.calpano.portabletext.PortableText.toPlainText(b));
        boolean block = isElement() && (Elements.CLOSES_P.contains(name) || Elements.OTHER_BLOCKS.contains(name));
        if (block) newLine(out);
        for (HtmlNode child : children) child.text(out);
        if (block) newLine(out);
    }

    private static void newLine(StringBuilder out) {
        if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') out.append('\n');
    }

    /** Whether there is Portable Text in it. */
    boolean hasLeaf() {
        if (leaf != null) return true;
        for (HtmlNode child : children) if (child.hasLeaf()) return true;
        return false;
    }

    String startTag() {
        StringBuilder out = new StringBuilder("<").append(name);
        attributes.forEach((key, value) -> {
            out.append(' ').append(key);
            if (!value.isEmpty()) out.append("=\"").append(Characters.escape(value)).append('"');
        });
        return out.append('>').toString();
    }

    /** As HTML, without Portable Text in it. */
    String toHtml() {
        StringBuilder out = new StringBuilder();
        html(out);
        return out.toString();
    }

    private void html(StringBuilder out) {
        switch (kind) {
            case TEXT -> out.append(parent != null && parent.isElement() && Elements.RAW_TEXT.contains(parent.name) ? text : Characters.escape(text));
            case COMMENT -> out.append(Foreign.comment(text));
            case FOREIGN -> out.append(text);
            case START -> {
                out.append(startTag());
                for (HtmlNode child : children) child.html(out);
                if (!Elements.VOID.contains(name)) out.append("</").append(name).append('>');
            }
            default -> { }
        }
    }
}
