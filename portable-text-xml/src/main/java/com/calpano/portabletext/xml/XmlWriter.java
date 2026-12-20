package com.calpano.portabletext.xml;

/**
 * Writes XML: an {@link XmlTree}, or the events of an {@link XmlReader} or of anyone else, as it is a handler.
 *
 * <p>What it writes reads back to the same elements, attributes, text, comments and instructions. Text and values are
 * escaped where they must be: {@code & < >} in text, {@code & < "} and line ends and tabs in values, so that a value
 * keeps them. Entities are not written back: their text is in their place. Neither is what the reader could not read,
 * {@link XmlTree#RAW}, nor attributes that the DOCTYPE gives, as the DOCTYPE is written. So a tree read from a broken
 * file is written well formed, as far as its names and its root allow.
 *
 * <p>The string has the encoding its declaration names, if it names one, only once it is made bytes in it: the writer
 * writes the declaration as it is.
 *
 * <pre>
 * String svg = XmlWriter.write(tree);          // as it is
 * String nice = XmlWriter.write(tree, "  ");   // indented
 * </pre>
 */
public final class XmlWriter implements XmlHandler {

    private final StringBuilder out = new StringBuilder();
    /** Whether a start tag is written up to its attributes, with its > still to come. */
    private boolean open;
    /** Whether the declaration says XML 1.1: then control characters, NEL and LS are written as references. */
    private boolean xml11;

    /** A writer of events: after them, {@link #toString()} has the XML. */
    public XmlWriter() {}

    /** The tree as it is, with the spaces it has. */
    public static String write(XmlTree tree) {
        return write(tree, null);
    }

    /**
     * The tree, indented by {@code indent} a level where an element has only elements, comments and instructions in it;
     * the spaces that it has there are left out. An element with text in it, or within {@code xml:space="preserve"}, is
     * written as it is. With {@code indent} null, all is as it is.
     */
    public static String write(XmlTree tree, String indent) {
        XmlWriter w = new XmlWriter();
        // Per element open, whether its children are laid out. Not recursive: documents may be deep.
        java.util.List<Boolean> layouts = new java.util.ArrayList<>();
        boolean first = true;
        // Whether text outside the root was written last: then what follows goes on, lest the text change.
        boolean afterText = false;
        int n = tree.firstChild(0);
        while (n >= 0) {
            int level = layouts.size();
            boolean layout = level == 0 ? indent != null : layouts.get(level - 1);
            int kind = tree.kind(n);
            boolean skip = layout && (kind == XmlTree.RAW || kind == XmlTree.TEXT && (level > 0 || isSpace(tree.value(n))));
            if (!skip) {
                if (layout && (level > 0 || !first && !afterText && kind != XmlTree.TEXT)) w.newLine(indent, level);
                first = false;
                afterText = level == 0 && kind == XmlTree.TEXT;
                if (kind == XmlTree.ELEMENT) {
                    w.close();
                    w.out.append('<').append(tree.name(n));
                    for (int i = 0; i < tree.attributeCount(n); i++) {
                        if (tree.isSpecified(n, i)) w.attribute(tree.attributeName(n, i), tree.attributeValue(n, i));
                    }
                    if (hasContent(tree, n)) {
                        w.out.append('>');
                        layouts.add(laysOut(tree, n, indent));
                        n = tree.firstChild(n);
                        continue;
                    }
                    w.out.append("/>");
                } else {
                    w.node(tree, n);
                }
            }
            while (n > 0 && tree.next(n) < 0) {
                n = tree.parent(n);
                if (n == 0) break;
                if (layouts.remove(layouts.size() - 1)) w.newLine(indent, layouts.size());
                w.out.append("</").append(tree.name(n)).append('>');
            }
            n = n > 0 ? tree.next(n) : -1;
        }
        if (indent != null && !first && !afterText) w.out.append('\n');
        return w.toString();
    }

    /** Whether anything in the element is written: what cannot be read is not. */
    private static boolean hasContent(XmlTree t, int e) {
        for (int n = t.firstChild(e); n >= 0; n = t.next(n)) if (t.kind(n) != XmlTree.RAW) return true;
        return false;
    }

    /** Whether the children of {@code e} go on lines of their own: it has no text in it but spaces, and more than text. */
    private static boolean laysOut(XmlTree t, int e, String indent) {
        if (indent == null || t.preservesSpace(e)) return false;
        boolean more = false;
        for (int n = t.firstChild(e); n >= 0; n = t.next(n)) {
            int kind = t.kind(n);
            if (kind == XmlTree.CDATA || kind == XmlTree.TEXT && !isSpace(t.value(n))) return false;
            more |= kind != XmlTree.TEXT && kind != XmlTree.RAW;
        }
        return more;
    }

