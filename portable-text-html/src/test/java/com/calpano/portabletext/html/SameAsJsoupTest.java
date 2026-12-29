package com.calpano.portabletext.html;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Comment;
import org.jsoup.nodes.DataNode;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.TextNode;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static com.google.common.truth.Truth.assertThat;

/** The tree is the one that jsoup makes: for pieces of HTML put together at random, most of them wrong. */
class SameAsJsoupTest {

    private static final String[] PIECES = {
            "<p>", "</p>", "<b>", "</b>", "<i>", "</i>", "<a href=x>", "</a>", "<code>", "</code>", "<div>", "</div>", "<ul>", "</ul>",
            "<ol>", "</ol>", "<li>", "</li>", "<h1>", "</h1>", "<h2>", "</h2>", "<br>", "<hr>", "<img src=y>", "<span>", "</span>",
            "<blockquote>", "</blockquote>", "<pre>", "</pre>", "<dl>", "<dt>", "<dd>", "</dl>", "<em>", "</em>", "<sub>", "</sub>",
            "<!--c-->", "<section>", "</section>", "x", "y", " ", "z ", "&amp;", "</br>"};
    /** Without {@code th}: jsoup lets {@code </th>} end a {@code td}, which the standard does not. */
    private static final String[] TABLES = {
            "<table>", "</table>", "<tr>", "</tr>", "<td>", "</td>", "<tbody>", "</tbody>", "<thead>", "</thead>",
            "<caption>", "</caption>", "<tfoot>", "<p>", "</p>", "<b>", "</b>", "<a href=x>", "</a>", "x", "y", " ", "<li>", "<ul>", "</ul>",
            "<div>", "</div>", "<!--c-->"};

    @Test
    void text() {
        assertThat(different(PIECES, 30_000)).isEmpty();
    }

    @Test
    void tables() {
        assertThat(different(TABLES, 30_000)).isEmpty();
    }

    /** The shortest of those that differ. */
    private static List<String> different(String[] pieces, int count) {
        Random random = new Random(1);
        List<String> wrong = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            StringBuilder html = new StringBuilder();
            for (int k = random.nextInt(14) + 1; k > 0; k--) html.append(pieces[random.nextInt(pieces.length)]);
            String ours = ours(html.toString());
            String theirs = theirs(html.toString());
            if (!ours.equals(theirs)) wrong.add(html + "\n    is:        " + ours + "\n    should be: " + theirs);
        }
        wrong.sort(java.util.Comparator.comparingInt(String::length));
        return wrong.isEmpty() ? wrong : new ArrayList<>(List.of(wrong.size() + " differ", String.join("\n", wrong.subList(0, Math.min(8, wrong.size())))));
    }

    private static String ours(String html) {
        StringBuilder out = new StringBuilder();
        ours(TreeBuilder.parse(html), out);
        return out.toString();
    }

    private static void ours(HtmlNode parent, StringBuilder out) {
        for (HtmlNode n : parent.children) {
            switch (n.kind) {
                case TEXT -> text(parent.name, n.text, out);
                case COMMENT -> out.append("<!--").append(n.text).append("-->");
                case START -> {
                    out.append('<').append(n.name).append('>');
                    ours(n, out);
                    out.append("</").append(n.name).append('>');
                }
                default -> throw new IllegalStateException();
            }
        }
    }

    private static String theirs(String html) {
        StringBuilder out = new StringBuilder();
        // Without a doctype, a table does not end a paragraph.
        theirs(Jsoup.parse("<!DOCTYPE html><body>" + html).body(), out);
        return out.toString();
    }

    private static void theirs(Element parent, StringBuilder out) {
        for (org.jsoup.nodes.Node n : parent.childNodes()) {
            if (n instanceof TextNode t) {
                text(parent.normalName(), t.getWholeText(), out);
            } else if (n instanceof DataNode d) {
                out.append(d.getWholeData());
            } else if (n instanceof Comment c) {
                out.append("<!--").append(c.getData()).append("-->");
            } else if (n instanceof Element e) {
                out.append('<').append(e.normalName()).append('>');
                theirs(e, out);
                out.append("</").append(e.normalName()).append('>');
            }
        }
    }

    private static void text(String parent, String text, StringBuilder out) {
        // Between the parts of a table, spaces are nothing.
        if (!text.isBlank() || !Elements.TABLE_PARTS.contains(parent)) out.append(text);
    }
}
