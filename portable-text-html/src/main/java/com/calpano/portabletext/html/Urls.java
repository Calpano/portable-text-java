package com.calpano.portabletext.html;

import java.util.Set;

/** Which addresses and styles can do no harm. */
final class Urls {

    private static final Set<String> SCHEMES = Set.of("http", "https", "mailto", "tel", "ftp", "irc");

    /** Not SVG, which can have scripts. */
    private static final Set<String> DATA = Set.of("data:image/png", "data:image/gif", "data:image/jpeg", "data:image/jpg",
            "data:image/webp", "data:image/avif", "data:image/bmp");

    private Urls() {}

    static boolean isSafe(String url, boolean dataImage) {
        String u = compact(url);
        int colon = u.indexOf(':');
        if (colon < 0) return true;
        for (int i = 0; i < colon; i++) {
            char c = u.charAt(i);
            // Then the colon is not after a scheme, and the address is relative.
            if (c == '/' || c == '?' || c == '#') return true;
        }
        if (SCHEMES.contains(u.substring(0, colon))) return true;
        if (!dataImage || !u.startsWith("data:")) return false;
        int end = u.indexOf(';');
        int comma = u.indexOf(',');
        if (end < 0 || comma >= 0 && comma < end) end = comma;
        return end > 0 && DATA.contains(u.substring(0, end));
    }

    static boolean isSafeStyle(String style) {
        String s = compact(style);
        return s.indexOf('\\') < 0 && !s.contains("/*") && !s.contains("expression") && !s.contains("javascript:")
                && !s.contains("vbscript:") && !s.contains("-moz-binding") && !s.contains("behavior") && !s.contains("@import")
                && !s.contains("<");
    }

    /** Whether each {@code url()} is of something in the same document, and there is nothing else to be wary of. */
    static boolean isLocalStyle(String style) {
        if (!isSafeStyle(style)) return false;
        String s = compact(style);
        for (int i = s.indexOf("url("); i >= 0; i = s.indexOf("url(", i + 4)) {
            int k = i + 4;
            if (k < s.length() && (s.charAt(k) == '"' || s.charAt(k) == '\'')) k++;
            if (k >= s.length() || s.charAt(k) != '#') return false;
        }
        return !s.contains("image-set(") && !s.contains("image(");
    }

    /** In lower case, without what browsers pass over in an address: spaces and controls. */
    private static String compact(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c > ' ' && c != '\u007F') b.append(c >= 'A' && c <= 'Z' ? (char) (c + 32) : c);
        }
        return b.toString();
    }
}
