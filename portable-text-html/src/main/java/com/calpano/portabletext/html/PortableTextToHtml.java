package com.calpano.portabletext.html;

import com.calpano.portabletext.Block;
import com.calpano.portabletext.MarksTree;
import com.calpano.portabletext.Node;
import com.calpano.portabletext.ObjectNode;
import com.calpano.portabletext.PortableText;
import com.calpano.portabletext.Span;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Writes Portable Text as HTML: what {@link HtmlToPortableText}, portable-text-markdown and adoc-java make, and of what
 * it does not know, the text. With the default options no script can get into the result, whatever the Portable Text has.
 */
public final class PortableTextToHtml {

    /** What becomes of objects {@code html}, {@code svg}, and {@code math} in MathML. */
    public enum Html {
        /** Only what {@link HtmlSanitizer} lets through, and of drawings and formulas what can do no harm either. */
        SAFE,
        /** As it is, scripts included: only for text that is trusted as much as code. */
        RAW,
        /** The source, as text to be read. */
        ESCAPED,
        SKIP
    }

    /** Writes one kind of object or mark. */
    public interface Renderer {

        /**
         * @param object the object, or the definition of a mark; {@code null} for a decorator
         * @param content HTML of what is in it: of a mark the text, of an object its {@code content}
         * @return HTML, which is taken as it is
         */
        String render(ObjectNode object, String content);
    }

    /**
     * @param anyAddress whether links and images can have any address, also one that runs a script
     * @param renderers by the type of an object, or the name of a mark, before those there are
     * @param onLoss is told of what is written without what it is, or not at all
     */
    public record Options(Html html, boolean anyAddress, Map<String, Renderer> renderers, Consumer<Loss> onLoss) {

        public Options {
            renderers = Map.copyOf(renderers);
        }

        public static Options defaults() {
            return new Options(Html.SAFE, false, Map.of(), loss -> { });
        }

        public Options withHtml(Html value) {
            return new Options(value, anyAddress, renderers, onLoss);
        }

        public Options withAnyAddress(boolean value) {
            return new Options(html, value, renderers, onLoss);
        }

        public Options withRenderer(String type, Renderer renderer) {
            Map<String, Renderer> all = new HashMap<>(renderers);
            all.put(type, renderer);
            return new Options(html, anyAddress, all, onLoss);
        }

        public Options withOnLoss(Consumer<Loss> value) {
            return new Options(html, anyAddress, renderers, value);
        }
    }

    private static final Map<String, String> TAGS = Map.of("strong", "strong", "em", "em", "code", "code", "underline", "u",
            "strike-through", "del", "highlight", "mark", "subscript", "sub", "superscript", "sup");

    private final Options options;
    private StringBuilder out = new StringBuilder();
    /** Whether this is in a link, in which there can be no other. */
    private boolean inLink;
    /** The image that would be part of a text if it were in a paragraph: the first thing in an item or a cell. */
    private Node figure;

    private PortableTextToHtml(Options options) {
        this.options = options;
    }

    public static String convert(List<? extends Node> nodes) {
        return convert(nodes, Options.defaults());
    }

    /** HTML for the body of a page. */
    public static String convert(List<? extends Node> nodes, Options options) {
        PortableTextToHtml html = new PortableTextToHtml(options);
        html.nodes(nodes);
        return html.out.toString();
    }

    private void nodes(List<? extends Node> nodes) {
        for (int i = 0; i < nodes.size(); ) i = next(nodes, i);
    }

    /** Writes the node at {@code i}, or the list that begins there; returns the index after it. */
    private int next(List<? extends Node> nodes, int i) {
        Node node = nodes.get(i);
        if (node instanceof Block b && b.isListItem()) return list(nodes, i, b.levelOrFirst());
        if (node instanceof Block b) {
            block(b);
        } else if (node instanceof Span s) {
            out.append(Characters.escape(s.text()));
        } else {
            object((ObjectNode) node, true);
        }
        return i + 1;
    }

