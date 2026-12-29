package com.calpano.portabletext.html;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Makes a tree of tags as browsers do: with the end tags that are left out, with formatting that is nested wrongly set
 * right, and with what cannot be in a table moved before it.
 *
 * <p>It is the algorithm of the HTML standard for what is in a body. {@code html}, {@code head} and {@code body} are no
 * elements here: what is in them follows one another. Blocks of Portable Text can be among the tags.
 */
final class TreeBuilder {

    /** Elements deeper than this are added, but what follows does not go into them. Browsers have such a limit, too. */
    static final int DEEPEST = 400;
    /** As many elements that are still to be closed are made again in a new block. */
    private static final int MOST_FORMATTING = 100;

    private static final Set<String> BUTTON = Set.of("button");
    private static final Set<String> LISTS = Set.of("ol", "ul");

    private final HtmlNode root = HtmlNode.element("html", Map.of());
    private final List<HtmlNode> open = new ArrayList<>();
    /** Formatting that is not closed; {@code null} where a cell or the like starts. */
    private final List<HtmlNode> formatting = new ArrayList<>();

    TreeBuilder() {
        open.add(root);
    }

    static HtmlNode parse(String html) {
        TreeBuilder builder = new TreeBuilder();
        builder.addAll(html);
        return builder.root();
    }

    HtmlNode root() {
        return root;
    }

    /** Adds what is in a piece of HTML, which can open elements that a later one closes. */
    void addAll(String html) {
        Tokenizer tokens = new Tokenizer(html, false);
        for (Token t = tokens.next(); t != null; t = tokens.next()) add(t);
    }

    void add(Token t) {
        switch (t.kind()) {
            case DOCTYPE -> { }
            case COMMENT -> current().add(new HtmlNode(t));
            case TEXT -> text(t);
            case FOREIGN, INLINE -> {
                reconstruct();
                insert(new HtmlNode(t));
            }
            case BLOCK -> {
                if (inScope("p", BUTTON)) popTo("p");
                insert(new HtmlNode(t));
            }
            case START -> start(t);
            case END -> end(t.name());
        }
    }

    private HtmlNode current() {
        return open.get(open.size() - 1);
    }

    private void text(Token t) {
        if (Characters.isBlank(t.text())) {
            // Between the rows of a table it is nothing; else it is where it is.
            if (!Elements.TABLE_PARTS.contains(current().name)) reconstruct();
            current().add(new HtmlNode(t));
            return;
        }
        if (!Elements.RAW_TEXT.contains(current().name)) reconstruct();
        insert(new HtmlNode(t));
    }

    // --- start tags ---

    private void start(Token t) {
        String name = t.name();
        switch (name) {
            case "html", "head", "body" -> {
                return;
            }
            case "caption", "colgroup", "col", "tbody", "thead", "tfoot", "tr", "td", "th" -> {
                tablePart(t);
                return;
            }
            case "table" -> {
                // A table in a table, and not in a cell of it, ends that, also in what was moved before it.
                int i = open.size() - 1;
                while (i > 0 && !Elements.SCOPE.contains(open.get(i).name)) i--;
                if (open.get(i).is("table")) popTo("table");
            }
            case "li" -> closeItem(Set.of("li"));
            case "dd", "dt" -> closeItem(Set.of("dd", "dt"));
            case "option", "optgroup" -> {
                if (current().is("option")) pop();
                if (name.equals("optgroup") && current().is("optgroup")) pop();
            }
            case "button" -> {
                if (inScope("button", Set.of())) popTo("button");
            }
            case "rb", "rt", "rp", "rtc" -> {
                if (inScope("ruby", Set.of())) impliedEnds(name.equals("rt") || name.equals("rp") ? "rtc" : null);
            }
            case "a" -> {
                for (int i = formatting.size() - 1; i >= 0 && formatting.get(i) != null; i--) {
                    HtmlNode a = formatting.get(i);
                    if (a.is("a")) {
                        adopt("a");
                        formatting.remove(a);
                        open.remove(a);
                        break;
                    }
                }
            }
            case "nobr" -> {
                if (inScope("nobr", Set.of())) adopt("nobr");
            }
            default -> { }
        }
        if ((Elements.CLOSES_P.contains(name) || name.equals("li") || name.equals("dd") || name.equals("dt")) && inScope("p", BUTTON)) popTo("p");
        if (Elements.HEADINGS.contains(name) && Elements.HEADINGS.contains(current().name)) pop();
        boolean block = Elements.SPECIAL.contains(name) && !name.equals("button") && !Elements.MARKERS.contains(name) || name.equals("hr");
        if (!block) reconstruct();
        HtmlNode element = HtmlNode.element(name.equals("image") ? "img" : name, t.attributes());
        insert(element);
        if (Elements.VOID.contains(element.name)) return;
        if (!push(element)) return;
        if (Elements.FORMATTING.contains(name)) {
            remember(element);
        } else if (Elements.MARKERS.contains(name)) {
            formatting.add(null);
        }
    }

