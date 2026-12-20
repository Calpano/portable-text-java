package com.calpano.portabletext.xml;

/**
 * A start tag, as {@link XmlHandler#startElement} gets it: its name, its namespace, its attributes, where each of them
 * is in the source. One object for all tags of a document, so that reading makes no garbage: it is only valid during
 * the call.
 */
public final class XmlTag {

    /** The namespace of {@code xml:lang} and {@code xml:space}, which needs no declaration. */
    public static final String XML_NAMESPACE = "http://www.w3.org/XML/1998/namespace";
    /** The namespace of {@code xmlns} and {@code xmlns:x}. */
    public static final String XMLNS_NAMESPACE = "http://www.w3.org/2000/xmlns/";

    int from;
    int to;
    String name;
    String namespace;
    boolean empty;
    int count;
    int specified;
    String[] names = new String[8];
    String[] namespaces = new String[8];
    String[] values = new String[8];
    /** Per attribute: where its name starts, where its value starts and where it ends, quotes included. */
    int[] places = new int[24];

    XmlTag() {}

    /** Where {@code <} is. */
    public int from() {
        return from;
    }

    /** Just after {@code >}. */
    public int to() {
        return to;
    }

    /** As written, {@code svg:rect} or {@code rect}. */
    public String name() {
        return name;
    }

    /** What is before {@code :}, or null. */
    public String prefix() {
        return XmlNames.prefix(name);
    }

    /** What is after {@code :}. */
    public String localName() {
        return XmlNames.localName(name);
    }

    /** The namespace of the element, or null where there is none or its prefix is not declared. */
    public String namespace() {
        return namespace;
    }

    /** Whether it is written as {@code <a/>}. */
    public boolean empty() {
        return empty;
    }

    public int attributeCount() {
        return count;
    }

    /** As written, such as {@code xlink:href}. */
    public String attributeName(int i) {
        return names[i];
    }

    /** Null for an attribute without a prefix, as XML has it, and where the prefix is not declared. */
    public String attributeNamespace(int i) {
        return namespaces[i];
    }

    /** With references replaced, and line ends and tabs as spaces, as XML has it. */
    public String attributeValue(int i) {
        return values[i];
    }

    /**
     * How many of the attributes are in the tag; those after them are given by an {@code <!ATTLIST>} of the DOCTYPE,
     * with all their places at the end of the tag.
     */
    public int specified() {
        return specified;
    }

    /** Where the name of attribute {@code i} starts. */
    public int attributeFrom(int i) {
        return places[3 * i];
    }

    /** Where its value starts, at its quote; equal to {@link #attributeTo} where it has no value. */
    public int attributeValueFrom(int i) {
        return places[3 * i + 1];
    }

    /** Just after its value, after the quote. */
    public int attributeTo(int i) {
        return places[3 * i + 2];
    }

    /** The value of the attribute written with that name, or null. */
    public String attribute(String name) {
        for (int i = 0; i < count; i++) if (names[i].equals(name)) return values[i];
        return null;
    }

    /** The value of the attribute with that namespace and local name, or null. */
    public String attribute(String namespace, String localName) {
        for (int i = 0; i < count; i++) {
            if (XmlNames.localName(names[i]).equals(localName) && same(namespaces[i], namespace)) return values[i];
        }
        return null;
    }

    static boolean same(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    void clear(int from, String name) {
        this.from = from;
        this.name = name;
        this.namespace = null;
        this.empty = false;
        this.count = 0;
        this.specified = 0;
    }

    void add(String name, String value, int nameFrom, int valueFrom, int to) {
        if (count == names.length) {
            names = grow(names);
            namespaces = grow(namespaces);
            values = grow(values);
            int[] more = new int[places.length * 2];
            System.arraycopy(places, 0, more, 0, places.length);
            places = more;
        }
        names[count] = name;
        namespaces[count] = null;
        values[count] = value;
        places[3 * count] = nameFrom;
        places[3 * count + 1] = valueFrom;
        places[3 * count + 2] = to;
        count++;
    }

    private static String[] grow(String[] a) {
        String[] more = new String[a.length * 2];
        System.arraycopy(a, 0, more, 0, a.length);
        return more;
    }

    @Override
    public String toString() {
        StringBuilder out = new StringBuilder("<").append(name);
        for (int i = 0; i < count; i++) out.append(' ').append(names[i]).append("=\"").append(values[i]).append('"');
        return out.append(empty ? "/>" : ">").toString();
    }
}