    private void lost(Loss.Kind kind, String name) {
        options.onLoss().accept(new Loss(kind, name));
    }

    // --- text ---

    private void block(Block b) {
        String style = b.styleOrNormal();
        boolean quote = style.equals("blockquote");
        String tag = Elements.HEADINGS.contains(style) ? style : "p";
        if (tag.equals("p") && !quote && !style.equals("normal")) lost(Loss.Kind.UNWRAPPED, style);
        out.append(quote ? "<blockquote>\n" : "");
        start(tag, b.more());
        inline(b);
        end(tag);
        out.append(quote ? "\n</blockquote>\n" : "\n");
    }

    /** A start tag, with the id and the alignment that a block has. */
    private void start(String tag, Map<String, Object> fields) {
        out.append('<').append(tag);
        place(fields);
        out.append('>');
    }

    private void place(Map<String, Object> fields) {
        attribute("id", string(fields.get("anchor")));
        String align = string(fields.get("textAlign"));
        if (align != null && isAlign(align)) attribute("style", "text-align:" + align);
    }

    private static boolean isAlign(String s) {
        return s.equals("left") || s.equals("right") || s.equals("center") || s.equals("justify");
    }

    private void end(String tag) {
        out.append("</").append(tag).append('>');
    }

    private static String string(Object value) {
        return value instanceof String s ? s : null;
    }

    private void inline(Block block) {
        inline(MarksTree.of(block, true));
        // A browser does not show the last line break.
        List<Node> children = block.children();
        int last = children.size() - 1;
        while (last >= 0 && children.get(last) instanceof ObjectNode o && (o.type().equals("comment") || o.type().equals("anchor"))) last--;
        if (last >= 0 && children.get(last) instanceof Span s && s.text().endsWith("\n")) out.append("<br>");
    }

    private void inline(List<MarksTree> trees) {
        for (MarksTree tree : trees) {
            if (tree instanceof MarksTree.Text t) {
                out.append(Characters.escape(t.text()).replace("\n", "<br>\n"));
            } else if (tree instanceof MarksTree.Inline i) {
                object(i.object(), false);
            } else if (tree instanceof MarksTree.Marked m) {
                mark(m);
            }
        }
    }

    private void mark(MarksTree.Marked m) {
        Renderer own = options.renderers().get(m.type());
        if (own != null) {
            out.append(own.render(m.definition(), captured(() -> inline(m.children()))));
            return;
        }
        String tag = m.definition() == null ? TAGS.get(m.type()) : null;
        if (tag != null) {
            out.append('<').append(tag).append('>');
        } else if (m.definition() != null && m.type().equals("link")) {
            String href = m.definition().string("href");
            tag = "a";
            out.append("<a");
            if (href != null && isAllowed(href, false)) attribute("href", href);
            attribute("title", m.definition().string("title"));
            out.append('>');
        } else if (m.definition() != null && m.type().equals("phrase")) {
            tag = "span";
            String of = m.definition().string("of");
            if (of != null && TAGS.containsKey(of)) tag = TAGS.get(of);
            out.append('<').append(tag);
            attribute("id", m.definition().string("anchor"));
            attribute("class", m.definition().string("role"));
            out.append('>');
        } else if (m.definition() == null && m.type().startsWith("code-")) {
            tag = "span";
            out.append("<span");
            attribute("class", m.type());
            out.append('>');
        } else {
            lost(Loss.Kind.UNWRAPPED, m.type());
        }
        boolean before = inLink;
        inLink |= "a".equals(tag);
        inline(m.children());
        inLink = before;
        if (tag != null) end(tag);
    }

    private String captured(Runnable write) {
        StringBuilder before = out;
        out = new StringBuilder();
        write.run();
        String written = out.toString();
        out = before;
        return written;
    }

    private boolean isAllowed(String address, boolean image) {
        if (options.anyAddress() || Urls.isSafe(address, image)) return true;
        lost(Loss.Kind.UNSAFE_ADDRESS, address);
        return false;
    }