    /** A node that is no element. */
    private void node(XmlTree t, int n) {
        switch (t.kind(n)) {
            case XmlTree.TEXT -> text(0, 0, t.value(n));
            case XmlTree.CDATA -> cdata(0, 0, t.value(n));
            case XmlTree.COMMENT -> comment(0, 0, t.value(n));
            case XmlTree.INSTRUCTION -> instruction(0, 0, t.name(n), t.value(n));
            case XmlTree.DECLARATION -> declaration(0, 0, t.attribute(n, "version"), t.attribute(n, "encoding"), t.attribute(n, "standalone"));
            case XmlTree.DOCTYPE -> doctype(0, 0, t.name(n), t.attribute(n, "publicId"), t.attribute(n, "systemId"), t.value(n));
            default -> {}
        }
    }

    private void newLine(String indent, int level) {
        out.append('\n');
        for (int i = 0; i < level; i++) out.append(indent);
    }

    // ---- Events ----

    @Override
    public void declaration(int from, int to, String version, String encoding, String standalone) {
        close();
        xml11 = "1.1".equals(version);
        out.append("<?xml");
        if (version != null) attribute("version", version);
        if (encoding != null) attribute("encoding", encoding);
        if (standalone != null) attribute("standalone", standalone);
        out.append("?>");
    }

    @Override
    public void doctype(int from, int to, String name, String publicId, String systemId, String internalSubset) {
        close();
        out.append("<!DOCTYPE ").append(name);
        if (publicId != null) out.append(" PUBLIC ").append(literal(publicId)).append(' ').append(literal(systemId == null ? "" : systemId));
        else if (systemId != null) out.append(" SYSTEM ").append(literal(systemId));
        if (internalSubset != null) out.append(" [").append(internalSubset).append(']');
        out.append('>');
    }

    @Override
    public void startElement(XmlTag tag) {
        close();
        out.append('<').append(tag.name());
        for (int i = 0; i < tag.specified(); i++) attribute(tag.attributeName(i), tag.attributeValue(i));
        open = true;
    }

    @Override
    public void endElement(int from, int to, String name) {
        if (open) {
            out.append("/>");
            open = false;
        } else {
            out.append("</").append(name).append('>');
        }
    }

    @Override
    public void text(int from, int to, String text) {
        if (text.isEmpty()) return;
        close();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                // A \r as it is would be read as a line end.
                case '\r' -> out.append("&#13;");
                default -> character(c);
            }
        }
    }

    /** A character as it is, or in XML 1.1 as a reference where it must be one or would be read as a line end. */
    private void character(char c) {
        if (xml11 && (XmlNames.isRestricted11(c) || c == '\u0085' || c == '\u2028')) {
            out.append("&#x").append(Integer.toHexString(c).toUpperCase()).append(';');
        } else {
            out.append(c);
        }
    }

    /** CDATA as it is; where it has {@code ]]>}, in two sections around it. */
    @Override
    public void cdata(int from, int to, String text) {
        close();
        out.append("<![CDATA[").append(text.replace("]]>", "]]]]><![CDATA[>")).append("]]>");
    }

    /** A comment; {@code --} in it, which a comment may not have, as {@code - -}. */
    @Override
    public void comment(int from, int to, String text) {
        close();
        String safe = text;
        while (safe.contains("--")) safe = safe.replace("--", "- -");
        if (safe.endsWith("-")) safe = safe + " ";
        out.append("<!--").append(safe).append("-->");
    }

    /** An instruction; {@code ?>} in it as {@code ? >}. */
    @Override
    public void instruction(int from, int to, String target, String data) {
        close();
        out.append("<?").append(target);
        if (data != null && !data.isEmpty()) out.append(' ').append(data.replace("?>", "? >"));
        out.append("?>");
    }

    /** The XML written so far. */
    @Override
    public String toString() {
        return out.toString();
    }

    // ---- Writing ----

    /** Ends a start tag that is still open: its element has something in it. */
    private void close() {
        if (open) {
            out.append('>');
            open = false;
        }
    }

    private void attribute(String name, String value) {
        out.append(' ').append(name).append("=\"");
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '"' -> out.append("&quot;");
                // As they are, they would be read as spaces.
                case '\t' -> out.append("&#9;");
                case '\n' -> out.append("&#10;");
                case '\r' -> out.append("&#13;");
                default -> character(c);
            }
        }
        out.append('"');
    }

    /** A public or system id in the quotes it does not have. */
    private static String literal(String id) {
        return id.indexOf('"') < 0 ? "\"" + id + "\"" : "'" + id + "'";
    }

    private static boolean isSpace(String s) {
        for (int i = 0; i < s.length(); i++) if (!XmlNames.isSpace(s.charAt(i))) return false;
        return true;
    }
}
