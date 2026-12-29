package com.calpano.portabletext.html;

import com.calpano.portabletext.xml.XmlTree;
import com.calpano.portabletext.xml.XmlWriter;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * SVG and MathML in HTML, which are read with portable-text-xml. In HTML they need no namespace, no quotes, and not all
 * end tags; here they get them, so that anything that reads SVG can read them.
 */
final class Foreign {

    private static final Set<String> SVG = Set.of("a", "animate", "animateMotion", "animateTransform", "circle", "clipPath", "defs",
            "desc", "ellipse", "feBlend", "feColorMatrix", "feComponentTransfer", "feComposite", "feConvolveMatrix",
            "feDiffuseLighting", "feDisplacementMap", "feDistantLight", "feDropShadow", "feFlood", "feFuncA", "feFuncB", "feFuncG",
            "feFuncR", "feGaussianBlur", "feImage", "feMerge", "feMergeNode", "feMorphology", "feOffset", "fePointLight",
            "feSpecularLighting", "feSpotLight", "feTile", "feTurbulence", "filter", "g", "image", "line", "linearGradient", "marker",
            "mask", "mpath", "path", "pattern", "polygon", "polyline", "radialGradient", "rect", "set", "stop", "svg", "switch",
            "symbol", "text", "textPath", "title", "tspan", "use", "view");

    private static final Set<String> MATH = Set.of("math", "menclose", "merror", "mfenced", "mfrac", "mi", "mmultiscripts", "mn", "mo",
            "mover", "mpadded", "mphantom", "mprescripts", "mroot", "mrow", "ms", "mspace", "msqrt", "mstyle", "msub", "msubsup",
            "msup", "mtable", "mtd", "mtext", "mtr", "munder", "munderover", "none", "semantics");

    private static final Map<String, String> NAMESPACES = Map.of("svg", "http://www.w3.org/2000/svg", "math", "http://www.w3.org/1998/Math/MathML");

    /** Deeper than any drawing, and not too deep to go through. */
    private static final int DEEPEST = 200;

    /** The allowed names, by how they are in lower case. */
    private static final Map<String, String> ALLOWED = new HashMap<>();

    static {
        for (String name : SVG) ALLOWED.put("svg " + Characters.lower(name), name);
        for (String name : MATH) ALLOWED.put("math " + name, name);
    }

    private Foreign() {}

    /** Appends a piece of HTML as XML. */
    static void append(StringBuilder xml, Token t) {
        switch (t.kind()) {
            case START -> {
                if (!isName(t.name())) return;
                xml.append('<').append(t.name());
                t.attributes().forEach((name, value) -> {
                    // HTML does not look at the namespace, so there are wrong ones.
                    boolean wrong = name.equals("xmlns") && NAMESPACES.containsKey(t.name()) && !NAMESPACES.get(t.name()).equals(value);
                    if (isName(name) && !wrong) xml.append(' ').append(name).append("=\"").append(Characters.escape(text(value))
                            .replace("\n", "&#10;").replace("\t", "&#9;")).append('"');
                });
                xml.append(t.selfClosing() ? "/>" : ">");
            }
            case END -> {
                if (isName(t.name())) xml.append("</").append(t.name()).append('>');
            }
            case TEXT -> xml.append(Characters.escape(text(t.text())));
            case COMMENT -> xml.append("<!--").append(text(t.text()).replace("--", "- -")).append(t.text().endsWith("-") ? " -->" : "-->");
            default -> { }
        }
    }

    /** As XML that is well formed, with its namespaces; or an empty text when nothing can be read. */
    static String xml(String source, String root) {
        String xml = XmlWriter.write(XmlTree.parse(source));
        if (!xml.startsWith("<" + root)) return "";
        int end = xml.indexOf('>');
        String tag = xml.substring(0, end);
        StringBuilder more = new StringBuilder();
        if (!tag.contains(" xmlns=")) {
            more.append(" xmlns=\"").append(NAMESPACES.get(root)).append('"');
        }
        if (xml.contains(" xlink:") && !tag.contains(" xmlns:xlink=")) more.append(" xmlns:xlink=\"http://www.w3.org/1999/xlink\"");
        return "<" + root + more + xml.substring(root.length() + 1);
    }

