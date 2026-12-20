package com.calpano.portabletext.highlight;

import com.calpano.portabletext.Block;
import com.calpano.portabletext.Node;
import com.calpano.portabletext.ObjectNode;
import com.calpano.portabletext.ObjectNodes;
import com.calpano.portabletext.PortableText;
import com.calpano.portabletext.Span;

import java.util.ArrayList;
import java.util.List;

/**
 * Colours source code by styling it: each {@code code} object with a language gets, next to its {@code code}, a field
 * {@link #FIELD} with the same text as one block of spans, whose marks say what they are: {@code code-comment},
 * {@code code-keyword}, {@code code-string}, {@code code-number} and {@code code-name}.
 *
 * <p>The code itself stays as it is, so who does not know the field loses nothing.
 */
public final class Highlight {

    /** The field of a {@code code} object that has its code as a block of spans. */
    public static final String FIELD = "highlighted";

    private Highlight() {}

    /**
     * The same text, its source code coloured, also where it is in a list, a table or a footnote.
     *
     * @param highlighter may answer null for code that is to stay as it is
     */
    public static List<Node> apply(List<? extends Node> nodes, Highlighter highlighter) {
        return ObjectNodes.replace(nodes, o -> o.type().equals("code") ? code(o, highlighter) : o);
    }

    private static ObjectNode code(ObjectNode o, Highlighter highlighter) {
        String code = o.string("code");
        String language = o.string("language");
        if (code == null || language == null || language.trim().isEmpty()) return o;
        // A callout is no part of the language.
        List<Callouts.Line> lines = Callouts.lines(code);
        StringBuilder bare = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) bare.append(i > 0 ? "\n" : "").append(lines.get(i).code());
        List<List<Highlighter.Token>> tokens = highlighter.tokens(bare.toString(), language);
        if (tokens == null || tokens.size() != lines.size()) return o;
        List<Node> spans = new ArrayList<>();
        int at = 0;
        for (int i = 0; i < lines.size(); i++) {
            for (Highlighter.Token t : tokens.get(i)) {
                String mark = mark(t.kind());
                spans.add(mark == null ? Span.of(t.text()) : Span.of(t.text(), mark));
            }
            // The callouts, and the end of the line.
            int rest = at + lines.get(i).code().length();
            int newline = code.indexOf('\n', rest);
            at = newline < 0 ? code.length() : newline + 1;
            if (at > rest) spans.add(Span.of(code.substring(rest, at)));
        }
        Block block = Block.of("normal", spans.toArray(new Node[0]));
        return text(block).equals(code) ? o.with(FIELD, List.of(block)) : o;
    }

    /**
     * The block that has the code of {@code code} with marks, or null where there is none, or where it says something
     * else: where the code was changed and not coloured again.
     */
    public static Block of(ObjectNode code) {
        List<Node> nodes = code.nodes(FIELD);
        if (nodes.size() != 1 || !(nodes.get(0) instanceof Block b)) return null;
        for (Node n : b.children()) if (!(n instanceof Span)) return null;
        return text(b).equals(code.string("code")) ? b : null;
    }

    private static String text(Block b) {
        return PortableText.toPlainText(b);
    }

    private static String mark(String kind) {
        if (kind == null || kind.isEmpty()) return null;
        return switch (kind.charAt(0)) {
            case 'c' -> "code-comment";
            case 'k' -> "code-keyword";
            case 's' -> "code-string";
            case 'm' -> "code-number";
            case 'n' -> kind.equals("nf") || kind.equals("nc") || kind.equals("nb") || kind.equals("nt") ? "code-name" : null;
            default -> null;
        };
    }
}
