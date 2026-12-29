package com.calpano.portabletext.html;

import java.util.Map;
import java.util.Set;

/**
 * Makes HTML safe to show: no script runs, whatever the input.
 *
 * <p>It lets through what it knows, rather than stopping what it knows to be bad. Every tag is read, and written again
 * from what was read, so a browser reads the output as this class has read the input:
 * <ul>
 *   <li>Allowed elements (formatting, lists, tables, links, images, media) keep their tag. Any other loses its tag, but
 *       keeps its text. Those whose content is code or raw text, such as {@code script}, {@code style} and
 *       {@code iframe}, are dropped with it.</li>
 *   <li>Allowed attributes are kept, and no other, so no {@code on*} event handler survives. Addresses can only be
 *       relative or {@code http}, {@code https}, {@code mailto}, {@code tel}, {@code ftp} and {@code irc}, and for
 *       {@code src} also {@code data:} with an image of pixels. A {@code style} with an expression, a script, a binding,
 *       an import or an escape is dropped.</li>
 *   <li>Values are decoded and written escaped, so {@code javascript&colon;} hides nothing. A {@code <} that starts no
 *       tag is written as {@code &lt;}.</li>
 *   <li>Doctypes and instructions are dropped, and so are comments, unless they are asked for.</li>
 * </ul>
 * It takes linear time. Tags stay as they are paired or not: it does not add an end tag that is missing.
 */
public final class HtmlSanitizer {

    private static final Set<String> ELEMENTS = Set.of(
            "a", "abbr", "address", "article", "aside", "audio", "b", "bdi", "bdo", "blockquote", "br", "caption",
            "center", "cite", "code", "col", "colgroup", "data", "dd", "del", "details", "dfn", "div", "dl", "dt",
            "em", "figcaption", "figure", "footer", "h1", "h2", "h3", "h4", "h5", "h6", "header", "hr", "i", "img",
            "ins", "kbd", "li", "main", "mark", "nav", "ol", "p", "picture", "pre", "q", "rp", "rt", "ruby", "s",
            "samp", "section", "small", "source", "span", "strong", "sub", "summary", "sup", "table", "tbody", "td",
            "tfoot", "th", "thead", "time", "tr", "track", "u", "ul", "var", "video", "wbr");

    /** Those that a browser does not read as HTML. */
    private static final Set<String> DROPPED_WITH_CONTENT = Set.of(
            "script", "style", "iframe", "noscript", "textarea", "title", "xmp", "noembed", "noframes", "plaintext");

    private static final Set<String> ATTRIBUTES = Set.of(
            "abbr", "align", "alt", "border", "cellpadding", "cellspacing", "cite", "class", "colspan", "controls",
            "datetime", "default", "dir", "headers", "height", "href", "id", "kind", "label", "lang", "loop", "muted",
            "name", "nowrap", "open", "poster", "preload", "rel", "reversed", "role", "rowspan", "scope", "span",
            "src", "srclang", "start", "style", "target", "title", "type", "valign", "value", "width");

    private static final Set<String> ADDRESSES = Set.of("href", "src", "cite", "poster");

    private HtmlSanitizer() {}

    /** Safe HTML, without comments. */
    public static String sanitize(String html) {
        return sanitize(html, false);
    }

    /** @param comments whether to keep comments, whose text nobody sees but who looks at the source */
    public static String sanitize(String html, boolean comments) {
        StringBuilder out = new StringBuilder(html.length());
        Tokenizer tokens = new Tokenizer(html, true).withoutForeign();
        String dropped = null;
        for (Token t = tokens.next(); t != null; t = tokens.next()) {
            if (dropped != null) {
                if (t.kind() == Token.Kind.END && t.name().equals(dropped)) dropped = null;
                continue;
            }
            switch (t.kind()) {
                case TEXT -> out.append(html.substring(t.from(), t.to()).replace("<", "&lt;"));
                case COMMENT -> out.append(comments ? Foreign.comment(t.text()) : "");
                case START -> {
                    if (DROPPED_WITH_CONTENT.contains(t.name())) {
                        dropped = t.name();
                    } else if (ELEMENTS.contains(t.name())) {
                        out.append('<').append(t.name());
                        for (Map.Entry<String, String> a : t.attributes().entrySet()) {
                            if (isAllowed(a.getKey(), a.getValue())) {
                                out.append(' ').append(a.getKey()).append("=\"").append(Characters.escape(a.getValue())).append('"');
                            }
                        }
                        out.append('>');
                    }
                }
                case END -> {
                    if (ELEMENTS.contains(t.name())) out.append("</").append(t.name()).append('>');
                }
                default -> { }
            }
        }
        return out.toString();
    }

    /**
     * Whether an address can be linked without running a script.
     *
     * @param image whether it is of an image, which can be in the address itself: {@code data:image/png}
     */
    public static boolean isSafeUrl(String url, boolean image) {
        return Urls.isSafe(url, image);
    }

    /** Whether the value of a {@code style} attribute runs and imports nothing. */
    public static boolean isSafeStyle(String style) {
        return Urls.isSafeStyle(style);
    }

    private static boolean isAllowed(String name, String value) {
        boolean own = (name.startsWith("data-") || name.startsWith("aria-")) && name.length() > 5 && isPlain(name);
        if (!own && !ATTRIBUTES.contains(name)) return false;
        if (ADDRESSES.contains(name)) return Urls.isSafe(value, name.equals("src"));
        return !name.equals("style") || Urls.isSafeStyle(value);
    }

    private static boolean isPlain(String name) {
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (!(c >= 'a' && c <= 'z' || Characters.isDigit(c) || c == '-' || c == '_' || c == '.')) return false;
        }
        return true;
    }
}
