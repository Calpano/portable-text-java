package com.calpano.portabletext.xml;

/**
 * Makes text of the bytes of an XML file, as XML says how: a byte order mark, else the bytes of {@code <?xml}, else
 * the encoding in the declaration, else UTF-8. Knows UTF-8, UTF-16, ISO-8859-1, US-ASCII, windows-1252 and windows-1251, which
 * are those that files have; others are read as UTF-8. Bytes that are wrong become U+FFFD: nothing fails, and
 * {@link #decode(byte[], XmlHandler)} says where, and where the byte order mark and the declaration disagree.
 * Without {@code java.nio.charset}, which J2CL lacks.
 */
public final class XmlBytes {

    /** windows-1252 from 0x80 to 0xff, for Western languages. */
    private static final String WINDOWS_1252 = "\u20ac\ufffd\u201a\u0192\u201e\u2026\u2020\u2021\u02c6\u2030\u0160\u2039\u0152\ufffd\u017d\ufffd\ufffd\u2018\u2019\u201c\u201d\u2022\u2013\u2014\u02dc\u2122\u0161\u203a\u0153\ufffd\u017e\u0178\u00a0\u00a1\u00a2\u00a3\u00a4\u00a5\u00a6\u00a7\u00a8\u00a9\u00aa\u00ab\u00ac\u00ad\u00ae\u00af\u00b0\u00b1\u00b2\u00b3\u00b4\u00b5\u00b6\u00b7\u00b8\u00b9\u00ba\u00bb\u00bc\u00bd\u00be\u00bf\u00c0\u00c1\u00c2\u00c3\u00c4\u00c5\u00c6\u00c7\u00c8\u00c9\u00ca\u00cb\u00cc\u00cd\u00ce\u00cf\u00d0\u00d1\u00d2\u00d3\u00d4\u00d5\u00d6\u00d7\u00d8\u00d9\u00da\u00db\u00dc\u00dd\u00de\u00df\u00e0\u00e1\u00e2\u00e3\u00e4\u00e5\u00e6\u00e7\u00e8\u00e9\u00ea\u00eb\u00ec\u00ed\u00ee\u00ef\u00f0\u00f1\u00f2\u00f3\u00f4\u00f5\u00f6\u00f7\u00f8\u00f9\u00fa\u00fb\u00fc\u00fd\u00fe\u00ff";
    /** windows-1251 from 0x80 to 0xff, for Cyrillic. */
    private static final String WINDOWS_1251 = "\u0402\u0403\u201a\u0453\u201e\u2026\u2020\u2021\u20ac\u2030\u0409\u2039\u040a\u040c\u040b\u040f\u0452\u2018\u2019\u201c\u201d\u2022\u2013\u2014\ufffd\u2122\u0459\u203a\u045a\u045c\u045b\u045f\u00a0\u040e\u045e\u0408\u00a4\u0490\u00a6\u00a7\u0401\u00a9\u0404\u00ab\u00ac\u00ad\u00ae\u0407\u00b0\u00b1\u0406\u0456\u0491\u00b5\u00b6\u00b7\u0451\u2116\u0454\u00bb\u0458\u0405\u0455\u0457\u0410\u0411\u0412\u0413\u0414\u0415\u0416\u0417\u0418\u0419\u041a\u041b\u041c\u041d\u041e\u041f\u0420\u0421\u0422\u0423\u0424\u0425\u0426\u0427\u0428\u0429\u042a\u042b\u042c\u042d\u042e\u042f\u0430\u0431\u0432\u0433\u0434\u0435\u0436\u0437\u0438\u0439\u043a\u043b\u043c\u043d\u043e\u043f\u0440\u0441\u0442\u0443\u0444\u0445\u0446\u0447\u0448\u0449\u044a\u044b\u044c\u044d\u044e\u044f";

    private final XmlHandler problems;
    private final StringBuilder out;

    private XmlBytes(XmlHandler problems, int length) {
        this.problems = problems;
        this.out = new StringBuilder(length);
    }

    /** The text of the bytes, without a byte order mark. */
    public static String decode(byte[] bytes) {
        return decode(bytes, new XmlHandler() {});
    }

    /**
     * The text of the bytes, without a byte order mark; tells {@code problems} what is wrong with them, at places in that
     * text: bytes that are no characters, a byte order mark and a declaration that name different encodings, and an
     * encoding that is not known.
     */
    public static String decode(byte[] bytes, XmlHandler problems) {
        XmlBytes d = new XmlBytes(problems, bytes.length);
        int n = bytes.length;
        String found;
        if (n >= 3 && (bytes[0] & 0xff) == 0xef && (bytes[1] & 0xff) == 0xbb && (bytes[2] & 0xff) == 0xbf) {
            d.utf8(bytes, 3);
            found = "utf-8";
        } else if (n >= 2 && (bytes[0] & 0xff) == 0xfe && (bytes[1] & 0xff) == 0xff) {
            d.utf16(bytes, 2, true);
            found = "utf-16";
        } else if (n >= 2 && (bytes[0] & 0xff) == 0xff && (bytes[1] & 0xff) == 0xfe) {
            d.utf16(bytes, 2, false);
            found = "utf-16";
        } else if (n >= 4 && bytes[0] == 0 && bytes[1] == '<' && bytes[2] == 0 && bytes[3] == '?') {
            d.utf16(bytes, 0, true);
            found = "utf-16";
        } else if (n >= 4 && bytes[0] == '<' && bytes[1] == 0 && bytes[2] == '?' && bytes[3] == 0) {
            d.utf16(bytes, 0, false);
            found = "utf-16";
        } else {
            String encoding = declared(bytes);
            if (encoding.equals("iso-8859-1") || encoding.equals("latin1") || encoding.equals("iso_8859-1") || encoding.equals("us-ascii")
                    || encoding.equals("ascii")) {
                d.single(bytes, null);
            } else if (encoding.equals("windows-1252") || encoding.equals("cp1252")) {
                d.single(bytes, WINDOWS_1252);
            } else if (encoding.equals("windows-1251") || encoding.equals("cp1251")) {
                d.single(bytes, WINDOWS_1251);
            } else {
                d.utf8(bytes, 0);
                if (!encoding.isEmpty() && !encoding.equals("utf-8") && !encoding.equals("utf8")) {
                    String why = encoding.startsWith("utf-16") || encoding.startsWith("ucs-2") || encoding.startsWith("iso-10646")
                            ? "the declaration names " + encoding + ", but the bytes are not: no byte order mark"
                            : "the encoding " + encoding + " is not known here: read as UTF-8";
                    problems.problem(0, 0, why);
                }
            }
            return d.out.toString();
        }
        String text = d.out.toString();
        String encoding = declared(text);
        boolean agrees = encoding.isEmpty() || (found.equals("utf-8") ? encoding.equals("utf-8") || encoding.equals("utf8")
                : encoding.startsWith("utf-16") || encoding.startsWith("ucs-2") || encoding.startsWith("iso-10646-ucs-2"));
        if (!agrees) problems.problem(0, 0, "the bytes are " + found.toUpperCase() + ", but the declaration names " + encoding);
        return text;
    }

