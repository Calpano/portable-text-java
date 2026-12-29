package com.calpano.portabletext.html;

import com.calpano.portabletext.Node;

import java.util.Map;

/**
 * A piece of HTML.
 *
 * @param name of a tag, in lower case
 * @param text of a text or comment, with references replaced; the source of what is {@link Kind#FOREIGN}
 * @param node Portable Text that is between tags, see {@link HtmlObjects}
 * @param from where it starts in the source
 */
record Token(Kind kind, String name, Map<String, String> attributes, boolean selfClosing, String text, Node node, int from, int to) {

    enum Kind {
        START,
        END,
        TEXT,
        COMMENT,
        DOCTYPE,
        /** An {@code svg} or {@code math} as a whole, as XML. */
        FOREIGN,
        /** Portable Text that is a block. */
        BLOCK,
        /** Portable Text that is in a block. */
        INLINE
    }

    static Token text(Kind kind, String text, int from, int to) {
        return new Token(kind, null, Map.of(), false, text, null, from, to);
    }

    static Token node(Kind kind, Node node) {
        return new Token(kind, null, Map.of(), false, null, node, 0, 0);
    }
}