    private boolean push(HtmlNode element) {
        if (open.size() >= DEEPEST) return false;
        open.add(element);
        return true;
    }

    private void remember(HtmlNode element) {
        int same = 0;
        int count = 0;
        for (int i = formatting.size() - 1; i >= 0 && formatting.get(i) != null; i--) {
            HtmlNode it = formatting.get(i);
            count++;
            if (it.name.equals(element.name) && it.attributes.equals(element.attributes) && ++same == 3 || count == MOST_FORMATTING) {
                formatting.remove(i);
                break;
            }
        }
        formatting.add(element);
    }

    /** Ends the item before, whose end tag can be left out. */
    private void closeItem(Set<String> names) {
        for (int i = open.size() - 1; i > 0; i--) {
            String it = open.get(i).name;
            if (names.contains(it)) {
                popTo(it);
                return;
            }
            if (Elements.SPECIAL.contains(it) && !it.equals("address") && !it.equals("div") && !it.equals("p")) return;
        }
    }

    private void tablePart(Token t) {
        String name = t.name();
        int table = lastOpen("table");
        // Outside of a table it is no tag at all.
        if (table < 0 || lastOpen("template") > table) return;
        switch (name) {
            case "td", "th" -> {
                popWhileNot(Set.of("tr", "tbody", "thead", "tfoot", "table"));
                if (!current().is("tr")) tablePart(new Token(Token.Kind.START, "tr", Map.of(), false, null, null, 0, 0));
            }
            case "tr" -> {
                popWhileNot(Set.of("tbody", "thead", "tfoot", "table"));
                if (current().is("table")) tablePart(new Token(Token.Kind.START, "tbody", Map.of(), false, null, null, 0, 0));
            }
            case "col" -> {
                popWhileNot(Set.of("colgroup", "table"));
                if (current().is("table")) tablePart(new Token(Token.Kind.START, "colgroup", Map.of(), false, null, null, 0, 0));
            }
            default -> popWhileNot(Set.of("table"));
        }
        HtmlNode element = HtmlNode.element(name, t.attributes());
        current().add(element);
        if (name.equals("col") || !push(element)) return;
        if (Elements.MARKERS.contains(name)) formatting.add(null);
    }

    /** Adds to what is open, or before the table when that is a table and not a cell. */
    private void insert(HtmlNode node) {
        HtmlNode parent = current();
        if (parent.is("colgroup")) {
            pop();
            parent = current();
        }
        place(node, parent);
    }

    private void place(HtmlNode node, HtmlNode parent) {
        if (!Elements.TABLE_PARTS.contains(parent.name) || isInTable(node)) {
            parent.add(node);
            return;
        }
        HtmlNode table = parent;
        while (!table.is("table")) table = table.parent;
        if (table.parent == null) {
            parent.add(node);
        } else {
            table.parent.addBefore(table, node);
        }
    }

    private static boolean isInTable(HtmlNode node) {
        return node.is("script") || node.is("style") || node.is("template") || node.is("input") && "hidden".equals(node.get("type"));
    }

    // --- end tags ---

    private void end(String name) {
        switch (name) {
            case "html", "head", "body" -> { }
            case "p" -> {
                if (!inScope("p", BUTTON)) insertEmpty("p");
                popTo("p");
            }
            case "br" -> {
                reconstruct();
                insert(HtmlNode.element("br", Map.of()));
            }
            case "li" -> {
                if (inScope("li", LISTS)) popTo("li");
            }
            case "h1", "h2", "h3", "h4", "h5", "h6" -> {
                for (int i = open.size() - 1; i > 0 && !Elements.SCOPE.contains(open.get(i).name); i--) {
                    if (Elements.HEADINGS.contains(open.get(i).name)) {
                        popTo(open.get(i).name);
                        return;
                    }
                }
            }
            case "table", "tbody", "thead", "tfoot", "tr", "td", "th", "caption" -> {
                int at = lastOpen(name);
                if (at > 0 && (name.equals("table") || at > lastOpen("table"))) popTo(name);
            }
            default -> {
                if (Elements.FORMATTING.contains(name)) {
                    adopt(name);
                } else if (Elements.SPECIAL.contains(name)) {
                    if (inScope(name, Set.of())) popTo(name);
                } else {
                    endOther(name);
                }
            }
        }
    }