    /** The encoding that the declaration at the start of a text names, in small letters; {@code ""} where there is none. */
    static String declared(String s) {
        int end = s.indexOf("?>");
        if (!s.startsWith("<?xml") || end < 0) return "";
        int at = s.indexOf("encoding", 5);
        if (at < 0 || at > end) return "";
        at += 8;
        while (at < end && (XmlNames.isSpace(s.charAt(at)) || s.charAt(at) == '=')) at++;
        if (at >= end || s.charAt(at) != '"' && s.charAt(at) != '\'') return "";
        int close = s.indexOf(s.charAt(at), at + 1);
        return close < 0 || close > end ? "" : s.substring(at + 1, close).toLowerCase();
    }

    /** U+FFFD for bytes that are no character, and a problem, joined to the one before where they follow it. */
    private int lastWrong = -2;

    private void wrong(String what) {
        int at = out.length();
        out.append('\uFFFD');
        if (lastWrong == at - 1) {
            lastWrong = at;
            return;
        }
        lastWrong = at;
        problems.problem(at, at + 1, what);
    }

    /** The encoding that the declaration names, in small letters; {@code ""} where there is none. */
    static String declared(byte[] bytes) {
        int n = Math.min(bytes.length, 256);
        StringBuilder head = new StringBuilder(n);
        for (int i = 0; i < n; i++) head.append((char) (bytes[i] & 0xff));
        return declared(head.toString());
    }

    /** @param high what 0x80 to 0xff are, or null for ISO-8859-1 */
    private void single(byte[] bytes, String high) {
        for (byte b : bytes) {
            int c = b & 0xff;
            char ch = high != null && c >= 0x80 ? high.charAt(c - 0x80) : (char) c;
            if (ch == '\uFFFD') wrong("a byte that is no character of this encoding");
            else out.append(ch);
        }
    }

    private void utf16(byte[] bytes, int from, boolean bigEndian) {
        int count = (bytes.length - from) / 2;
        for (int k = 0; k < count; k++) {
            char c = unit(bytes, from + 2 * k, bigEndian);
            if (c >= 0xd800 && c <= 0xdbff && k + 1 < count) {
                char next = unit(bytes, from + 2 * k + 2, bigEndian);
                if (next >= 0xdc00 && next <= 0xdfff) {
                    out.append(c).append(next);
                    k++;
                    continue;
                }
            }
            // Half of a pair on its own is no character.
            if (c >= 0xd800 && c <= 0xdfff) wrong("half of a surrogate pair");
            else out.append(c);
        }
        if ((bytes.length - from) % 2 != 0) wrong("a byte left over at the end of UTF-16");
    }

    private static char unit(byte[] bytes, int i, boolean bigEndian) {
        int high = bytes[bigEndian ? i : i + 1] & 0xff;
        int low = bytes[bigEndian ? i + 1 : i] & 0xff;
        return (char) (high << 8 | low);
    }

    private void utf8(byte[] bytes, int from) {
        int i = from;
        while (i < bytes.length) {
            int b = bytes[i] & 0xff;
            int more;
            int c;
            int least;
            if (b < 0x80) {
                out.append((char) b);
                i++;
                continue;
            } else if (b >= 0xc2 && b <= 0xdf) {
                more = 1;
                c = b & 0x1f;
                least = 0x80;
            } else if (b >= 0xe0 && b <= 0xef) {
                more = 2;
                c = b & 0x0f;
                least = 0x800;
            } else if (b >= 0xf0 && b <= 0xf4) {
                more = 3;
                c = b & 0x07;
                least = 0x10000;
            } else {
                wrong("bytes that are no UTF-8");
                i++;
                continue;
            }
            int j = i + 1;
            while (j <= i + more && j < bytes.length && (bytes[j] & 0xc0) == 0x80) {
                c = c << 6 | bytes[j] & 0x3f;
                j++;
            }
            if (j != i + more + 1 || c < least || c > 0x10ffff || c >= 0xd800 && c <= 0xdfff) {
                // Wrong or cut off: one replacement for what was read.
                wrong("bytes that are no UTF-8");
                i = j;
                continue;
            }
            XmlNames.append(out, c);
            i = j;
        }
    }
}