    private void attribute(String name, String value) {
        if (value != null) out.append(' ').append(name).append("=\"").append(Characters.escape(value)).append('"');
    }

    // --- lists ---

    private static String tag(Block item) {
        return item.listItem().equals("number") || item.listItem().equals("callout") ? "ol" : "ul";
    }

    private static String startOf(Block item) {
        return item.more().get("list") instanceof Map<?, ?> list && list.get("attributes") instanceof Map<?, ?> a ? string(a.get("start")) : null;
    }

    /** Writes the list that begins at {@code i}; returns the index after it. */
    private int list(List<? extends Node> nodes, int i, int level) {
        Block first = (Block) nodes.get(i);
        String tag = tag(first);
        out.append('<').append(tag);
        String start = startOf(first);
        if (start != null && !start.equals("1")) attribute("start", start);
        out.append(">\n");
        boolean open = false;
        while (i < nodes.size() && nodes.get(i) instanceof Block b && b.isListItem() && b.levelOrFirst() >= level) {
            if (b.levelOrFirst() > level) {
                i = list(nodes, i, b.levelOrFirst());
                continue;
            }
            if (!tag(b).equals(tag) || b != first && b.more().containsKey("list")) break;
            out.append(open ? "</li>\n" : "");
            open = true;
            item(b);
            i++;
        }
        out.append("</li>\n</").append(tag).append(">\n");
        return i;
    }

    private void item(Block b) {
        start("li", b.more());
        if (b.more().get("checked") instanceof Boolean checked) {
            out.append("<input type=\"checkbox\" disabled=\"\"").append(checked ? " checked=\"\"" : "").append("> ");
        }
        String style = b.styleOrNormal();
        boolean loose = Boolean.TRUE.equals(b.more().get("loose"));
        String tag = Elements.HEADINGS.contains(style) ? style : loose && !b.children().isEmpty() ? "p" : null;
        if (tag != null) out.append('<').append(tag).append('>');
        inline(b);
        if (tag != null) end(tag);
        if (!(b.more().get("content") instanceof List<?> content)) return;
        out.append('\n');
        List<Node> below = PortableText.nodes(content);
        // Two paragraphs one after the other would be one without their tags.
        boolean text = !b.children().isEmpty();
        if (!text && !below.isEmpty()) figure = below.get(0);
        for (int c = 0; c < below.size(); ) {
            Node node = below.get(c);
            boolean paragraph = node instanceof Block p && !p.isListItem() && p.styleOrNormal().equals("normal");
            // A paragraph would make the list loose.
            if (!loose) figure = node;
            // A comment next to text would be part of it.
            boolean bare = !loose && !text && isPlain(node) && !isComment(below, c - 1) && !isComment(below, c + 1);
            if (loose || !paragraph) {
                c = next(below, c);
            } else {
                Block p = (Block) node;
                if (!bare) start("div", p.more());
                inline(p);
                if (!bare) end("div");
                out.append('\n');
                c++;
            }
            text = bare;
        }
    }

    private static boolean isComment(List<Node> nodes, int i) {
        return i >= 0 && i < nodes.size() && nodes.get(i) instanceof ObjectNode o && o.type().equals("comment");
    }

    /** Whether it is text that says nothing of itself. */
    private static boolean isPlain(Node node) {
        return node instanceof Block b && !b.isListItem() && b.styleOrNormal().equals("normal")
                && !b.more().containsKey("anchor") && !b.more().containsKey("textAlign");
    }

    // --- objects ---

