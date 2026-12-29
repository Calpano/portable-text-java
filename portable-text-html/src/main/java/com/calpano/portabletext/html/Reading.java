package com.calpano.portabletext.html;

import com.calpano.portabletext.Block;
import com.calpano.portabletext.Keys;
import com.calpano.portabletext.Node;
import com.calpano.portabletext.ObjectNode;
import com.calpano.portabletext.PortableText;
import com.calpano.portabletext.Span;
import com.calpano.portabletext.html.HtmlToPortableText.Options;
import com.calpano.portabletext.html.HtmlToPortableText.Unknown;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Makes Portable Text of a tree of HTML. */
final class Reading {

    static final Map<String, String> DECORATORS = Map.ofEntries(
            Map.entry("b", "strong"), Map.entry("strong", "strong"),
            Map.entry("i", "em"), Map.entry("em", "em"), Map.entry("cite", "em"), Map.entry("dfn", "em"), Map.entry("var", "em"),
            Map.entry("code", "code"), Map.entry("tt", "code"), Map.entry("samp", "code"),
            Map.entry("u", "underline"), Map.entry("ins", "underline"),
            Map.entry("s", "strike-through"), Map.entry("strike", "strike-through"), Map.entry("del", "strike-through"),
            Map.entry("mark", "highlight"), Map.entry("sub", "subscript"), Map.entry("sup", "superscript"));

    /** A mark on text: a decorator by its name, or what is defined for a block. */
    private record Mark(String name, ObjectNode definition) {}

    private record Text(StringBuilder text, List<String> marks) {}

    private final Options options;
    private final Keys keys;

    Reading(Options options, Keys keys) {
        this.options = options;
        this.keys = keys;
    }

    List<Node> blocks(HtmlNode root) {
        return flow(root, null, false).out;
    }

    /**
     * What is in a block of text, as one: what in there would be a block in HTML is none.
     *
     * @param definitions gets those that marks need
     */
    List<Node> inline(HtmlNode root, List<ObjectNode> definitions) {
        Flow f = new Flow(null, true);
        f.oneBlock = true;
        // Spaces are those of the block, not of HTML.
        walk(root, f, List.of());
        List<Node> children = f.children();
        definitions.addAll(f.definitions.values());
        return children;
    }

    /** Blocks as they come, and the text of the one that has begun. */
    private final class Flow {
        final List<Node> out = new ArrayList<>();
        /** {@link Text} and {@link Node}s. */
        List<Object> run = new ArrayList<>();
        Map<Mark, ObjectNode> definitions = new LinkedHashMap<>();
        /** Whether a space would follow a space or the start of a block. */
        boolean space = true;
        String style = "normal";
        String align;
        String anchor;
        /** Whether an image alone in the first block stays in it, as in an item and a cell. */
        final boolean keepsImage;
        boolean oneBlock;
        /** The list that was before, with nothing between. */
        String listBefore;
        /** Whether this is an item, which can begin with a checkbox; and whether that is checked. */
        boolean item;
        Boolean checked;

        Flow(String align, boolean keepsImage) {
            this.align = align;
            this.keepsImage = keepsImage;
        }

        void text(String s, List<Mark> marks) {
            StringBuilder b = new StringBuilder(s.length());
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (!Characters.isSpace(c)) {
                    b.append(c);
                    space = false;
                } else if (!space) {
                    b.append(' ');
                    space = true;
                }
            }
            if (b.length() > 0) append(b.toString(), marks);
        }

        void append(String s, List<Mark> marks) {
            List<String> names = names(marks);
            if (!run.isEmpty() && run.get(run.size() - 1) instanceof Text last && last.marks().equals(names)) {
                last.text().append(s);
            } else {
                run.add(new Text(new StringBuilder(s), names));
            }
        }

        void lineBreak(List<Mark> marks) {
            trim(false);
            append("\n", marks);
            space = true;
        }

        void object(ObjectNode o) {
            run.add(o);
            if (!o.type().equals("comment") && !o.type().equals("anchor")) space = false;
        }

        List<String> names(List<Mark> marks) {
            if (marks.isEmpty()) return List.of();
            List<String> names = new ArrayList<>();
            for (Mark m : marks) {
                String name = m.name();
                if (m.definition() != null) {
                    ObjectNode definition = definitions.get(m);
                    if (definition == null) {
                        definition = m.definition().key() != null ? m.definition() : m.definition().withKey(keys.get());
                        definitions.put(m, definition);
                    }
                    name = definition.key();
                }
                if (!names.contains(name)) names.add(name);
            }
            return names;
        }

