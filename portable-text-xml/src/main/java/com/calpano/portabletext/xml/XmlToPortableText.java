package com.calpano.portabletext.xml;

import com.calpano.portabletext.Block;
import com.calpano.portabletext.Keys;
import com.calpano.portabletext.Node;
import com.calpano.portabletext.ObjectNode;
import com.calpano.portabletext.Span;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * XML as Portable Text: one block whose spans are the source, character for character, so that its plain text is the
 * source. What each piece is, its marks say:
 * <ul>
 *   <li>decorators for the kind of token: {@value #DELIMITER} for {@code <}, {@code </}, {@code >}, {@code />} and
 *   {@code =}, {@value #ELEMENT} for the name of an element, {@value #ATTRIBUTE}, {@value #VALUE} with its quotes,
 *   {@value #ENTITY} for {@code &amp;} and the like, {@value #COMMENT}, {@value #CDATA}, {@value #INSTRUCTION} also for
 *   the declaration, {@value #DOCTYPE}, and {@value #ERROR} for what cannot be read;
 *   <li>an annotation for each element, of the type {@value #ELEMENT} with its {@code name}, its {@code namespace} and
 *   the key of the element it is in as {@code parent}, on all spans from its start tag to its end tag that are not in an
 *   element within it. So each span has the key of one element, however deep: the tree is in the {@code parent}s.
 * </ul>
 * Text and spaces have no decorator. For coloured code, {@link #highlighted} exchanges the decorators for those of
 * portable-text-highlight and drops the annotations.
 */
public final class XmlToPortableText implements XmlHandler {

    public static final String DELIMITER = "xml-delimiter";
    public static final String ELEMENT = "xml-element";
    public static final String ATTRIBUTE = "xml-attribute";
    public static final String VALUE = "xml-value";
    public static final String ENTITY = "xml-entity";
    public static final String COMMENT = "xml-comment";
    public static final String CDATA = "xml-cdata";
    public static final String INSTRUCTION = "xml-instruction";
    public static final String DOCTYPE = "xml-doctype";
    public static final String ERROR = "xml-error";

    /** The marks of portable-text-highlight for the decorators; those not here have none. */
    public static final Map<String, String> HIGHLIGHT = highlight();

    private static Map<String, String> highlight() {
        Map<String, String> out = new LinkedHashMap<>();
        out.put(ELEMENT, "code-name");
        out.put(ATTRIBUTE, "code-keyword");
        out.put(VALUE, "code-string");
        out.put(ENTITY, "code-number");
        out.put(COMMENT, "code-comment");
        out.put(CDATA, "code-string");
        out.put(INSTRUCTION, "code-comment");
        out.put(DOCTYPE, "code-comment");
        return out;
    }

    private final Supplier<String> keyMaker;
    private String source;
    private int written;
    private final List<Node> spans = new ArrayList<>();
    private final List<ObjectNode> markDefs = new ArrayList<>();
    /** Per element that is open, whether it has an annotation: not those that an entity stands for. */
    private final List<Boolean> open = new ArrayList<>();
    /** The keys of the open elements that have one. */
    private final List<String> keys = new ArrayList<>();
    private StringBuilder pending = new StringBuilder();
    private List<String> pendingMarks;

    private XmlToPortableText(Supplier<String> keys) {
        this.keyMaker = keys;
    }

    /** The source as a block, with keys that are unique within it. */
    public static Block of(String source) {
        return of(source, Keys.counting());
    }

    public static Block of(String source, Supplier<String> keys) {
        XmlToPortableText it = new XmlToPortableText(keys);
        XmlReader.read(source, it);
        return it.block();
    }

    /** The block, once the reader is done. */
    private Block block() {
        return Block.of("normal", spans.toArray(new Node[0])).withKey(keyMaker.get()).withMarkDefs(markDefs);
    }

    /**
     * The same text with the marks of portable-text-highlight, as {@code Highlight.FIELD} of a {@code code} object has it:
     * decorators exchanged by {@code marks}, such as {@link #HIGHLIGHT}, annotations dropped.
     */
    public static Block highlighted(Block xml, Map<String, String> marks) {
        List<Node> out = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        String mark = null;
        for (Node node : xml.children()) {
            Span span = (Span) node;
            String next = null;
            for (String m : span.marksOrNone()) if (marks.containsKey(m)) next = marks.get(m);
            if (text.length() > 0 && !same(mark, next)) {
                out.add(mark == null ? Span.of(text.toString()) : Span.of(text.toString(), mark));
                text.setLength(0);
            }
            mark = next;
            text.append(span.text());
        }
        if (text.length() > 0) out.add(mark == null ? Span.of(text.toString()) : Span.of(text.toString(), mark));
        return Block.of("normal", out.toArray(new Node[0]));
    }

    private static boolean same(Object a, Object b) {
        return a == null ? b == null : a.equals(b);
    }

    // ---- Spans ----

    /** Writes the source up to {@code to}: what is before {@code from} without a decorator, the rest with it. */
    private void write(int from, int to, String decorator) {
        if (to <= written) return;
        gap(from);
        put(Math.max(from, written), to, decorator);
        written = to;
    }

    /** What is up to {@code to} and not yet written, without a decorator. */
    private void gap(int to) {
        if (to > written) {
            put(written, to, null);
            written = to;
        }
    }

    private void put(int from, int to, String decorator) {
        if (to <= from) return;
        List<String> marks = new ArrayList<>();
        if (decorator != null) marks.add(decorator);
        if (!keys.isEmpty()) marks.add(keys.get(keys.size() - 1));
        if (pendingMarks != null && !pendingMarks.equals(marks)) flush();
        pending.append(source, from, to);
        pendingMarks = marks;
    }

    private void flush() {
        if (pending.length() > 0) {
            spans.add(new Span(keyMaker.get(), pending.toString(), pendingMarks));
            pending = new StringBuilder();
        }
        pendingMarks = null;
    }

    /** Whether an event comes from what an entity stands for: then its place is the reference. */
    private boolean fromEntity(int from, int to) {
        return to > from && source.charAt(from) == '&';
    }

    /** Text with its references as {@link #ENTITY}. */
    private void withReferences(int from, int to, String decorator) {
        int at = from;
        while (at < to) {
            int amp = source.indexOf('&', at);
            if (amp < 0 || amp >= to) break;
            // Not far: a text of many & without ; would else be read again and again.
            int semicolon = amp + 1;
            int most = Math.min(to, amp + 40);
            while (semicolon < most && source.charAt(semicolon) != ';') semicolon++;
            if (semicolon >= most) {
                at = amp + 1;
                continue;
            }
            write(at, amp, decorator);
            write(amp, semicolon + 1, ENTITY);
            at = semicolon + 1;
        }
        write(at, to, decorator);
    }

    /** {@code <}, {@code </}, {@code >} and the like, after spaces. */
    private void delimiter(int from, int to) {
        int start = from;
        while (start < to && XmlNames.isSpace(source.charAt(start))) start++;
        write(start, to, DELIMITER);
    }

    // ---- Events ----

    @Override
    public void startDocument(String source) {
        this.source = source;
    }

    @Override
    public void endDocument() {
        gap(source.length());
        flush();
    }

    @Override
    public void declaration(int from, int to, String version, String encoding, String standalone) {
        write(from, to, fromEntity(from, to) ? ENTITY : INSTRUCTION);
    }

    @Override
    public void doctype(int from, int to, String name, String publicId, String systemId, String internalSubset) {
        write(from, to, DOCTYPE);
    }

    @Override
    public void startElement(XmlTag tag) {
        int from = tag.from();
        int to = tag.to();
        if (fromEntity(from, to) || to <= written) {
            write(from, to, ENTITY);
            open.add(false);
            return;
        }
        String key = this.keys.isEmpty() ? null : this.keys.get(this.keys.size() - 1);
        String own = keyMaker.get();
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("name", tag.name());
        if (tag.namespace() != null) fields.put("namespace", tag.namespace());
        if (key != null) fields.put("parent", key);
        markDefs.add(new ObjectNode(ELEMENT, own, fields));
        gap(from);
        open.add(true);
        keys.add(own);
        write(from, from + 1, DELIMITER);
        write(from + 1, from + 1 + tag.name().length(), ELEMENT);
        for (int i = 0; i < tag.specified(); i++) {
            int nameFrom = tag.attributeFrom(i);
            int nameTo = nameFrom + tag.attributeName(i).length();
            int valueFrom = tag.attributeValueFrom(i);
            write(nameFrom, nameTo, ATTRIBUTE);
            if (valueFrom > nameTo) delimiter(nameTo, valueFrom);
            withReferences(valueFrom, tag.attributeTo(i), VALUE);
        }
        delimiter(written, to);
    }

    @Override
    public void endElement(int from, int to, String name) {
        if (to > from && to > written && !fromEntity(from, to)) {
            write(from, from + 2, DELIMITER);
            write(from + 2, Math.min(to, from + 2 + name.length()), ELEMENT);
            delimiter(written, to);
        } else {
            write(from, to, ENTITY);
        }
        if (open.remove(open.size() - 1)) keys.remove(keys.size() - 1);
    }

    @Override
    public void text(int from, int to, String text) {
        withReferences(from, to, null);
    }

    @Override
    public void cdata(int from, int to, String text) {
        write(from, to, fromEntity(from, to) ? ENTITY : CDATA);
    }

    @Override
    public void comment(int from, int to, String text) {
        write(from, to, fromEntity(from, to) ? ENTITY : COMMENT);
    }

    @Override
    public void instruction(int from, int to, String target, String data) {
        write(from, to, fromEntity(from, to) ? ENTITY : INSTRUCTION);
    }

    @Override
    public void raw(int from, int to, String source, String why) {
        write(from, to, fromEntity(from, to) ? ENTITY : ERROR);
    }
}