    private void object(ObjectNode o, boolean block) {
        Renderer own = options.renderers().get(o.type());
        if (own != null) {
            out.append(own.render(o, captured(() -> nodes(o.nodes("content"))))).append(block ? "\n" : "");
            return;
        }
        switch (o.type()) {
            case "image" -> {
                if (block) {
                    imageBlock(o);
                } else if (o.string("link") != null && !inLink) {
                    linkedImage(o);
                } else {
                    image(o);
                }
            }
            case "html" -> source(o.string("html"), HtmlSanitizer::sanitize, block);
            case "svg" -> drawing(o, o.string("svg"), Foreign::safeSvg, block);
            case "math" -> math(o, block);
            case "comment" -> out.append(Foreign.comment(o.string("text") == null ? "" : o.string("text"))).append(block ? "\n" : "");
            case "code" -> code(o);
            case "quote", "verse" -> {
                caption(o);
                box("blockquote", null, o, () -> {
                    nodes(o.nodes("content"));
                    String by = o.string("attribution");
                    String in = o.string("citetitle");
                    if (by != null || in != null) {
                        out.append("<footer>").append(by == null ? "" : Characters.escape(by)).append(by != null && in != null ? ", " : "")
                                .append(in == null ? "" : "<cite>" + Characters.escape(in) + "</cite>").append("</footer>\n");
                    }
                });
            }
            case "horizontal-rule" -> {
                start("hr", o.fields());
                out.append('\n');
            }
            case "page-break" -> out.append("<div style=\"page-break-after:always\"></div>\n");
            case "table" -> table(o);
            case "definition-list" -> definitions(o);
            case "example" -> example(o);
            case "callout", "open", "sidebar" -> box(o.type().equals("sidebar") ? "aside" : "div",
                    o.type().equals("callout") ? "callout" + (o.string("tone") == null ? "" : " " + o.string("tone")) : null, o, () -> {
                        caption(o);
                        nodes(o.nodes("content"));
                    });
            case "video", "audio" -> media(o);
            case "key" -> key(o);
            case "anchor", "bibliography-anchor" -> {
                out.append("<a");
                attribute("id", o.string("anchor"));
                out.append("></a>").append(o.string("text") == null ? "" : Characters.escape(o.string("text")));
            }
            case "button" -> out.append("<b>").append(Characters.escape(o.string("text") == null ? "" : o.string("text"))).append("</b>");
            default -> unknown(o, block);
        }
    }

    private void unknown(ObjectNode o, boolean block) {
        List<Node> content = o.nodes("content");
        String text = o.string("text");
        lost(content.isEmpty() && text == null ? Loss.Kind.DROPPED : Loss.Kind.UNWRAPPED, o.type());
        if (block) {
            nodes(content);
            if (text != null) out.append("<p>").append(Characters.escape(text)).append("</p>\n");
            return;
        }
        // In a line there can be no blocks.
        boolean first = true;
        for (Node node : content) {
            if (!(node instanceof Block b)) continue;
            out.append(first ? "" : " ");
            inline(b);
            first = false;
        }
        if (text != null) out.append(Characters.escape(text));
    }

    private void box(String tag, String classes, ObjectNode o, Runnable content) {
        out.append('<').append(tag);
        attribute("class", classes);
        place(o.fields());
        out.append(">\n");
        content.run();
        end(tag);
        out.append('\n');
    }

    /** The title as a paragraph, where HTML has no element for one. */
    private void caption(ObjectNode o) {
        if (o.string("title") == null) return;
        out.append("<p><strong>");
        title(o);
        out.append("</strong></p>\n");
    }

    /** The title, with its marks when it has any. */
    private void title(ObjectNode o) {
        List<Node> content = o.nodes("titleContent");
        if (content.isEmpty()) {
            out.append(o.string("title") == null ? "" : Characters.escape(o.string("title")));
        } else if (content.size() == 1 && isPlain(content.get(0))) {
            inline((Block) content.get(0));
        } else {
            figure = content.get(0);
            nodes(content);
        }
    }

    private void source(String source, Function<String, String> safe, boolean block) {
        if (source == null) return;
        String written = switch (options.html()) {
            case SAFE -> safe.apply(source);
            case RAW -> source;
            case ESCAPED -> Characters.escape(source);
            case SKIP -> "";
        };
        out.append(written).append(block ? "\n" : "");
    }

    /** Between blocks in an element of its own, as in a text it would be part of that. */
    private void drawing(ObjectNode o, String source, Function<String, String> safe, boolean block) {
        String written = captured(() -> source(source, safe, false));
        if (!block) {
            out.append(written);
        } else if (!written.isEmpty()) {
            start("figure", o.fields());
            out.append(written).append("</figure>\n");
        }
    }