    private void insertEmpty(String name) {
        HtmlNode element = HtmlNode.element(name, Map.of());
        insert(element);
        open.add(element);
    }

    private void endOther(String name) {
        for (int i = open.size() - 1; i > 0; i--) {
            if (open.get(i).name.equals(name)) {
                popTo(name);
                return;
            }
            if (Elements.SPECIAL.contains(open.get(i).name)) return;
        }
    }

    /** The "adoption agency algorithm": ends formatting that may have begun outside of the block it ends in. */
    private void adopt(String name) {
        if (current().is(name) && !formatting.contains(current())) {
            pop();
            return;
        }
        for (int round = 0; round < 8; round++) {
            int active = formatting.size() - 1;
            while (active >= 0 && formatting.get(active) != null && !formatting.get(active).is(name)) active--;
            if (active < 0 || formatting.get(active) == null) {
                endOther(name);
                return;
            }
            HtmlNode element = formatting.get(active);
            int at = open.lastIndexOf(element);
            if (at < 0) {
                formatting.remove(active);
                return;
            }
            for (int i = open.size() - 1; i > at; i--) if (Elements.SCOPE.contains(open.get(i).name)) return;
            int block = at + 1;
            while (block < open.size() && !Elements.SPECIAL.contains(open.get(block).name)) block++;
            if (block == open.size()) {
                while (open.size() > at) open.remove(open.size() - 1);
                formatting.remove(active);
                return;
            }
            HtmlNode furthest = open.get(block);
            HtmlNode ancestor = open.get(at - 1);
            int bookmark = active;
            HtmlNode last = furthest;
            int inner = 0;
            for (int i = block - 1; i > at; i--) {
                HtmlNode node = open.get(i);
                int listed = formatting.indexOf(node);
                if (++inner > 3 && listed >= 0) {
                    formatting.remove(listed);
                    if (listed < bookmark) bookmark--;
                    listed = -1;
                }
                if (listed < 0) {
                    open.remove(i);
                    continue;
                }
                HtmlNode copy = HtmlNode.element(node.name, node.attributes);
                formatting.set(listed, copy);
                open.set(i, copy);
                if (last == furthest) bookmark = listed + 1;
                last.detach();
                copy.add(last);
                last = copy;
            }
            last.detach();
            place(last, ancestor);
            HtmlNode copy = HtmlNode.element(element.name, element.attributes);
            for (HtmlNode child : furthest.children) {
                child.parent = copy;
                copy.children.add(child);
            }
            furthest.children.clear();
            furthest.add(copy);
            int was = formatting.indexOf(element);
            formatting.remove(was);
            formatting.add(was < bookmark ? bookmark - 1 : bookmark, copy);
            open.remove(element);
            open.add(open.indexOf(furthest) + 1, copy);
        }
    }

    // --- what is open ---

    /** Opens formatting again that is not closed, but whose element was, with the block it was in. */
    private void reconstruct() {
        int i = formatting.size() - 1;
        if (i < 0 || formatting.get(i) == null || open.contains(formatting.get(i))) return;
        while (i > 0 && formatting.get(i - 1) != null && !open.contains(formatting.get(i - 1))) i--;
        for (; i < formatting.size(); i++) {
            HtmlNode copy = HtmlNode.element(formatting.get(i).name, formatting.get(i).attributes);
            insert(copy);
            if (!push(copy)) return;
            formatting.set(i, copy);
        }
    }

    private boolean inScope(String name, Set<String> more) {
        for (int i = open.size() - 1; i > 0; i--) {
            String it = open.get(i).name;
            if (it.equals(name)) return true;
            if (Elements.SCOPE.contains(it) || more.contains(it)) return false;
        }
        return false;
    }

    private int lastOpen(String name) {
        int i = open.size() - 1;
        while (i > 0 && !open.get(i).name.equals(name)) i--;
        return i > 0 ? i : -1;
    }

    private void impliedEnds(String except) {
        while (open.size() > 1 && Elements.IMPLIED_END.contains(current().name) && !current().name.equals(except)) pop();
    }

    private void popTo(String name) {
        while (open.size() > 1 && !pop().equals(name)) { }
    }

    private void popWhileNot(Set<String> names) {
        while (open.size() > 1 && !names.contains(current().name)) pop();
    }

    private String pop() {
        String name = open.remove(open.size() - 1).name;
        if (Elements.MARKERS.contains(name)) {
            while (!formatting.isEmpty() && formatting.remove(formatting.size() - 1) != null) { }
        }
        return name;
    }
}