    /** SVG without what could run a script, load something, or change the page around it: only elements known to be safe. */
    static String safeSvg(String svg) {
        return safe(svg, "svg");
    }

    static String safeMath(String math) {
        return safe(math, "math");
    }

    private static String safe(String xml, String language) {
        XmlTree tree = XmlTree.parse(xml);
        int root = tree.root();
        StringBuilder out = new StringBuilder();
        if (root >= 0 && Characters.lower(tree.localName(root)).equals(language)) element(tree, root, language, 0, out);
        return out.toString();
    }

    private static void element(XmlTree tree, int node, String language, int depth, StringBuilder out) {
        String name = ALLOWED.get(language + " " + Characters.lower(tree.localName(node)));
        if (name == null || depth > DEEPEST) return;
        // What an animation changes could be the address of a link.
        String target = tree.attribute(node, "attributeName");
        if (target != null && !isHarmless(target)) return;
        out.append('<').append(name);
        for (int i = 0; i < tree.attributeCount(node); i++) {
            String attribute = tree.attributeName(node, i);
            String value = tree.attributeValue(node, i);
            if (isName(attribute) && isSafe(name, attribute, value, language)) {
                out.append(' ').append(attribute).append("=\"").append(Characters.escape(value)).append('"');
            }
        }
        out.append('>');
        for (int n = tree.firstChild(node); n >= 0; n = tree.next(n)) {
            switch (tree.kind(n)) {
                case XmlTree.ELEMENT -> element(tree, n, language, depth + 1, out);
                case XmlTree.TEXT, XmlTree.CDATA -> out.append(Characters.escape(tree.value(n)));
                case XmlTree.COMMENT -> out.append(comment(tree.value(n)));
                default -> { }
            }
        }
        out.append("</").append(name).append('>');
    }

    private static boolean isHarmless(String attribute) {
        String lower = Characters.lower(attribute);
        return !lower.contains("href") && !lower.startsWith("on") && !lower.contains(":on") && !lower.equals("src") && !lower.equals("style");
    }

    private static boolean isSafe(String element, String attribute, String value, String language) {
        String lower = Characters.lower(attribute);
        if (lower.equals("xmlns") || lower.startsWith("xmlns:")) {
            return lower.equals("xmlns") ? value.equals(NAMESPACES.get(language))
                    : value.equals("http://www.w3.org/1999/xlink");
        }
        if (lower.equals("href") || lower.equals("xlink:href")) {
            if (language.equals("math")) return false;
            return element.equals("a") ? Urls.isSafe(value, false)
                    : element.equals("image") || element.equals("feImage") ? Urls.isSafe(value, true) : value.trim().startsWith("#");
        }
        return (isHarmless(attribute) || lower.equals("style")) && Urls.isLocalStyle(value);
    }

    /** A comment whose text cannot end it early. */
    static String comment(String text) {
        text = text.replace("-->", "-- >").replace("--!>", "-- !>");
        return "<!--" + (text.startsWith(">") || text.startsWith("->") ? " " : "") + text + "-->";
    }

    /** Without the control characters that XML does not have. */
    private static String text(String s) {
        StringBuilder b = null;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean fine = c >= ' ' && c < '\uFFFE' || c == '\n' || c == '\t';
            if (b == null && !fine) b = new StringBuilder(s.length()).append(s, 0, i);
            if (b != null && fine) b.append(c);
        }
        return b == null ? s : b.toString();
    }

    private static boolean isName(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!(Characters.isLetter(c) || c == '_' || i > 0 && (Characters.isDigit(c) || c == '-' || c == '.' || c == ':'))) return false;
        }
        return !s.isEmpty();
    }
}
