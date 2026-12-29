package com.calpano.portabletext.html;

import com.calpano.portabletext.html.Token.Kind;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Cuts HTML into tags, text and comments as browsers do, whatever it is: there are no errors. It takes linear time.
 */
final class Tokenizer {

    /** How the text after a start tag is read. */
    enum Mode { DATA, RCDATA, RAWTEXT, SCRIPT, PLAINTEXT, CDATA }

    private static final Set<String> RAW = Set.of("style", "xmp", "iframe", "noembed", "noframes");

    private final String s;
    private final int n;
    private final boolean scripting;
    private final boolean foreign;
    private int i;
    private Mode mode = Mode.DATA;
    /** The element whose end tag ends the mode. */
    private String until;
    /** Whether start tags change the mode. */
    private boolean automatic = true;
    /** Whether {@code svg} and {@code math} are one piece each. */
    private boolean apart = true;

    /** @param scripting whether {@code noscript} is raw text, as for a browser that runs scripts */
    Tokenizer(String s, boolean scripting) {
        this(s, 0, scripting, false);
    }

    /** @param foreign whether this is in {@code svg} or {@code math}, where names keep their case and no text is raw */
    private Tokenizer(String s, int from, boolean scripting, boolean foreign) {
        this.s = s;
        this.n = s.length();
        this.i = from;
        this.scripting = scripting;
        this.foreign = foreign;
    }

    /** Reads the tags in {@code svg} and {@code math} as any others. */
    Tokenizer withoutForeign() {
        apart = false;
        return this;
    }

    /** Starts in a mode, and leaves it only at the end tag. */
    Tokenizer in(Mode mode, String until) {
        this.mode = mode;
        this.until = until;
        automatic = false;
        return this;
    }

    /** The next piece, or {@code null} at the end. */
    Token next() {
        while (i < n) {
            int from = i;
            if (mode != Mode.DATA) {
                Mode was = mode;
                int end = rawEnd();
                i = end;
                boolean cdata = was == Mode.CDATA;
                if (was != Mode.PLAINTEXT) mode = Mode.DATA;
                if (cdata) i = Math.min(n, end + 3);
                if (end == from) continue;
                String raw = s.substring(from, end);
                String text = was == Mode.RCDATA ? Characters.decode(raw, false) : Characters.lines(raw);
                return Token.text(Kind.TEXT, cdata ? text : text.replace('\0', '\uFFFD'), from, end);
            }
            if (!isMarkup(i)) {
                do {
                    i = s.indexOf('<', i + 1);
                    if (i < 0) i = n;
                } while (i < n && !isMarkup(i));
                return Token.text(Kind.TEXT, Characters.decode(s.substring(from, i), false), from, i);
            }
            Token token = markup();
            if (token != null) return token;
        }
        return null;
    }

    private boolean isMarkup(int at) {
        if (s.charAt(at) != '<' || at + 1 >= n) return false;
        char c = s.charAt(at + 1);
        return Characters.isLetter(c) || c == '!' || c == '?' || c == '/' && at + 2 < n;
    }

    private Token markup() {
        int from = i;
        char c = s.charAt(i + 1);
        if (Characters.isLetter(c)) return tag(false);
        if (c == '/') {
            char d = s.charAt(i + 2);
            if (Characters.isLetter(d)) return tag(true);
            if (d == '>') {
                i += 3;
                return null;
            }
            return bogus(from, i + 2);
        }
        if (c == '?') return instruction();
        if (s.startsWith("<!--", i)) return comment();
        if (foreign && s.startsWith("<![CDATA[", i)) {
            i += 9;
            mode = Mode.CDATA;
            return null;
        }
        if (Characters.lower(s.substring(i, Math.min(n, i + 9))).equals("<!doctype")) {
            int end = s.indexOf('>', i);
            i = end < 0 ? n : end + 1;
            return Token.text(Kind.DOCTYPE, s.substring(from, i), from, i);
        }
        return bogus(from, i + 2);
    }

    /** {@code <?name ...?>}, here a comment as it was in HTML for long; none when the end of the input cuts it off. */
    private Token instruction() {
        int from = i;
        if (i + 2 < n && !Characters.isLetter(s.charAt(i + 2)) && s.charAt(i + 2) != '_' && s.charAt(i + 2) != ':') return bogus(from, i + 1);
        int end = s.indexOf('>', i);
        i = end < 0 ? n : end + 1;
        return end < 0 ? null : comment(from, s.substring(from + 1, s.charAt(end - 1) == '?' ? end - 1 : end));
    }

    /** What browsers take for a comment, up to the next {@code >}. */
    private Token bogus(int from, int text) {
        int end = s.indexOf('>', text);
        i = end < 0 ? n : end + 1;
        return comment(from, s.substring(text, end < 0 ? n : end));
    }

    private Token comment(int from, String text) {
        return Token.text(Kind.COMMENT, Characters.lines(text).replace('\0', '\uFFFD'), from, i);
    }

    private Token comment() {
        int from = i;
        int text = i + 4;
        if (s.startsWith(">", text) || s.startsWith("->", text)) {
            i = s.indexOf('>', text) + 1;
            return comment(from, "");
        }
        for (int at = s.indexOf("--", text); at >= 0; at = s.indexOf("--", at + 1)) {
            int after = at + 2;
            if (after < n && s.charAt(after) == '!') after++;
            if (after < n && s.charAt(after) == '>') {
                i = after + 1;
                return comment(from, s.substring(text, at));
            }
        }
        i = n;
        String rest = s.substring(text);
        int cut = rest.endsWith("--!") ? 3 : rest.endsWith("--") ? 2 : rest.endsWith("-") ? 1 : 0;
        return comment(from, rest.substring(0, rest.length() - cut));
    }