    private void math(ObjectNode o, boolean block) {
        String formula = o.string("formula");
        if ("mathml".equals(o.string("notation"))) {
            drawing(o, formula, Foreign::safeMath, block);
            return;
        }
        if (formula == null) return;
        // As Asciidoctor has them, for MathJax.
        boolean tex = !"asciimath".equals(o.string("notation"));
        String escaped = Characters.escape(formula);
        String text = !tex ? "\\$" + escaped + "\\$" : block ? "\\[" + escaped + "\\]" : "\\(" + escaped + "\\)";
        out.append(block ? "<p>" + text + "</p>\n" : text);
    }

    private void code(ObjectNode o) {
        String code = o.string("code") == null ? "" : o.string("code");
        if (o.string("title") != null) {
            out.append("<figure>\n<figcaption>");
            title(o);
            out.append("</figcaption>\n");
        }
        start("pre", o.fields());
        out.append("<code");
        String language = o.string("language");
        if (language != null) attribute("class", "language-" + language);
        out.append('>');
        List<Node> highlighted = o.nodes("highlighted");
        if (highlighted.size() == 1 && highlighted.get(0) instanceof Block b && PortableText.toPlainText(b).equals(code)) {
            for (Node node : b.children()) {
                if (!(node instanceof Span s)) continue;
                List<String> marks = s.marksOrNone();
                if (!marks.isEmpty()) {
                    out.append("<span");
                    attribute("class", String.join(" ", marks));
                    out.append('>');
                }
                out.append(Characters.escape(s.text())).append(marks.isEmpty() ? "" : "</span>");
            }
        } else {
            out.append(Characters.escape(code));
        }
        out.append(code.isEmpty() ? "" : "\n").append("</code></pre>\n").append(o.string("title") != null ? "</figure>\n" : "");
    }

    private void imageBlock(ObjectNode o) {
        boolean titled = !o.nodes("titleContent").isEmpty();
        String link = o.string("link");
        boolean figure = titled || link != null || o == this.figure;
        start(figure ? "figure" : "p", o.fields());
        ObjectNode shown = titled ? o.with("title", null) : o;
        if (link != null) {
            linkedImage(shown);
        } else {
            image(shown);
        }
        if (titled) {
            out.append("<figcaption>");
            title(o);
            out.append("</figcaption>");
        }
        end(figure ? "figure" : "p");
        out.append('\n');
    }

    private void linkedImage(ObjectNode o) {
        out.append("<a");
        if (isAllowed(o.string("link"), false)) attribute("href", o.string("link"));
        out.append('>');
        image(o);
        end("a");
    }

    private void image(ObjectNode o) {
        out.append("<img");
        String src = o.string("src");
        if (src != null && isAllowed(src, true)) attribute("src", src);
        attribute("alt", o.string("alt") == null ? "" : o.string("alt"));
        attribute("title", o.string("title"));
        attribute("width", o.string("width"));
        attribute("height", o.string("height"));
        out.append('>');
    }

    private void media(ObjectNode o) {
        String src = o.string("src");
        out.append('<').append(o.type());
        attribute("id", o.string("anchor"));
        if (src != null && isAllowed(src, false)) attribute("src", src);
        String poster = o.string("poster");
        if (poster != null && isAllowed(poster, false)) attribute("poster", poster);
        attribute("width", o.string("width"));
        attribute("height", o.string("height"));
        out.append(" controls>");
        end(o.type());
        out.append('\n');
    }

    private void key(ObjectNode o) {
        List<?> keys = o.get("keys") instanceof List<?> list ? list : List.of();
        if (keys.size() == 1) {
            out.append("<kbd>").append(Characters.escape(String.valueOf(keys.get(0)))).append("</kbd>");
            return;
        }
        out.append("<kbd>");
        for (int i = 0; i < keys.size(); i++) {
            out.append(i > 0 ? "+" : "").append("<kbd>").append(Characters.escape(String.valueOf(keys.get(i)))).append("</kbd>");
        }
        out.append("</kbd>");
    }

