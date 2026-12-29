package com.calpano.portabletext.html;

/**
 * Something that is not in the result.
 *
 * @param name of the element, or of the type, mark or style of Portable Text
 */
public record Loss(Kind kind, String name) {

    public enum Kind {
        /** Only what was in it is there. */
        UNWRAPPED,
        /** It is gone with all that was in it. */
        DROPPED,
        /** An address that could run a script. */
        UNSAFE_ADDRESS
    }
}
