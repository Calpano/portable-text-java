package com.calpano.portabletext.xml;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A document as a tree, as a DOM has it, kept small: its nodes are numbers, and what they have is in arrays, with one
 * object for a whole document of thousands of elements. Names are shared. Nothing that the source has is lost: spaces
 * between elements are text nodes, and what cannot be read is a {@link #RAW} node.
 *
 * <p>Node 0 is the document; {@link #root()} is its element. A node that is not there is -1.
 *
 * <pre>
 * XmlTree tree = XmlTree.parse(svg);
 * for (int n = tree.firstChild(tree.root()); n &gt;= 0; n = tree.next(n)) ...
 * </pre>
 */
public final class XmlTree {

    public static final int DOCUMENT = 0;
    public static final int ELEMENT = 1;
    /** Text, with its references replaced. Neighbouring text is one node. */
    public static final int TEXT = 2;
    public static final int CDATA = 3;
    public static final int COMMENT = 4;
    /** {@code <?target data?>}: its name is the target, its value the data. */
    public static final int INSTRUCTION = 5;
    /** {@code <?xml ...?>}: {@code version}, {@code encoding} and {@code standalone} are its attributes, where given. */
    public static final int DECLARATION = 6;
    /** {@code <!DOCTYPE name ...>}: {@code publicId} and {@code systemId} are its attributes, its value the internal subset. */
    public static final int DOCTYPE = 7;
    /** Source that cannot be read: its value is the source, its name says why. */
    public static final int RAW = 8;

    /** Something that is not as XML has it, where the reader still knew what was meant. */
    public record Problem(int from, int to, String message) {}

    private final String source;
    private int size;
    private int[] kind;
    private int[] parent;
    private int[] firstChild;
    private int[] lastChild;
    private int[] next;
    private int[] from;
    private int[] to;
    private String[] name;
    private String[] namespace;
    private String[] value;
    private int[] firstAttribute;
    private int[] attributes;

    private int attributeSize;
    private String[] attributeName = new String[64];
    private String[] attributeNamespace = new String[64];
    private String[] attributeValue = new String[64];
    /** Per attribute: where its name starts, where its value starts and where it ends. */
    private int[] attributePlace = new int[192];

    private final List<Problem> problems = new ArrayList<>();
    private int[] lineStarts;

    private XmlTree(String source) {
        this.source = source;
        int capacity = 16 + source.length() / 32;
        kind = new int[capacity];
        parent = new int[capacity];
        firstChild = new int[capacity];
        lastChild = new int[capacity];
        next = new int[capacity];
        from = new int[capacity];
        to = new int[capacity];
        name = new String[capacity];
        namespace = new String[capacity];
        value = new String[capacity];
        firstAttribute = new int[capacity];
        attributes = new int[capacity];
    }

    /** Reads a document; never fails. */
    /** The tree of the bytes of a file, with what is wrong with the bytes among its problems; see {@link XmlBytes}. */
    public static XmlTree parse(byte[] bytes) {
        Builder builder = new Builder();
        XmlReader.read(bytes, builder);
        return builder.tree();
    }

    public static XmlTree parse(String source) {
        Builder builder = new Builder();
        XmlReader.read(source, builder);
        return builder.tree();
    }

    // ---- The tree ----

    public String source() {
        return source;
    }

    /** How many nodes there are, the document included. */
    public int size() {
        return size;
    }

    /** The document element, or -1 for a document that has none. */
    public int root() {
        for (int n = firstChild[0]; n >= 0; n = next[n]) if (kind[n] == ELEMENT) return n;
        return -1;
    }

    /** One of {@link #DOCUMENT}, {@link #ELEMENT} and the others. */
    public int kind(int node) {
        return kind[node];
    }

    public int parent(int node) {
        return parent[node];
    }

    public int firstChild(int node) {
        return firstChild[node];
    }

    public int lastChild(int node) {
        return lastChild[node];
    }

    /** The next sibling. */
    public int next(int node) {
        return next[node];
    }

    /** The nodes in a node. */
    public int[] children(int node) {
        int count = 0;
        for (int n = firstChild[node]; n >= 0; n = next[n]) count++;
        int[] out = new int[count];
        int i = 0;
        for (int n = firstChild[node]; n >= 0; n = next[n]) out[i++] = n;
        return out;
    }

    /** The elements in a node, without text and comments. */
    public int[] elements(int node) {
        int count = 0;
        for (int n = firstChild[node]; n >= 0; n = next[n]) if (kind[n] == ELEMENT) count++;
        int[] out = new int[count];
        int i = 0;
        for (int n = firstChild[node]; n >= 0; n = next[n]) if (kind[n] == ELEMENT) out[i++] = n;
        return out;
    }

    /** The next node in the order of the source, within {@code within}; -1 after the last one. */
    public int following(int node, int within) {
        if (firstChild[node] >= 0) return firstChild[node];
        for (int n = node; n >= 0 && n != within; n = parent[n]) if (next[n] >= 0) return next[n];
        return -1;
    }

    /** Of an element, as written, such as {@code svg:rect}; the target of an instruction, the name of a DOCTYPE. */
    public String name(int node) {
        return name[node];
    }

    public String prefix(int node) {
        return name[node] == null ? null : XmlNames.prefix(name[node]);
    }

    public String localName(int node) {
        return name[node] == null ? null : XmlNames.localName(name[node]);
    }

    /** Of an element; null where it has none, or its prefix is not declared. */
    public String namespace(int node) {
        return namespace[node];
    }

    /** Whether it is an element of that namespace and local name. */
    public boolean is(int node, String namespace, String localName) {
        return kind[node] == ELEMENT && XmlTag.same(this.namespace[node], namespace) && localName(node).equals(localName);
    }

    /** What a text, a comment, CDATA or an instruction has; the source of a raw node. */
    public String value(int node) {
        return value[node];
    }

    /** All text in a node, as a DOM's {@code textContent}. */
    public String text(int node) {
        if (kind[node] == TEXT || kind[node] == CDATA) return value[node];
        StringBuilder out = new StringBuilder();
        for (int n = firstChild[node]; n >= 0; n = following(n, node)) {
            if (kind[n] == TEXT || kind[n] == CDATA) out.append(value[n]);
        }
        return out.toString();
    }

    /** Where it starts in the source. */
    public int from(int node) {
        return from[node];
    }

    /** Where it ends in the source; for an element, after its end tag. */
    public int to(int node) {
        return to[node];
    }

    /** The line it starts on, from 1. */
    public int line(int node) {
        return lineOf(from[node]);
    }

    /** The line of a place in the source, from 1. */
    public int lineOf(int offset) {
        if (lineStarts == null) {
            int count = 1;
            for (int i = 0; i < source.length(); i++) if (source.charAt(i) == '\n') count++;
            lineStarts = new int[count];
            int k = 1;
            for (int i = 0; i < source.length(); i++) if (source.charAt(i) == '\n') lineStarts[k++] = i + 1;
        }
        int low = 0;
        int high = lineStarts.length - 1;
        while (low < high) {
            int middle = (low + high + 1) >>> 1;
            if (lineStarts[middle] <= offset) low = middle;
            else high = middle - 1;
        }
        return low + 1;
    }

    /**
     * Whether a text node only lays out the elements around it: it is all spaces and line ends, none of its siblings is
     * text that is more, and no {@code xml:space="preserve"} keeps it. Then it says nothing, in {@code <g> <rect/> </g>};
     * in {@code <text>a <tspan>b</tspan> c</text>} each space counts.
     */
    public boolean isIndentation(int node) {
        if (kind[node] != TEXT || !isSpace(value[node]) || preservesSpace(node)) return false;
        for (int n = firstChild[parent[node]]; n >= 0; n = next[n]) {
            if (kind[n] == CDATA || kind[n] == TEXT && !isSpace(value[n])) return false;
        }
        return true;
    }

    /**
     * The URI that relative URIs in the node are resolved against: what {@code xml:base} of the node and of the elements
     * it is in says, resolved against {@code documentUri}, the URI the document has, or null where it has none. Null
     * where neither says anything; relative where only relative ones do.
     */
    public String base(int node, String documentUri) {
        String base = documentUri;
        // From the outermost in.
        List<String> bases = new ArrayList<>();
        for (int n = node; n > 0; n = parent[n]) {
            String b = kind[n] == ELEMENT ? attribute(n, XmlTag.XML_NAMESPACE, "base") : null;
            if (b != null) bases.add(b);
        }
        for (int i = bases.size() - 1; i >= 0; i--) base = base == null ? bases.get(i) : XmlUris.resolve(base, bases.get(i));
        return base;
    }

    /**
     * A URI in the node, such as the {@code href} of an SVG {@code <use>} or {@code <image>}, resolved against
     * {@link #base}. Only resolved: nothing is fetched.
     */
    public String resolve(int node, String documentUri, String uri) {
        String base = base(node, documentUri);
        return base == null ? uri : XmlUris.resolve(base, uri);
    }

    /** Whether {@code xml:space="preserve"} holds for the node, from it or an element it is in. */
    public boolean preservesSpace(int node) {
        for (int n = node; n > 0; n = parent[n]) {
            String space = kind[n] == ELEMENT ? attribute(n, XmlTag.XML_NAMESPACE, "space") : null;
            if (space != null) return space.equals("preserve");
        }
        return false;
    }

    private static boolean isSpace(String s) {
        for (int i = 0; i < s.length(); i++) if (!XmlNames.isSpace(s.charAt(i))) return false;
        return true;
    }

    // ---- Attributes ----

    public int attributeCount(int node) {
        return attributes[node];
    }

    public String attributeName(int node, int i) {
        return attributeName[firstAttribute[node] + i];
    }

    public String attributeNamespace(int node, int i) {
        return attributeNamespace[firstAttribute[node] + i];
    }

    public String attributeValue(int node, int i) {
        return attributeValue[firstAttribute[node] + i];
    }

    /**
     * Whether attribute {@code i} is written in the tag. Those that an {@code <!ATTLIST>} of the DOCTYPE gives are not:
     * their places are all at the end of the tag.
     */
    public boolean isSpecified(int node, int i) {
        return attributeFrom(node, i) < attributeTo(node, i);
    }

    /** Where the name of attribute {@code i} starts. */
    public int attributeFrom(int node, int i) {
        return attributePlace[3 * (firstAttribute[node] + i)];
    }

    /** Where its value starts, at its quote. */
    public int attributeValueFrom(int node, int i) {
        return attributePlace[3 * (firstAttribute[node] + i) + 1];
    }

    /** Just after its value. */
    public int attributeTo(int node, int i) {
        return attributePlace[3 * (firstAttribute[node] + i) + 2];
    }

    /** The value of the attribute written with that name, such as {@code xlink:href}; null where there is none. */
    public String attribute(int node, String name) {
        int first = firstAttribute[node];
        for (int i = first; i < first + attributes[node]; i++) if (attributeName[i].equals(name)) return attributeValue[i];
        return null;
    }

    /** The value of the attribute of that namespace and local name; null where there is none. */
    public String attribute(int node, String namespace, String localName) {
        int first = firstAttribute[node];
        for (int i = first; i < first + attributes[node]; i++) {
            if (XmlTag.same(attributeNamespace[i], namespace) && XmlNames.localName(attributeName[i]).equals(localName)) {
                return attributeValue[i];
            }
        }
        return null;
    }

    /** What is not as XML has it, in the order of the source. */
    public List<Problem> problems() {
        return problems;
    }

    // ---- Building ----

    private int add(int kind, int parent, int from, int to, String name, String namespace, String value) {
        if (size == this.kind.length) grow();
        int n = size++;
        this.kind[n] = kind;
        this.parent[n] = parent;
        this.firstChild[n] = -1;
        this.lastChild[n] = -1;
        this.next[n] = -1;
        this.from[n] = from;
        this.to[n] = to;
        this.name[n] = name;
        this.namespace[n] = namespace;
        this.value[n] = value;
        this.firstAttribute[n] = attributeSize;
        this.attributes[n] = 0;
        if (parent >= 0) {
            if (lastChild[parent] < 0) firstChild[parent] = n;
            else next[lastChild[parent]] = n;
            lastChild[parent] = n;
        }
        return n;
    }

    private void addAttribute(int node, String name, String namespace, String value, int nameFrom, int valueFrom, int to) {
        if (attributeSize == attributeName.length) {
            attributeName = grow(attributeName);
            attributeNamespace = grow(attributeNamespace);
            attributeValue = grow(attributeValue);
            attributePlace = grow(attributePlace);
        }
        attributeName[attributeSize] = name;
        attributeNamespace[attributeSize] = namespace;
        attributeValue[attributeSize] = value;
        attributePlace[3 * attributeSize] = nameFrom;
        attributePlace[3 * attributeSize + 1] = valueFrom;
        attributePlace[3 * attributeSize + 2] = to;
        attributeSize++;
        attributes[node]++;
    }

    private void grow() {
        kind = grow(kind);
        parent = grow(parent);
        firstChild = grow(firstChild);
        lastChild = grow(lastChild);
        next = grow(next);
        from = grow(from);
        to = grow(to);
        name = grow(name);
        namespace = grow(namespace);
        value = grow(value);
        firstAttribute = grow(firstAttribute);
        attributes = grow(attributes);
    }

    private static int[] grow(int[] a) {
        int[] more = new int[a.length * 2];
        System.arraycopy(a, 0, more, 0, a.length);
        return more;
    }

    private static String[] grow(String[] a) {
        String[] more = new String[a.length * 2];
        System.arraycopy(a, 0, more, 0, a.length);
        return more;
    }

    /** Builds a tree from the events of {@link XmlReader}: {@code XmlReader.read(source, builder)}, then {@link #tree()}. */
    public static final class Builder implements XmlHandler {

        private XmlTree tree;
        private int current;
        /** One string for each name, however often it is there. */
        private final Map<String, String> names = new HashMap<>();
        /** The text node that more text is being added to, and that text. */
        private int joining = -1;
        private final StringBuilder joined = new StringBuilder();

        private void join() {
            if (joining >= 0) tree.value[joining] = joined.toString();
            joining = -1;
        }

        @Override
        public void startDocument(String source) {
            tree = new XmlTree(source);
            current = tree.add(DOCUMENT, -1, 0, source.length(), null, null, null);
        }

        /** The tree, once {@link XmlReader} is done. */
        public XmlTree tree() {
            join();
            return tree;
        }

        private String shared(String name) {
            if (name == null) return null;
            String known = names.get(name);
            if (known != null) return known;
            names.put(name, name);
            return name;
        }

        private int add(int kind, int from, int to, String name, String value) {
            join();
            return tree.add(kind, current, from, to, shared(name), null, value);
        }

        @Override
        public void declaration(int from, int to, String version, String encoding, String standalone) {
            int n = add(DECLARATION, from, to, "xml", null);
            if (version != null) tree.addAttribute(n, "version", null, version, from, from, to);
            if (encoding != null) tree.addAttribute(n, "encoding", null, encoding, from, from, to);
            if (standalone != null) tree.addAttribute(n, "standalone", null, standalone, from, from, to);
        }

        @Override
        public void doctype(int from, int to, String name, String publicId, String systemId, String internalSubset) {
            int n = add(DOCTYPE, from, to, name, internalSubset);
            if (publicId != null) tree.addAttribute(n, "publicId", null, publicId, from, from, to);
            if (systemId != null) tree.addAttribute(n, "systemId", null, systemId, from, from, to);
        }

        @Override
        public void startElement(XmlTag tag) {
            join();
            int n = tree.add(ELEMENT, current, tag.from(), tag.to(), shared(tag.name()), shared(tag.namespace()), null);
            for (int i = 0; i < tag.attributeCount(); i++) {
                tree.addAttribute(n, shared(tag.attributeName(i)), shared(tag.attributeNamespace(i)), tag.attributeValue(i),
                        tag.attributeFrom(i), tag.attributeValueFrom(i), tag.attributeTo(i));
            }
            current = n;
        }

        @Override
        public void endElement(int from, int to, String name) {
            join();
            tree.to[current] = Math.max(tree.to[current], to);
            current = tree.parent[current];
        }

        @Override
        public void text(int from, int to, String text) {
            int last = tree.lastChild[current];
            if (last >= 0 && tree.kind[last] == TEXT) {
                // Joined at the end, so that many pieces cost no more than one long text.
                if (joining != last) {
                    joining = last;
                    joined.setLength(0);
                    joined.append(tree.value[last]);
                }
                joined.append(text);
                tree.to[last] = Math.max(tree.to[last], to);
            } else {
                join();
                add(TEXT, from, to, null, text);
            }
        }

        @Override
        public void cdata(int from, int to, String text) {
            add(CDATA, from, to, null, text);
        }

        @Override
        public void comment(int from, int to, String text) {
            add(COMMENT, from, to, null, text);
        }

        @Override
        public void instruction(int from, int to, String target, String data) {
            add(INSTRUCTION, from, to, target, data);
        }

        @Override
        public void raw(int from, int to, String source, String why) {
            add(RAW, from, to, why, source);
        }

        @Override
        public void problem(int from, int to, String message) {
            tree.problems.add(new Problem(from, to, message));
        }
    }

    // ---- Seen as text ----

    /** One node a line, indented, for tests and to look at. */
    @Override
    public String toString() {
        StringBuilder out = new StringBuilder();
        StringBuilder indent = new StringBuilder();
        int n = firstChild[0];
        while (n >= 0) {
            out.append(indent).append(describe(n)).append('\n');
            if (firstChild[n] >= 0) {
                indent.append("  ");
                n = firstChild[n];
                continue;
            }
            while (n > 0 && next[n] < 0) {
                n = parent[n];
                if (n > 0) indent.setLength(indent.length() - 2);
            }
            n = n > 0 ? next[n] : -1;
        }
        return out.toString();
    }

    /** A node on one line, such as {@code <rect x="1">} or {@code "text"}. */
    public String describe(int n) {
        switch (kind[n]) {
            case ELEMENT: {
                StringBuilder out = new StringBuilder("<").append(name[n]);
                if (namespace[n] != null) out.append(" {").append(namespace[n]).append('}');
                for (int i = 0; i < attributes[n]; i++) {
                    out.append(' ').append(attributeName(n, i)).append("=\"").append(attributeValue(n, i)).append('"');
                }
                return out.append('>').toString();
            }
            case TEXT: return quoted(value[n]);
            case CDATA: return "CDATA " + quoted(value[n]);
            case COMMENT: return "<!--" + value[n] + "-->";
            case INSTRUCTION: return "<?" + name[n] + " " + value[n] + "?>";
            case DECLARATION: {
                StringBuilder out = new StringBuilder("<?xml");
                for (int i = 0; i < attributes[n]; i++) out.append(' ').append(attributeName(n, i)).append("=\"").append(attributeValue(n, i)).append('"');
                return out.append("?>").toString();
            }
            case DOCTYPE: return "<!DOCTYPE " + name[n] + (value[n] == null ? "" : " [" + value[n] + "]") + ">";
            case RAW: return "RAW (" + name[n] + ") " + quoted(value[n]);
            default: return "?";
        }
    }

    private static String quoted(String s) {
        StringBuilder out = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\n') out.append("\\n");
            else if (c == '\t') out.append("\\t");
            else if (c == '"' || c == '\\') out.append('\\').append(c);
            else out.append(c);
        }
        return out.append('"').toString();
    }
}
