package com.calpano.portabletext.xml;

/** Which characters names and spaces have in XML 1.0, without {@link Character}'s tables, which J2CL lacks. */
final class XmlNames {

    private XmlNames() {}

    /** Space, tab, line feed, carriage return: what XML calls white space, and nothing else. */
    static boolean isSpace(char c) {
        return c == ' ' || c == '\n' || c == '\t' || c == '\r';
    }

    /** What may start a name. A half of a surrogate pair counts, as the characters above U+FFFF are allowed. */
    static boolean isNameStart(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c == '_' || c == ':'
                || c >= 0xc0 && c <= 0xd6 || c >= 0xd8 && c <= 0xf6 || c >= 0xf8 && c <= 0x2ff
                || c >= 0x370 && c <= 0x37d || c >= 0x37f && c <= 0x1fff || c >= 0x200c && c <= 0x200d
                || c >= 0x2070 && c <= 0x218f || c >= 0x2c00 && c <= 0x2fef || c >= 0x3001 && c <= 0xd7ff
                // Halves of pairs: those of U+10000 to U+EFFFF, which names may have, not those beyond.
                || c >= 0xd800 && c <= 0xdb7f || c >= 0xdc00 && c <= 0xdfff
                || c >= 0xf900 && c <= 0xfdcf || c >= 0xfdf0 && c <= 0xfffd;
    }

    /** What may be in a name after its first character. */
    static boolean isName(char c) {
        return isNameStart(c) || c >= '0' && c <= '9' || c == '-' || c == '.' || c == 0xb7
                || c >= 0x300 && c <= 0x36f || c >= 0x203f && c <= 0x2040;
    }

    /** What is before the first {@code :}, or null. */
    static String prefix(String name) {
        int colon = name.indexOf(':');
        return colon > 0 ? name.substring(0, colon) : null;
    }

    /** What is after the first {@code :}, or all of it. */
    static String localName(String name) {
        int colon = name.indexOf(':');
        return colon > 0 ? name.substring(colon + 1) : name;
    }

    /** Whether the code point may be in a document at all. */
    /** Whether XML 1.1 has the character, also those it allows only as a reference: all but U+0000. */
    static boolean isChar11(int c) {
        return c >= 0x1 && c <= 0xd7ff || c >= 0xe000 && c <= 0xfffd || c >= 0x10000 && c <= 0x10ffff;
    }

    /** Whether XML 1.1 allows the character only as a reference: control characters but tab, line ends and NEL. */
    static boolean isRestricted11(int c) {
        return c >= 0x1 && c <= 0x8 || c == 0xb || c == 0xc || c >= 0xe && c <= 0x1f || c >= 0x7f && c <= 0x84 || c >= 0x86 && c <= 0x9f;
    }

    static boolean isChar(int c) {
        return c >= 0x20 && c <= 0xd7ff || c == 0x9 || c == 0xa || c == 0xd || c >= 0xe000 && c <= 0xfffd
                || c >= 0x10000 && c <= 0x10ffff;
    }

    /** Appends a code point, also one above U+FFFF, which J2CL's {@code StringBuilder} has no method for. */
    static void append(StringBuilder out, int c) {
        if (c < 0x10000) {
            out.append((char) c);
        } else {
            out.append((char) (0xd800 + ((c - 0x10000) >> 10))).append((char) (0xdc00 + ((c - 0x10000) & 0x3ff)));
        }
    }
}
