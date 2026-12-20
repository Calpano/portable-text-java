package com.calpano.portabletext.xml;

/**
 * Resolves a URI reference against a base, as RFC 3986 section 5.2 has it, for {@code xml:base} and links. Works on the
 * text of URIs alone: nothing is fetched or decoded, and it runs where J2CL does.
 */
public final class XmlUris {

    private XmlUris() {}

    /**
     * {@code reference} resolved against {@code base}. Where {@code base} has no scheme, the result is relative as well,
     * by the same rules: {@code resolve("a/b.svg", "c.png")} is {@code a/c.png}.
     */
    public static String resolve(String base, String reference) {
        String[] r = parse(reference);
        String[] b = parse(base);
        String scheme, authority, path, query;
        if (r[0] != null) {
            scheme = r[0];
            authority = r[1];
            path = dots(r[2]);
            query = r[3];
        } else {
            scheme = b[0];
            if (r[1] != null) {
                authority = r[1];
                path = dots(r[2]);
                query = r[3];
            } else {
                authority = b[1];
                if (r[2].isEmpty()) {
                    path = b[2];
                    query = r[3] != null ? r[3] : b[3];
                } else {
                    path = r[2].startsWith("/") ? removeDots(r[2]) : dots(merge(b, r[2]));
                    query = r[3];
                }
            }
        }
        StringBuilder out = new StringBuilder();
        if (scheme != null) out.append(scheme).append(':');
        if (authority != null) out.append("//").append(authority);
        out.append(path);
        if (query != null) out.append('?').append(query);
        if (r[4] != null) out.append('#').append(r[4]);
        return out.toString();
    }

    /** Scheme, authority, path, query and fragment; null for those not there, the path "" at least. */
    static String[] parse(String uri) {
        String[] out = new String[5];
        int i = 0;
        int n = uri.length();
        int colon = 0;
        while (colon < n && isSchemeChar(uri.charAt(colon), colon == 0)) colon++;
        if (colon > 0 && colon < n && uri.charAt(colon) == ':') {
            out[0] = uri.substring(0, colon);
            i = colon + 1;
        }
        if (uri.startsWith("//", i)) {
            int end = i + 2;
            while (end < n && "/?#".indexOf(uri.charAt(end)) < 0) end++;
            out[1] = uri.substring(i + 2, end);
            i = end;
        }
        int end = i;
        while (end < n && "?#".indexOf(uri.charAt(end)) < 0) end++;
        out[2] = uri.substring(i, end);
        i = end;
        if (i < n && uri.charAt(i) == '?') {
            end = i + 1;
            while (end < n && uri.charAt(end) != '#') end++;
            out[3] = uri.substring(i + 1, end);
            i = end;
        }
        if (i < n && uri.charAt(i) == '#') out[4] = uri.substring(i + 1);
        return out;
    }

    private static boolean isSchemeChar(char c, boolean first) {
        boolean letter = c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z';
        return first ? letter : letter || c >= '0' && c <= '9' || c == '+' || c == '-' || c == '.';
    }

    private static String merge(String[] base, String path) {
        if (base[1] != null && base[2].isEmpty()) return "/" + path;
        int slash = base[2].lastIndexOf('/');
        return base[2].substring(0, slash + 1) + path;
    }

    /** The path without {@code .} and {@code ..}; a relative path keeps the {@code ..} that lead out of it. */
    private static String dots(String path) {
        if (path.isEmpty() || path.startsWith("/")) return removeDots(path);
        java.util.List<String> out = new java.util.ArrayList<>();
        boolean folder = false;
        int i = 0;
        while (i <= path.length()) {
            int j = path.indexOf('/', i);
            if (j < 0) j = path.length();
            String segment = path.substring(i, j);
            boolean last = j == path.length();
            if (segment.equals(".")) {
                folder = last;
            } else if (segment.equals("..")) {
                if (!out.isEmpty() && !out.get(out.size() - 1).equals("..")) out.remove(out.size() - 1);
                else out.add("..");
                folder = last;
            } else {
                out.add(segment);
                folder = false;
            }
            i = j + 1;
        }
        StringBuilder joined = new StringBuilder();
        for (int k = 0; k < out.size(); k++) joined.append(k > 0 ? "/" : "").append(out.get(k));
        if (folder && !out.isEmpty()) joined.append('/');
        return joined.toString();
    }

    /** The path without {@code .} and {@code ..}, as section 5.2.4 has it. */
    static String removeDots(String path) {
        StringBuilder out = new StringBuilder();
        String in = path;
        while (!in.isEmpty()) {
            if (in.startsWith("../")) {
                in = in.substring(3);
            } else if (in.startsWith("./")) {
                in = in.substring(2);
            } else if (in.startsWith("/./")) {
                in = in.substring(2);
            } else if (in.equals("/.")) {
                in = "/";
            } else if (in.startsWith("/../") || in.equals("/..")) {
                in = in.length() == 3 ? "/" : in.substring(3);
                int slash = out.lastIndexOf("/");
                out.setLength(Math.max(slash, 0));
            } else if (in.equals(".") || in.equals("..")) {
                in = "";
            } else {
                int slash = in.indexOf('/', in.startsWith("/") ? 1 : 0);
                if (slash < 0) slash = in.length();
                out.append(in, 0, slash);
                in = in.substring(slash);
            }
        }
        return out.toString();
    }
}