    /** A tag; {@code null} for one that the end of the input cuts off, which is none. */
    private Token tag(boolean end) {
        int from = i;
        i += end ? 2 : 1;
        int start = i;
        while (i < n && !Characters.isSpace(s.charAt(i)) && s.charAt(i) != '/' && s.charAt(i) != '>') i++;
        String name = s.substring(start, i).replace('\0', '\uFFFD');
        name = foreign ? name : Characters.lower(name);
        Map<String, String> attributes = null;
        boolean selfClosing = false;
        while (true) {
            while (i < n && (Characters.isSpace(s.charAt(i)) || s.charAt(i) == '/')) i++;
            if (i >= n) return null;
            if (s.charAt(i) == '>') {
                selfClosing = s.charAt(i - 1) == '/';
                i++;
                break;
            }
            start = i++;
            while (i < n && !Characters.isSpace(s.charAt(i)) && s.charAt(i) != '/' && s.charAt(i) != '>' && s.charAt(i) != '=') i++;
            String attribute = s.substring(start, i).replace('\0', '\uFFFD');
            String value = "";
            int k = i;
            while (k < n && Characters.isSpace(s.charAt(k))) k++;
            if (k < n && s.charAt(k) == '=') {
                k++;
                while (k < n && Characters.isSpace(s.charAt(k))) k++;
                if (k >= n) {
                    i = n;
                    return null;
                }
                char quote = s.charAt(k);
                if (quote == '"' || quote == '\'') {
                    int close = s.indexOf(quote, k + 1);
                    if (close < 0) {
                        i = n;
                        return null;
                    }
                    value = s.substring(k + 1, close);
                    i = close + 1;
                } else {
                    i = k;
                    while (i < n && !Characters.isSpace(s.charAt(i)) && s.charAt(i) != '>') i++;
                    value = s.substring(k, i);
                }
                // A slash that ends the value is no part of `/>`.
                if (i < n && s.charAt(i) == '>') {
                    if (!end) attributes = put(attributes, attribute, value);
                    i++;
                    break;
                }
            }
            if (!end) attributes = put(attributes, attribute, value);
        }
        if (end) return new Token(Kind.END, name, Map.of(), false, null, null, from, i);
        if (automatic && !foreign) {
            if (apart && (name.equals("svg") || name.equals("math"))) return foreign(from, name);
            mode = name.equals("script") ? Mode.SCRIPT : name.equals("plaintext") ? Mode.PLAINTEXT
                    : name.equals("textarea") || name.equals("title") ? Mode.RCDATA
                    : RAW.contains(name) || scripting && name.equals("noscript") ? Mode.RAWTEXT : Mode.DATA;
            until = name;
        }
        return new Token(Kind.START, name, attributes == null ? Map.of() : attributes, selfClosing, null, null, from, i);
    }

    private Map<String, String> put(Map<String, String> attributes, String name, String value) {
        if (attributes == null) attributes = new LinkedHashMap<>();
        attributes.putIfAbsent(foreign ? name : Characters.lower(name), Characters.decode(value, true).replace('\0', '\uFFFD'));
        return attributes;
    }

    /** Where text that is not read as HTML ends. */
    private int rawEnd() {
        if (mode == Mode.PLAINTEXT) return n;
        if (mode == Mode.CDATA) {
            int end = s.indexOf("]]>", i);
            return end < 0 ? n : end;
        }
        // In a script, `<!-- <script> </script> -->` is one text: 1 after `<!--`, 2 after `<script` in there.
        int comment = 0;
        for (int k = i; k < n; k++) {
            char c = s.charAt(k);
            if (comment > 0 && c == '-' && s.startsWith("-->", k)) {
                comment = 0;
            } else if (c == '<') {
                if (comment < 2 && s.startsWith("</", k) && isName(k + 2, until)) return k;
                if (mode != Mode.SCRIPT) continue;
                if (comment == 0 && s.startsWith("<!--", k)) {
                    comment = 1;
                    // The dashes may be those of the end, too.
                    k++;
                } else if (comment == 1 && isName(k + 1, "script")) {
                    comment = 2;
                } else if (comment == 2 && s.startsWith("</", k) && isName(k + 2, "script")) {
                    comment = 1;
                }
            }
        }
        return n;
    }

    /** Whether the name of a tag is there, as a whole. */
    private boolean isName(int at, String name) {
        int after = at + name.length();
        if (after >= n || !Characters.lower(s.substring(at, after)).equals(name)) return false;
        char c = s.charAt(after);
        return Characters.isSpace(c) || c == '/' || c == '>';
    }

    // --- svg and math ---

    /** The {@code svg} or {@code math} that starts at {@code from}, up to its end tag or an element that cannot be in it. */
    private Token foreign(int from, String name) {
        Tokenizer in = new Tokenizer(s, from, false, true);
        StringBuilder xml = new StringBuilder();
        int depth = 0;
        int html = 0;
        while (true) {
            int before = in.i;
            Token t = in.next();
            if (t == null) {
                i = n;
                break;
            }
            String lower = t.name() == null ? null : Characters.lower(t.name());
            boolean tag = t.kind() == Kind.START || t.kind() == Kind.END;
            if (tag && html == 0 && Elements.ENDS_FOREIGN.contains(lower)) {
                i = before;
                break;
            }
            Foreign.append(xml, t);
            if (tag && !t.selfClosing()) {
                int step = t.kind() == Kind.START ? 1 : -1;
                if (Elements.HTML_IN_FOREIGN.contains(lower)) html = Math.max(0, html + step);
                if (lower.equals(name)) depth += step;
            }
            if (depth == 0) {
                i = in.i;
                break;
            }
        }
        return new Token(Kind.FOREIGN, name, Map.of(), false, Foreign.xml(xml.toString(), name), null, from, i);
    }
}