        /** Without the space at the end, and there without the line break that shows nothing. */
        void trim(boolean end) {
            for (int i = run.size() - 1; i >= 0; i--) {
                if (run.get(i) instanceof Text t) {
                    StringBuilder b = t.text();
                    if (b.length() > 0 && b.charAt(b.length() - 1) == ' ') b.setLength(b.length() - 1);
                    if (end && b.length() > 0 && b.charAt(b.length() - 1) == '\n') {
                        b.setLength(b.length() - 1);
                        end = false;
                    }
                    if (b.length() > 0) return;
                    run.remove(i);
                } else if (!(run.get(i) instanceof ObjectNode o && (o.type().equals("comment") || o.type().equals("anchor")))) {
                    return;
                }
            }
        }

        List<Node> children() {
            List<Node> children = new ArrayList<>();
            for (Object it : run) {
                children.add(it instanceof Text t ? new Span(keys.get(), t.text().toString(), t.marks()) : (Node) it);
            }
            return children;
        }

        /** The definitions, without those of text that was only spaces. */
        private List<ObjectNode> used() {
            List<ObjectNode> used = new ArrayList<>();
            for (ObjectNode definition : definitions.values()) {
                for (Object it : run) {
                    if ((it instanceof Text t ? t.marks() : it instanceof Span s ? s.marksOrNone() : ((ObjectNode) it).marks()).contains(definition.key())) {
                        used.add(definition);
                        break;
                    }
                }
            }
            return used;
        }

        /** Ends the block that has begun, if any. */
        void flush() {
            if (oneBlock) return;
            trim(true);
            ObjectNode only = null;
            int shown = 0;
            for (Object it : run) {
                if (it instanceof ObjectNode o && (o.type().equals("comment") || o.type().equals("anchor"))) continue;
                shown++;
                only = it instanceof ObjectNode o ? o : null;
            }
            boolean kept = keepsImage && out.isEmpty() || !style.equals("normal");
            if (shown == 0 || shown == 1 && !kept && only != null && isBlockToo(only)) {
                for (Object it : run) {
                    if (it instanceof ObjectNode o && o.type().equals("anchor") && anchor == null) anchor = o.string("anchor");
                }
                for (Object it : run) {
                    if (it == only) {
                        emit(aligned(only));
                    } else if (it instanceof ObjectNode o && o.type().equals("comment")) {
                        comment(o);
                    }
                }
            } else {
                emit(aligned(new Block(Block.TYPE, keys.get(), style, children(), used(), null, null, Map.of())));
            }
            run = new ArrayList<>();
            definitions = new LinkedHashMap<>();
            space = true;
        }

        private void comment(ObjectNode comment) {
            out.add(comment);
            listBefore = null;
        }

        Node aligned(Node node) {
            if (align == null) return node;
            if (node instanceof Block b) return b.more().containsKey("textAlign") ? b : b.with("textAlign", align);
            return ((ObjectNode) node).with("textAlign", align);
        }

