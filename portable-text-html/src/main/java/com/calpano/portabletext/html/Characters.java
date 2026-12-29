package com.calpano.portabletext.html;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Characters as HTML has them: white space, lower case, and references such as {@code &amp;}. */
final class Characters {

    /** What the numbers 0x80 to 0x9F stand for, which are controls in Unicode but were written for Windows-1252. */
    private static final String WINDOWS = "\u20AC\u0081\u201A\u0192\u201E\u2026\u2020\u2021\u02C6\u2030\u0160\u2039\u0152\u008D\u017D\u008F"
            + "\u0090\u2018\u2019\u201C\u201D\u2022\u2013\u2014\u02DC\u2122\u0161\u203A\u0153\u009D\u017E\u0178";

    private static final Map<String, String> NAMED = new HashMap<>();
    private static final Set<String> LEGACY = new HashSet<>();
    private static final int LONGEST_LEGACY = 6;

    static {
        String s = Tables.ENTITIES;
        for (int i = 0; i < s.length(); ) {
            int name = s.indexOf(' ', i);
            int value = s.indexOf(' ', name + 1);
            NAMED.put(s.substring(i, name), s.substring(name + 1, value));
            i = value + 1;
        }
        s = Tables.LEGACY;
        for (int i = 0; i < s.length(); ) {
            int name = s.indexOf(' ', i);
            LEGACY.add(s.substring(i, name));
            i = name + 1;
        }
    }

    private Characters() {}

    static boolean isSpace(char c) {
        return c == ' ' || c == '\n' || c == '\t' || c == '\r' || c == '\f';
    }

    static boolean isLetter(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z';
    }

    static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static int digit(char c, boolean hex) {
        if (isDigit(c)) return c - '0';
        if (hex && c >= 'a' && c <= 'f') return c - 'a' + 10;
        if (hex && c >= 'A' && c <= 'F') return c - 'A' + 10;
        return -1;
    }

    static boolean isBlank(String s) {
        for (int i = 0; i < s.length(); i++) if (!isSpace(s.charAt(i))) return false;
        return true;
    }

    /** ASCII letters in lower case, and nothing else changed. */
    static String lower(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) >= 'A' && s.charAt(i) <= 'Z') {
                StringBuilder b = new StringBuilder(s.length());
                for (int k = 0; k < s.length(); k++) {
                    char c = s.charAt(k);
                    b.append(c >= 'A' && c <= 'Z' ? (char) (c + 32) : c);
                }
                return b.toString();
            }
        }
        return s;
    }

    /** Line ends as {@code \n}. */
    static String lines(String s) {
        return s.indexOf('\r') < 0 ? s : s.replace("\r\n", "\n").replace('\r', '\n');
    }

    /** Text with its references replaced by what they stand for, and line ends as {@code \n}. */
    static String decode(String s, boolean attribute) {
        s = lines(s);
        int amp = s.indexOf('&');
        if (amp < 0) return s;
        StringBuilder out = new StringBuilder(s.length());
        int done = 0;
        while (amp >= 0) {
            out.append(s, done, amp);
            done = reference(s, amp, attribute, out);
            amp = s.indexOf('&', done);
        }
        return out.append(s, done, s.length()).toString();
    }

    /** Appends what the {@code &} at {@code i} stands for, if only for itself; returns the index after it. */
    private static int reference(String s, int i, boolean attribute, StringBuilder out) {
        int n = s.length();
        int k = i + 1;
        if (k < n && s.charAt(k) == '#') {
            k++;
            boolean hex = k < n && (s.charAt(k) == 'x' || s.charAt(k) == 'X');
            if (hex) k++;
            int first = k;
            int code = 0;
            for (int d; k < n && (d = digit(s.charAt(k), hex)) >= 0; k++) {
                if (code <= 0x10FFFF) code = code * (hex ? 16 : 10) + d;
            }
            if (k == first) {
                out.append('&');
                return i + 1;
            }
            if (k < n && s.charAt(k) == ';') k++;
            if (code == 0 || code > 0x10FFFF || code >= 0xD800 && code <= 0xDFFF) {
                out.append('\uFFFD');
            } else if (code >= 0x80 && code <= 0x9F) {
                out.append(WINDOWS.charAt(code - 0x80));
            } else {
                out.appendCodePoint(code);
            }
            return k;
        }
        while (k < n && k - i <= 32 && (isLetter(s.charAt(k)) || isDigit(s.charAt(k)))) k++;
        if (k < n && s.charAt(k) == ';') {
            String value = NAMED.get(s.substring(i + 1, k));
            if (value != null) {
                out.append(value);
                return k + 1;
            }
        }
        for (int end = Math.min(k, i + 1 + LONGEST_LEGACY); end > i + 2; end--) {
            String name = s.substring(i + 1, end);
            if (!LEGACY.contains(name)) continue;
            char after = end < n ? s.charAt(end) : ' ';
            // In an address, `&copy=1` is a parameter.
            if (attribute && (after == '=' || isLetter(after) || isDigit(after))) break;
            out.append(NAMED.get(name));
            return end;
        }
        out.append('&');
        return i + 1;
    }

    static String escape(String s) {
        StringBuilder b = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&' -> b.append("&amp;");
                case '<' -> b.append("&lt;");
                case '>' -> b.append("&gt;");
                case '"' -> b.append("&quot;");
                default -> b.append(c);
            }
        }
        return b.toString();
    }
}
