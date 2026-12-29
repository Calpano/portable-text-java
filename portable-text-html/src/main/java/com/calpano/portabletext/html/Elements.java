package com.calpano.portabletext.html;

import java.util.Set;

/** What there is to know of the elements of HTML. */
final class Elements {

    /** Without content and end tag. */
    static final Set<String> VOID = Set.of("area", "base", "basefont", "bgsound", "br", "col", "embed", "frame", "hr", "img", "input",
            "keygen", "link", "meta", "param", "source", "track", "wbr");

    /** Those that go on in the next block when they are not closed. */
    static final Set<String> FORMATTING = Set.of("a", "b", "big", "code", "em", "font", "i", "nobr", "s", "small", "strike", "strong", "tt", "u");

    static final Set<String> HEADINGS = Set.of("h1", "h2", "h3", "h4", "h5", "h6");

    /** Those that end a paragraph. */
    static final Set<String> CLOSES_P = Set.of("address", "article", "aside", "blockquote", "center", "details", "dialog", "dir", "div",
            "dl", "fieldset", "figcaption", "figure", "footer", "form", "header", "hgroup", "hr", "listing", "main", "menu", "nav", "ol", "p",
            "plaintext", "pre", "search", "section", "summary", "table", "ul", "xmp", "h1", "h2", "h3", "h4", "h5", "h6");

    /** Those that an end tag of something within does not get past. */
    static final Set<String> SPECIAL = Set.of("address", "applet", "article", "aside", "blockquote", "body", "button", "caption",
            "center", "col", "colgroup", "dd", "details", "dir", "div", "dl", "dt", "fieldset", "figcaption", "figure", "footer",
            "form", "frameset", "h1", "h2", "h3", "h4", "h5", "h6", "head", "header", "hgroup", "html", "iframe", "li", "listing", "main",
            "marquee", "menu", "nav", "noembed", "noframes", "noscript", "object", "ol", "p", "plaintext", "pre", "script", "search",
            "section", "select", "style", "summary", "table", "tbody", "td", "template", "textarea", "tfoot", "th", "thead", "title",
            "tr", "ul", "xmp");

    /** Those that nothing within closes anything outside of. */
    static final Set<String> SCOPE = Set.of("applet", "caption", "html", "marquee", "object", "table", "td", "template", "th", "select");

    /** Those in which formatting starts anew. */
    static final Set<String> MARKERS = Set.of("applet", "caption", "marquee", "object", "td", "template", "th");

    static final Set<String> TABLE_PARTS = Set.of("table", "tbody", "tfoot", "thead", "tr");

    static final Set<String> ROW_GROUPS = Set.of("tbody", "tfoot", "thead");

    /** Those that need no end tag where something else ends. */
    static final Set<String> IMPLIED_END = Set.of("dd", "dt", "li", "optgroup", "option", "p", "rb", "rp", "rt", "rtc");

    /** Those that cannot be in {@code svg} and end it. */
    static final Set<String> ENDS_FOREIGN = Set.of("b", "big", "blockquote", "body", "br", "center", "code", "dd", "div", "dl", "dt", "em",
            "embed", "h1", "h2", "h3", "h4", "h5", "h6", "head", "hr", "i", "img", "li", "listing", "menu", "meta", "nobr", "ol", "p",
            "pre", "ruby", "s", "small", "span", "strong", "strike", "sub", "sup", "table", "tt", "u", "ul", "var");

    /** Those of {@code svg} and {@code math} in which there can be HTML. */
    static final Set<String> HTML_IN_FOREIGN = Set.of("foreignobject", "desc", "title", "annotation-xml", "mi", "mo", "mn", "ms", "mtext");

    /** Blocks that say nothing Portable Text could keep: only what is in them counts, and nothing is lost. */
    static final Set<String> PLAIN_BLOCKS = Set.of("address", "article", "aside", "body", "center", "div", "footer", "header",
            "hgroup", "html", "main", "nav", "search", "section");

    /** The same for what is in text. */
    static final Set<String> PLAIN_INLINES = Set.of("bdi", "bdo", "data", "nobr", "noscript", "picture", "span", "time");

    /** Further blocks: others are taken for inline. */
    static final Set<String> OTHER_BLOCKS = Set.of("dialog", "fieldset", "form", "frameset", "legend", "optgroup", "option",
            "marquee", "caption", "tbody", "thead", "tfoot", "tr", "td", "th", "li", "dt", "dd", "figcaption", "summary");

    /** Those whose content is no text of the document. */
    static final Set<String> NO_TEXT = Set.of("area", "audio", "base", "basefont", "bgsound", "col", "colgroup", "datalist", "embed",
            "frame", "iframe", "input", "keygen", "link", "meta", "noembed", "noframes", "param", "script", "select", "source",
            "style", "template", "textarea", "title", "track");

    /** Those whose content is written as it is. */
    static final Set<String> RAW_TEXT = Set.of("iframe", "noembed", "noframes", "plaintext", "script", "style", "xmp");

    private Elements() {}
}