        void emit(Node node) {
            listBefore = null;
            if (anchor != null) {
                if (node instanceof Block b && !b.more().containsKey("anchor")) {
                    node = b.with("anchor", anchor);
                    anchor = null;
                } else if (node instanceof ObjectNode o && o.get("anchor") == null) {
                    node = o.with("anchor", anchor);
                    anchor = null;
                }
            }
            out.add(node);
        }
    }

    /** Whether an object that is alone in a paragraph is a block rather than in one. */
    private static boolean isBlockToo(ObjectNode o) {
        return o.marks().isEmpty() && (o.type().equals("image") || o.type().equals("svg") || o.type().equals("math"));
    }

    private Flow flow(HtmlNode parent, String align, boolean keepsImage) {
        Flow f = new Flow(align, keepsImage);
        walk(parent, f, List.of());
        f.flush();
        return f;
    }

    private void walk(HtmlNode parent, Flow f, List<Mark> marks) {
        for (HtmlNode n : parent.children) node(n, f, marks);
    }

    private void node(HtmlNode n, Flow f, List<Mark> marks) {
        switch (n.kind) {
            case TEXT -> f.text(n.text, marks);
            case COMMENT -> {
                if (options.comments()) f.object(object("comment").with("text", n.text));
            }
            case FOREIGN -> foreign(n, f, marks);
            case INLINE -> leaf(n.leaf, f, marks);
            case BLOCK -> {
                f.flush();
                f.emit(f.aligned(marked(n.leaf, marks)));
            }
            case START -> element(n, f, marks);
            default -> { }
        }
    }

    // --- Portable Text between tags ---

    private void leaf(Node leaf, Flow f, List<Mark> marks) {
        if (leaf instanceof Span s) {
            f.run.add(marks.isEmpty() ? s : s.withMarks(with(f.names(marks), s.marksOrNone())));
            f.space = !s.text().isEmpty() && Characters.isSpace(s.text().charAt(s.text().length() - 1));
        } else if (leaf instanceof ObjectNode o) {
            f.object(marks.isEmpty() || o.type().equals("html") || o.type().equals("comment") ? o
                    : o.with("marks", with(f.names(marks), o.marks())));
        } else {
            f.run.add(leaf);
        }
    }

    private static List<String> with(List<String> some, List<String> more) {
        List<String> all = new ArrayList<>(some);
        for (String it : more) if (!all.contains(it)) all.add(it);
        return all;
    }

    /** A block with marks that began before it. */
    private Node marked(Node node, List<Mark> marks) {
        if (marks.isEmpty() || !(node instanceof Block b)) return node;
        Flow f = new Flow(null, true);
        List<Node> children = new ArrayList<>();
        for (Node child : b.children()) {
            children.add(child instanceof Span s ? s.withMarks(with(f.names(marks), s.marksOrNone())) : child);
        }
        List<ObjectNode> definitions = new ArrayList<>(f.definitions.values());
        definitions.addAll(b.markDefsOrNone());
        return b.withChildren(children).withMarkDefs(definitions);
    }

    // --- elements ---

    private void element(HtmlNode e, Flow f, List<Mark> marks) {
        String name = e.name;
        String decorator = DECORATORS.get(name);
        if (decorator != null) {
            walk(e, f, and(marks, new Mark(decorator, null)));
            return;
        }
        if (Elements.PLAIN_INLINES.contains(name)) {
            walk(e, f, marks);
            return;
        }
        switch (name) {
            case "a" -> {
                anchor(e, f);
                String href = e.get("href");
                walk(e, f, href == null ? marks : link(marks, href, e.get("title")));
                return;
            }
            case "br" -> {
                f.lineBreak(marks);
                return;
            }
            case "wbr" -> {
                return;
            }
            case "img" -> {
                f.object(image(e, marks).with("marks", marks.isEmpty() ? null : f.names(marks)));
                return;
            }
            case "kbd" -> {
                f.object(object("key").with("keys", keys(e)).with("marks", marks.isEmpty() ? null : f.names(marks)));
                return;
            }
            case "q" -> {
                f.text("\u201C", marks);
                walk(e, f, marks);
                f.text("\u201D", marks);
                return;
            }
            case "input" -> {
                if (f.item && f.checked == null && f.out.isEmpty() && f.run.isEmpty() && "checkbox".equals(Characters.lower(get(e, "type")))) {
                    f.checked = e.get("checked") != null;
                    return;
                }
            }
            default -> { }
        }
        if (f.oneBlock || !block(e, f, marks)) unknown(e, f, marks);
    }

    private static String get(HtmlNode e, String attribute) {
        String value = e.get(attribute);
        return value == null ? "" : value;
    }

    private static List<Mark> and(List<Mark> marks, Mark mark) {
        if (marks.contains(mark)) return marks;
        List<Mark> all = new ArrayList<>(marks);
        all.add(mark);
        return all;
    }

    private static List<Mark> link(List<Mark> marks, String href, String title) {
        List<Mark> all = new ArrayList<>(marks);
        all.removeIf(it -> it.definition() != null && it.definition().type().equals("link"));
        all.add(new Mark("link", new ObjectNode("link", null, Map.of()).with("href", href).with("title", title)));
        return all;
    }

    private void anchor(HtmlNode a, Flow f) {
        String id = a.get("id") != null ? a.get("id") : a.get("name");
        if (id != null && !id.isEmpty()) f.object(object("anchor").with("anchor", id));
    }

    /** Whether it is a block, and was read. */
    private boolean block(HtmlNode e, Flow f, List<Mark> marks) {
        switch (e.name) {
            case "p", "h1", "h2", "h3", "h4", "h5", "h6" -> container(e, f, marks, e.name.equals("p") ? "normal" : e.name);
            case "ul", "ol", "menu", "dir" -> {
                begin(e, f);
                list(e, f, 1);
            }
            case "blockquote" -> {
                begin(e, f);
                quote(e, f);
            }
            case "pre", "listing", "xmp", "plaintext" -> {
                begin(e, f);
                f.emit(code(e));
            }
            case "hr" -> {
                begin(e, f);
                f.emit(object("horizontal-rule"));
            }
            case "table" -> {
                begin(e, f);
                table(e, f);
            }
            case "dl" -> {
                begin(e, f);
                definitions(e, f);
            }
            case "details" -> {
                begin(e, f);
                details(e, f);
            }
            case "figure" -> {
                begin(e, f);
                figure(e, f);
            }
            case "video", "audio" -> {
                String src = e.get("src");
                for (HtmlNode child : e.children) if (src == null && child.is("source")) src = child.get("src");
                if (src == null) return false;
                begin(e, f);
                ObjectNode media = object(e.name).with("src", src);
                f.emit(e.name.equals("audio") ? media : media.with("poster", e.get("poster")).with("width", e.get("width")).with("height", e.get("height")));
            }
            default -> {
                if (!Elements.PLAIN_BLOCKS.contains(e.name)) return false;
                container(e, f, marks, f.style);
            }
        }
        return true;
    }

    /** Starts a block; an id is that of what comes first in it. */
    private void begin(HtmlNode e, Flow f) {
        f.flush();
        String id = e.get("id");
        if (id != null && !id.isEmpty()) f.anchor = id;
    }

    private void container(HtmlNode e, Flow f, List<Mark> marks, String style) {
        begin(e, f);
        String alignBefore = f.align;
        String styleBefore = f.style;
        f.style = style;
        f.align = align(e, f.align);
        walk(e, f, marks);
        f.flush();
        f.style = styleBefore;
        f.align = alignBefore;
    }

    /** {@code left}, {@code center}, {@code right} or {@code justify}, or {@code null} for as it is anyway. */
    private static String align(HtmlNode e, String outer) {
        String align = e.is("center") ? "center" : Characters.lower(get(e, "align"));
        String style = Characters.lower(get(e, "style"));
        int at = style.indexOf("text-align:");
        if (at >= 0 && (at == 0 || style.charAt(at - 1) == ';' || style.charAt(at - 1) == ' ')) {
            int end = style.indexOf(';', at);
            align = style.substring(at + 11, end < 0 ? style.length() : end).trim();
        }
        return switch (align) {
            case "center", "middle" -> "center";
            case "right", "end" -> "right";
            case "justify" -> "justify";
            // It only says something where it would be otherwise.
            case "left", "start" -> outer == null && !e.is("td") && !e.is("th") ? null : "left";
            default -> outer;
        };
    }

    private void unknown(HtmlNode e, Flow f, List<Mark> marks) {
        boolean isVoid = Elements.VOID.contains(e.name);
        boolean dropped = isVoid || Elements.NO_TEXT.contains(e.name) && !e.hasLeaf();
        boolean block = !f.oneBlock && Elements.OTHER_BLOCKS.contains(e.name);
        if (options.unknown() == Unknown.OBJECT) {
            if (block) f.flush();
            f.object(object("html").with("html", dropped ? e.toHtml() : e.startTag()));
            if (dropped) return;
            if (block) tagAlone(f);
            walk(e, f, marks);
            if (block) f.flush();
            f.object(object("html").with("html", "</" + e.name + ">"));
            if (block) tagAlone(f);
            return;
        }
        options.onLoss().accept(new Loss(dropped ? Loss.Kind.DROPPED : Loss.Kind.UNWRAPPED, e.name));
        if (dropped) return;
        if (block) {
            container(e, f, marks, f.style);
        } else {
            walk(e, f, marks);
        }
    }

    /** Makes the tag that is the only thing begun an object between blocks. */
    private void tagAlone(Flow f) {
        Node tag = (Node) f.run.remove(f.run.size() - 1);
        f.space = true;
        f.emit(tag);
    }

    private void foreign(HtmlNode n, Flow f, List<Mark> marks) {
        String xml = n.text;
        if (n.name.equals("svg")) xml = options.svg().apply(xml);
        if (xml == null || xml.isEmpty()) {
            options.onLoss().accept(new Loss(Loss.Kind.DROPPED, n.name));
            return;
        }
        ObjectNode o = n.name.equals("svg") ? object("svg").with("svg", xml) : object("math").with("notation", "mathml").with("formula", xml);
        f.object(o.with("marks", marks.isEmpty() ? null : f.names(marks)));
    }

    private ObjectNode image(HtmlNode e, List<Mark> marks) {
        String link = null;
        for (Mark m : marks) if (m.definition() != null) link = m.definition().string("href");
        String alt = get(e, "alt");
        return object("image").with("src", get(e, "src")).with("alt", alt.isEmpty() ? null : alt).with("title", e.get("title"))
                .with("width", e.get("width")).with("height", e.get("height")).with("link", link);
    }

    /** {@code <kbd><kbd>Ctrl</kbd>+<kbd>C</kbd></kbd>} is two keys. */
    private static List<Object> keys(HtmlNode kbd) {
        List<Object> keys = new ArrayList<>();
        for (HtmlNode child : kbd.children) if (child.is("kbd")) keys.add(collapsed(child));
        if (keys.isEmpty()) keys.add(collapsed(kbd));
        return keys;
    }

    private static String collapsed(HtmlNode e) {
        StringBuilder out = new StringBuilder();
        String text = e.textContent();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (!Characters.isSpace(c)) {
                out.append(c);
            } else if (out.length() > 0 && out.charAt(out.length() - 1) != ' ') {
                out.append(' ');
            }
        }
        return out.toString().trim();
    }

    // --- blocks with more in them ---

    private void quote(HtmlNode e, Flow f) {
        List<Node> nodes = flow(e, f.align, false).out;
        if (nodes.isEmpty()) return;
        if (nodes.size() == 1 && nodes.get(0) instanceof Block b && b.styleOrNormal().equals("normal") && !b.isListItem()) {
            f.emit(b.withStyle("blockquote"));
        } else if (nodes.size() == 1 && nodes.get(0) instanceof ObjectNode o && isBlockToo(o) && o.get("textAlign") == null
                && o.get("link") == null && o.get("titleContent") == null) {
            f.emit(new Block(Block.TYPE, keys.get(), "blockquote", List.of(o), List.of(), null, null, Map.of()));
        } else {
            f.emit(object("quote").with("content", json(nodes)));
        }
    }

    private ObjectNode code(HtmlNode pre) {
        String text = pre.textContent();
        // Only right after the tag it is not there.
        boolean begins = !pre.children.isEmpty() && pre.children.get(0).kind == Token.Kind.TEXT;
        if (begins && text.startsWith("\n") && !pre.is("xmp") && !pre.is("plaintext")) text = text.substring(1);
        if (text.endsWith("\n")) text = text.substring(0, text.length() - 1);
        String language = language(pre);
        for (HtmlNode child : pre.children) if (language == null && child.is("code")) language = language(child);
        if (language == null && pre.parent != null) language = language(pre.parent);
        lossesInCode(pre);
        return object("code").with("language", language).with("code", text);
    }

    private void lossesInCode(HtmlNode e) {
        for (HtmlNode child : e.children) {
            if (child.is("img") || child.kind == Token.Kind.FOREIGN) {
                options.onLoss().accept(new Loss(Loss.Kind.DROPPED, child.name));
            } else if (child.isElement()) {
                if (!child.is("code") && !child.is("br") && !child.is("pre")
                        && !Elements.PLAIN_INLINES.contains(child.name) && !Elements.PLAIN_BLOCKS.contains(child.name)) {
                    options.onLoss().accept(new Loss(Loss.Kind.UNWRAPPED, child.name));
                }
                lossesInCode(child);
            }
        }
    }

    /** From the names of classes that highlighters use. */
    private static String language(HtmlNode e) {
        String classes = Characters.lines(get(e, "class")).replace('\n', ' ').replace('\t', ' ');
        for (int from = 0; from < classes.length(); ) {
            int to = classes.indexOf(' ', from);
            if (to < 0) to = classes.length();
            String it = classes.substring(from, to);
            for (String prefix : new String[] {"language-", "lang-", "highlight-source-"}) {
                if (it.startsWith(prefix) && it.length() > prefix.length()) return it.substring(prefix.length());
            }
            from = to + 1;
        }
        return null;
    }

    private void details(HtmlNode e, Flow f) {
        ObjectNode o = object("example").with("collapsible", true);
        HtmlNode content = HtmlNode.element("div", Map.of());
        HtmlNode summary = null;
        for (HtmlNode child : e.children) {
            if (summary == null && child.is("summary")) {
                summary = child;
            } else {
                content.children.add(child);
            }
        }
        if (summary != null) o = titled(o, summary, false);
        if (e.get("open") != null) o = o.with("attributes", Map.of("options", "open"));
        f.emit(o.with("content", json(flow(content, null, false).out)));
    }

    /** With a title, and with that as Portable Text when it is more than plain text, or always. */
    private ObjectNode titled(ObjectNode o, HtmlNode title, boolean always) {
        List<Node> nodes = flow(title, null, true).out;
        boolean shown = false;
        for (Node node : nodes) shown |= !isBlank(node);
        if (!shown) return o;
        boolean plain = !always && nodes.size() == 1 && nodes.get(0) instanceof Block b && b.styleOrNormal().equals("normal")
                && b.more().isEmpty() && b.children().size() == 1 && b.children().get(0) instanceof Span s && s.marksOrNone().isEmpty();
        return o.with("title", collapsed(title)).with("titleContent", plain ? null : json(nodes));
    }

    /** Whether it is a comment, or text or code without any. */
    private static boolean isBlank(Node node) {
        if (node instanceof ObjectNode o) return isComment(o) || o.type().equals("code") && Characters.isBlank(o.string("code"));
        for (Node child : ((Block) node).children()) {
            if (!isComment(child) && !(child instanceof Span s && Characters.isBlank(s.text()))) return false;
        }
        return !((Block) node).isListItem();
    }

    private void figure(HtmlNode e, Flow f) {
        HtmlNode content = HtmlNode.element("div", Map.of());
        HtmlNode caption = null;
        for (HtmlNode child : e.children) {
            if (caption == null && child.is("figcaption")) {
                caption = child;
            } else {
                content.children.add(child);
            }
        }
        Flow in = flow(content, align(e, f.align), false);
        List<Node> nodes = in.out;
        int shown = 0;
        int at = -1;
        for (int i = 0; i < nodes.size(); i++) {
            if (nodes.get(i) instanceof ObjectNode o && o.type().equals("comment")) continue;
            shown++;
            at = i;
        }
        if (shown == 1) {
            ObjectNode only = nodes.get(at) instanceof ObjectNode o ? o : linkedImage((Block) nodes.get(at));
            if (only != null) {
                boolean image = only.type().equals("image");
                if (caption != null && (image || only.type().equals("table") || only.type().equals("code")) && only.string("title") == null) {
                    only = titled(only, caption, image);
                    caption = null;
                }
                nodes.set(at, only);
            }
        }
        // A list in it can follow one before it, and one can follow it.
        if (f.listBefore != null && !nodes.isEmpty() && nodes.get(0) instanceof Block b && b.isListItem() && !b.more().containsKey("list")) {
            if (b.listItem().equals("number")) {
                nodes.set(0, b.with("list", Map.of("attributes", Map.of("start", "1"))));
            } else if (f.listBefore.equals("bullet")) {
                nodes.set(0, b.with("list", Map.of()));
            }
        }
        for (Node node : nodes) f.emit(node);
        f.listBefore = in.listBefore;
        if (caption != null) container(caption, f, List.of(), "normal");
    }

    /** The image that is all there is in a block, and a link; or {@code null}. */
    private static ObjectNode linkedImage(Block b) {
        if (b.children().size() != 1 || b.markDefsOrNone().size() != 1 || !(b.children().get(0) instanceof ObjectNode o)) return null;
        if (!o.type().equals("image") || !o.marks().equals(List.of(b.markDefsOrNone().get(0).key())) || o.string("link") == null) return null;
        o = o.with("marks", null);
        return b.markDefsOrNone().get(0).string("title") != null ? null : o.with("textAlign", b.more().get("textAlign"));
    }

    private void definitions(HtmlNode dl, Flow f) {
        List<HtmlNode> parts = new ArrayList<>();
        parts(dl, parts);
        List<Node> items = new ArrayList<>();
        List<Node> terms = new ArrayList<>();
        List<Node> content = new ArrayList<>();
        boolean described = false;
        for (HtmlNode part : parts) {
            if (part.is("dt")) {
                if (described) {
                    add(terms, content, items);
                    terms = new ArrayList<>();
                    content = new ArrayList<>();
                    described = false;
                }
                terms.addAll(flow(part, null, true).out);
            } else {
                HtmlNode in = part;
                if (!part.is("dd")) {
                    in = HtmlNode.element("dd", Map.of());
                    in.children.add(part);
                }
                List<Node> nodes = flow(in, null, false).out;
                described |= part.is("dd") || !nodes.isEmpty() && part.kind != Token.Kind.COMMENT;
                content.addAll(nodes);
            }
        }
        add(terms, content, items);
        if (!items.isEmpty()) f.emit(object("definition-list").with("items", json(items)));
    }

    /** What is in a list of definitions, also where that is in groups. */
    private static void parts(HtmlNode e, List<HtmlNode> parts) {
        for (HtmlNode child : e.children) {
            if (child.is("div")) {
                parts(child, parts);
            } else if (!(child.kind == Token.Kind.TEXT && Characters.isBlank(child.text))) {
                parts.add(child);
            }
        }
    }

    private void add(List<Node> terms, List<Node> content, List<Node> items) {
        if (terms.isEmpty() && !items.isEmpty()) {
            // Without a term it goes on with the one before.
            ObjectNode before = (ObjectNode) items.remove(items.size() - 1);
            List<Object> all = new ArrayList<>((List<?>) before.get("content"));
            all.addAll(json(content));
            items.add(before.with("content", all));
            return;
        }
        if (!terms.isEmpty() || !content.isEmpty()) items.add(object("definition").with("terms", json(terms)).with("content", json(content)));
    }

    // --- lists ---

    private void list(HtmlNode list, Flow f, int level) {
        boolean ordered = list.is("ol");
        String kind = ordered ? "number" : "bullet";
        String start = ordered && isNumber(get(list, "start")) ? get(list, "start").trim() : "1";
        // Portable Text has items and no lists. So the first item says where a list starts that would go on with the one
        // before it, as in portable-text-markdown.
        boolean says = ordered ? !start.equals("1") || f.listBefore != null : "bullet".equals(f.listBefore);
        boolean loose = false;
        for (HtmlNode item : list.children) {
            if (item.is("li")) for (HtmlNode it : item.children) loose |= it.is("p") && !isEmpty(it);
        }
        List<Node> pending = new ArrayList<>();
        int last = -1;
        for (HtmlNode child : list.children) {
            if (child.kind == Token.Kind.TEXT && Characters.isBlank(child.text)) continue;
            if (child.kind == Token.Kind.COMMENT) {
                if (!options.comments()) continue;
                Node comment = object("comment").with("text", child.text);
                if (last < 0) {
                    pending.add(comment);
                } else {
                    Block b = (Block) f.out.get(last);
                    List<Node> children = new ArrayList<>(b.children());
                    children.add(comment);
                    f.out.set(last, b.withChildren(children));
                }
                continue;
            }
            if (last >= 0 && (child.is("ul") || child.is("ol"))) {
                // A list right in a list, rather than in an item of it, is shown as one in the item before.
                Block before = (Block) f.out.get(last);
                f.listBefore = null;
                if (before.more().get("content") instanceof List<?> content) {
                    Flow in = new Flow(f.align, false);
                    list(child, in, 1);
                    List<Object> all = new ArrayList<>(content);
                    all.addAll(json(in.out));
                    f.out.set(last, before.with("content", all));
                } else {
                    list(child, f, level + 1);
                }
                continue;
            }
            HtmlNode item = child;
            if (!child.is("li")) {
                item = HtmlNode.element("li", Map.of());
                item.children.add(child);
            }
            String id = item.get("id");
            if (id != null && !id.isEmpty()) f.anchor = id;
            Flow in = new Flow(align(item, f.align), true);
            in.item = true;
            walk(item, in, List.of());
            in.flush();
            last = f.out.size();
            item(in, kind, level, loose, says ? ordered ? Map.of("attributes", Map.of("start", start)) : Map.of() : null, pending, f);
            pending.clear();
            says = false;
        }
        for (Node comment : pending) f.emit(comment);
        f.listBefore = last < 0 ? null : kind;
    }

    /** Whether nothing of it is shown. */
    private static boolean isEmpty(HtmlNode n) {
        if (n.kind == Token.Kind.COMMENT || n.is("br") || n.is("wbr") || n.is("input")) return true;
        if (n.kind == Token.Kind.TEXT) return Characters.isBlank(n.text);
        if (!n.isElement() || Elements.VOID.contains(n.name)) return false;
        for (HtmlNode child : n.children) if (!isEmpty(child)) return false;
        return true;
    }

    private void item(Flow in, String kind, int level, boolean loose, Object list, List<Node> comments, Flow f) {
        List<Node> body = new ArrayList<>(in.out);
        List<Node> children = new ArrayList<>(comments);
        while (!body.isEmpty() && isComment(body.get(0))) children.add(body.remove(0));
        Block block = new Block(Block.TYPE, keys.get(), "normal", List.of(), List.of(), null, null, Map.of());
        if (!body.isEmpty() && body.get(0) instanceof Block b && b.styleOrNormal().equals("normal") && !b.isListItem()) {
            block = b;
            body.remove(0);
        }
        children.addAll(block.children());
        while (!body.isEmpty() && isComment(body.get(0))) children.add(body.remove(0));
        boolean onlyLists = true;
        for (Node it : body) onlyLists &= isComment(it) || it instanceof Block b && b.isListItem();
        if (onlyLists) {
            for (Node it : body) if (isComment(it)) children.add(it);
            body.removeIf(Reading::isComment);
        }
        block = block.withChildren(children).withList(in.checked != null && kind.equals("bullet") ? "task" : kind, level);
        if (in.checked != null) block = block.with("checked", in.checked);
        if (loose) block = block.with("loose", true);
        if (list != null) block = block.with("list", list);
        if (!onlyLists) block = block.with("content", json(body));
        f.emit(block);
        if (!onlyLists) return;
        for (Node it : body) {
            Block b = (Block) it;
            f.out.add(b.withList(b.listItem(), b.levelOrFirst() + level));
        }
    }

    private static boolean isComment(Node node) {
        return node instanceof ObjectNode o && o.type().equals("comment");
    }

    private static boolean isNumber(String s) {
        s = s.trim();
        int from = s.startsWith("-") ? 1 : 0;
        for (int i = from; i < s.length(); i++) if (!Characters.isDigit(s.charAt(i))) return false;
        return s.length() > from && s.length() < 10;
    }

    // --- tables ---

    /** The rows of a table, in the order in which they are shown. */
    private static final class Rows {
        final List<HtmlNode> head = new ArrayList<>();
        final List<HtmlNode> body = new ArrayList<>();
        final List<HtmlNode> foot = new ArrayList<>();
        final List<HtmlNode> comments = new ArrayList<>();
        HtmlNode caption;

        void read(HtmlNode parent, List<HtmlNode> to) {
            for (HtmlNode child : parent.children) {
                if (child.kind == Token.Kind.COMMENT) {
                    comments.add(child);
                } else if (child.is("tr")) {
                    boolean cells = false;
                    for (HtmlNode it : child.children) {
                        if (it.kind == Token.Kind.COMMENT) comments.add(it);
                        cells |= it.is("td") || it.is("th");
                    }
                    // Without cells it has no height.
                    if (cells) to.add(child);
                } else if (child.is("caption") && caption == null) {
                    caption = child;
                } else if (child.isElement() && Elements.ROW_GROUPS.contains(child.name)) {
                    read(child, child.is("thead") ? head : child.is("tfoot") ? foot : body);
                }
            }
        }
    }

    private void table(HtmlNode e, Flow f) {
        Rows rows = new Rows();
        rows.read(e, rows.body);
        int header = rows.head.size();
        List<HtmlNode> all = new ArrayList<>(rows.head);
        all.addAll(rows.body);
        // Without a head, the rows at the start that have only headings are one.
        if (rows.head.isEmpty()) while (header < rows.body.size() && isHeader(rows.body.get(header))) header++;
        all.addAll(rows.foot);
        List<Object> alignment = new ArrayList<>();
        Columns columns = new Columns();
        List<Object> out = new ArrayList<>();
        boolean first = true;
        for (int r = 0; r < all.size(); r++) {
            HtmlNode row = all.get(r);
            columns.nextRow();
            List<Node> cells = new ArrayList<>();
            String rowAlign = align(row, null);
            for (HtmlNode cell : row.children) {
                if (!cell.is("td") && !cell.is("th")) continue;
                int across = span(cell, "colspan", Columns.MOST_ACROSS);
                int down = span(cell, "rowspan", Columns.MOST_DOWN);
                int column = columns.add(across, down);
                String align = align(cell, rowAlign);
                if (first) for (int i = 0; i < across; i++) alignment.add(align);
                Object usual = column < alignment.size() ? alignment.get(column) : null;
                ObjectNode c = object("cell").with("value", cellValue(cell)).with("colSpan", across > 1 ? across : null).with("rowSpan", down > 1 ? down : null);
                if (align != null && !align.equals(usual)) c = c.with("align", align);
                if (cell.is("th") && r >= header) c = c.with("style", "header");
                String vertical = Characters.lower(get(cell, "valign"));
                if (vertical.equals("top") || vertical.equals("middle") || vertical.equals("bottom")) c = c.with("verticalAlign", vertical);
                cells.add(c);
            }
            first = false;
            out.add(object("row").with("cells", json(cells)).toJson());
        }
        // Nothing of a table is without rows but its caption.
        if (out.isEmpty()) {
            if (rows.caption != null) container(rows.caption, f, List.of(), "normal");
        } else {
            ObjectNode table = object("table").with("headerRows", header);
            if (!rows.foot.isEmpty()) table = table.with("footerRows", rows.foot.size());
            if (rows.caption != null) table = titled(table, rows.caption, false);
            f.emit(table.with("alignment", alignment).with("rows", out));
        }
        // Between cells there is no place for them.
        if (options.comments()) for (HtmlNode comment : rows.comments) f.emit(object("comment").with("text", comment.text));
    }

    private Object cellValue(HtmlNode cell) {
        List<Node> nodes = flow(cell, null, true).out;
        if (nodes.isEmpty()) nodes.add(new Block(Block.TYPE, keys.get(), "normal", List.of(), List.of(), null, null, Map.of()));
        return json(nodes);
    }

    private static boolean isHeader(HtmlNode row) {
        boolean any = false;
        for (HtmlNode cell : row.children) {
            if (cell.is("td")) return false;
            any |= cell.is("th");
        }
        return any;
    }

    private static int span(HtmlNode cell, String attribute, int most) {
        String s = get(cell, attribute).trim();
        int value = 0;
        for (int i = 0; i < s.length() && Characters.isDigit(s.charAt(i)) && value <= most; i++) value = value * 10 + s.charAt(i) - '0';
        return Math.max(1, Math.min(most, value));
    }

    // --- Portable Text ---

    ObjectNode object(String type) {
        return new ObjectNode(type, keys.get(), Map.of());
    }

    static List<Object> json(List<? extends Node> nodes) {
        List<Object> json = new ArrayList<>();
        for (Node node : nodes) json.add(node.toJson());
        return json;
    }

}