    private void example(ObjectNode o) {
        if (!Boolean.TRUE.equals(o.get("collapsible"))) {
            box("div", "example", o, () -> {
                caption(o);
                nodes(o.nodes("content"));
            });
            return;
        }
        out.append("<details");
        attribute("id", o.string("anchor"));
        boolean open = o.get("attributes") instanceof Map<?, ?> a && a.get("options") instanceof String s && ("," + s + ",").contains(",open,");
        out.append(open ? " open" : "").append(">\n");
        if (o.string("title") != null) {
            out.append("<summary>");
            title(o);
            out.append("</summary>\n");
        }
        nodes(o.nodes("content"));
        out.append("</details>\n");
    }

    private void definitions(ObjectNode o) {
        caption(o);
        start("dl", o.fields());
        out.append('\n');
        for (ObjectNode item : o.objects("items")) {
            List<Node> terms = item.nodes("terms");
            // The items of a list belong together.
            boolean list = false;
            for (Node term : terms) list |= term instanceof Block b && b.isListItem();
            for (int i = 0; i < terms.size(); i += list ? terms.size() : 1) {
                out.append("<dt>");
                content(list ? terms : List.of(terms.get(i)));
                out.append("</dt>\n");
            }
            out.append("<dd>");
            content(item.nodes("content"));
            out.append("</dd>\n");
        }
        out.append("</dl>\n");
    }

    /** Without the tags of a paragraph where there is only one. */
    private void content(List<Node> nodes) {
        if (nodes.size() == 1 && isPlain(nodes.get(0))) {
            inline((Block) nodes.get(0));
        } else {
            if (!nodes.isEmpty()) figure = nodes.get(0);
            nodes(nodes);
        }
    }

    private void table(ObjectNode table) {
        List<?> alignment = table.get("alignment") instanceof List<?> list ? list : List.of();
        List<ObjectNode> rows = table.objects("rows");
        int header = Math.min(rows.size(), Math.max(0, table.integer("headerRows", 0)));
        int footer = Math.max(header, rows.size() - Math.max(0, table.integer("footerRows", 0)));
        start("table", table.fields());
        out.append('\n');
        if (table.string("title") != null) {
            out.append("<caption>");
            title(table);
            out.append("</caption>\n");
        }
        Columns columns = new Columns();
        for (int r = 0; r < rows.size(); r++) {
            if (r == 0 && header > 0) out.append("<thead>\n");
            if (r == header && r < footer) out.append("<tbody>\n");
            if (r == footer) out.append("<tfoot>\n");
            out.append("<tr>\n");
            columns.nextRow();
            for (ObjectNode cell : rows.get(r).objects("cells")) {
                String tag = r < header || "header".equals(cell.string("style")) ? "th" : "td";
                int across = Math.max(1, Math.min(Columns.MOST_ACROSS, cell.integer("colSpan", 1)));
                int down = Math.max(1, Math.min(Columns.MOST_DOWN, cell.integer("rowSpan", 1)));
                int column = columns.add(across, down);
                String align = cell.string("align") != null ? cell.string("align") : column < alignment.size() ? string(alignment.get(column)) : null;
                out.append('<').append(tag);
                if (across > 1) attribute("colspan", String.valueOf(across));
                if (down > 1) attribute("rowspan", String.valueOf(down));
                if (align != null && isAlign(align)) attribute("align", align);
                attribute("valign", cell.string("verticalAlign"));
                out.append('>');
                content(cell.nodes("value"));
                end(tag);
                out.append('\n');
            }
            out.append("</tr>\n");
            if (r == header - 1) out.append("</thead>\n");
            if (r >= header && r == footer - 1) out.append("</tbody>\n");
            if (r >= footer && r == rows.size() - 1) out.append("</tfoot>\n");
        }
        out.append("</table>\n");
    }
}
