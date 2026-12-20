package com.calpano.portabletext.xml;

/**
 * Checks the declarations of a DTD and the XML declaration against the grammar of XML 1.0, and says where they are
 * not as it has them. It only checks: what the declarations mean, {@link XmlReader} reads on its own, leniently.
 */
final class XmlGrammar {

    interface Problems {
        void problem(int from, int to, String message);
    }

    private final String s;
    private final Problems problems;
    /** Where the declaration being checked ends: just before its {@code >}. */
    private int end;
    /** Whether a problem was found in the declaration being checked: one is enough. */
    private boolean found;

    XmlGrammar(String s, Problems problems) {
        this.s = s;
        this.problems = problems;
    }

    private void problem(int at, String message) {
        if (found) return;
        found = true;
        problems.problem(at, Math.min(Math.max(at + 1, end), s.length()), message);
    }

    private boolean is(int i, char c) {
        return i < end && s.charAt(i) == c;
    }

    private int space(int i) {
        while (i < end && XmlNames.isSpace(s.charAt(i))) i++;
        return i;
    }

    /** At least one space; where they end. */
    private int needSpace(int i, String what) {
        int j = space(i);
        if (j == i) problem(i, "a space is needed " + what);
        return j;
    }

    private int name(int i, String what) {
        if (i >= end || !XmlNames.isNameStart(s.charAt(i))) {
            problem(i, what + " is needed here");
            return i;
        }
        int j = i + 1;
        while (j < end && XmlNames.isName(s.charAt(j))) j++;
        return j;
    }

    /** Where a name from {@code from} to {@code to} has a colon, which namespaces allow only in elements and attributes. */
    private int noColon(int from, int to) {
        int colon = s.indexOf(':', from);
        if (colon >= 0 && colon < to) problem(colon, "a colon in the name of an entity or notation, which namespaces do not allow");
        return to;
    }

    private int nmtoken(int i) {
        int j = i;
        while (j < end && XmlNames.isName(s.charAt(j))) j++;
        if (j == i) problem(i, "a name token is needed here");
        return j;
    }

    private boolean keyword(int i, String word) {
        return s.startsWith(word, i) && (i + word.length() >= end || !XmlNames.isName(s.charAt(i + word.length())));
    }

    /** A quoted literal; where it ends, after its quote, or -1. */
    private int literal(int i, String what) {
        if (!is(i, '"') && !is(i, '\'')) {
            problem(i, what + " in quotes is needed here");
            return -1;
        }
        int close = s.indexOf(s.charAt(i), i + 1);
        if (close < 0 || close >= end) {
            problem(i, what + " without its end quote");
            return -1;
        }
        return close + 1;
    }

    /** Where the {@code >} is that ends the declaration from {@code i}, not one in quotes; -1 where there is none. */
    static int declarationEnd(String s, int i, int to) {
        while (i < to) {
            char c = s.charAt(i);
            if (c == '>') return i;
            if (c == '"' || c == '\'') {
                int close = s.indexOf(c, i + 1);
                if (close < 0 || close >= to) return -1;
                i = close;
            }
            i++;
        }
        return -1;
    }

    // ---- Declarations ----

    /**
     * The declaration at {@code i}, which starts with {@code <!}, up to {@code to} at the most. Says what is wrong with
     * it, and where it ends, after its {@code >}.
     */
    int declaration(int i, int to) {
        found = false;
        int close = declarationEnd(s, i, to);
        end = close < 0 ? to : close;
        if (close < 0) problem(i, "a declaration that does not end");
        if (keyword(i + 2, "ELEMENT")) element(i + 9);
        else if (keyword(i + 2, "ATTLIST")) attlist(i + 9);
        else if (keyword(i + 2, "ENTITY")) entity(i + 8);
        else if (keyword(i + 2, "NOTATION")) notation(i + 10);
        else if (s.startsWith("<![", i)) problem(i, "a conditional section, which only a DTD of its own may have");
        else problem(i, "no declaration of XML: ELEMENT, ATTLIST, ENTITY or NOTATION");
        return close < 0 ? to : close + 1;
    }

    private void done(int i) {
        if (space(i) < end) problem(space(i), "the declaration should end here");
    }

    private void element(int i) {
        i = needSpace(i, "after ELEMENT");
        i = name(i, "the name of an element");
        i = needSpace(i, "after the name");
        if (keyword(i, "EMPTY")) i += 5;
        else if (keyword(i, "ANY")) i += 3;
        else if (is(i, '(')) i = content(i);
        else problem(i, "EMPTY, ANY or a model in ( ) is needed here");
        done(i);
    }

    /** A model in parentheses: mixed with {@code #PCDATA}, or of elements. */
    private int content(int i) {
        int j = space(i + 1);
        if (s.startsWith("#PCDATA", j)) {
            j = space(j + 7);
            boolean names = false;
            while (is(j, '|')) {
                j = space(j + 1);
                j = name(j, "the name of an element");
                j = space(j);
                names = true;
            }
            if (!is(j, ')')) {
                problem(j, "a | or ) is needed here");
                return j;
            }
            j++;
            if (is(j, '*')) return j + 1;
            if (names) problem(j, "a model with #PCDATA and names ends with )*");
            else if (is(j, '?') || is(j, '+')) problem(j, "a model of #PCDATA alone ends with ) or )*");
            return j;
        }
        return particle(i);
    }

    /** A name or a group, with its ? * or +. Not recursive in Java: groups may be deep. */
    private int particle(int i) {
        // Per group open, its separator: 0 for none yet, else | or ,.
        StringBuilder separators = new StringBuilder();
        int j = i;
        while (true) {
            if (found) return j;
            // An item: a group opens, or a name.
            if (is(j, '(')) {
                separators.append('\0');
                j = space(j + 1);
                continue;
            }
            if (s.startsWith("#PCDATA", j)) {
                problem(j, "#PCDATA only comes first, in a model of its own");
                return j;
            }
            j = name(j, "a name or ( is needed here, or the name of an element");
            j = quantifier(j);
            // After an item: a separator, or the group closes.
            while (true) {
                if (separators.length() == 0) return j;
                j = space(j);
                char open = separators.charAt(separators.length() - 1);
                if (is(j, ')')) {
                    separators.setLength(separators.length() - 1);
                    j = quantifier(j + 1);
                    continue;
                }
                if (is(j, '|') || is(j, ',')) {
                    char c = s.charAt(j);
                    if (open != '\0' && open != c) {
                        problem(j, "a group has either | or , between its items, not both");
                        return j;
                    }
                    separators.setCharAt(separators.length() - 1, c);
                    j = space(j + 1);
                    break;
                }
                problem(j, "a | , or ) is needed here");
                return j;
            }
        }
    }

    private int quantifier(int j) {
        return is(j, '?') || is(j, '*') || is(j, '+') ? j + 1 : j;
    }

    private void attlist(int i) {
        i = needSpace(i, "after ATTLIST");
        i = name(i, "the name of an element");
        while (!found) {
            int before = i;
            i = space(i);
            if (i >= end) return;
            if (i == before) problem(i, "a space is needed before an attribute");
            i = name(i, "the name of an attribute");
            i = needSpace(i, "after the name of an attribute");
            i = attributeType(i);
            i = needSpace(i, "after the type of an attribute");
            if (keyword(i, "#REQUIRED")) i += 9;
            else if (keyword(i, "#IMPLIED")) i += 8;
            else {
                if (keyword(i, "#FIXED")) i = needSpace(i + 6, "after #FIXED");
                int close = literal(i, "a default value, #REQUIRED or #IMPLIED");
                if (close < 0) return;
                value(i + 1, close - 1, true);
                i = close;
            }
        }
    }

    private int attributeType(int i) {
        for (String type : new String[] {"CDATA", "IDREFS", "IDREF", "ID", "ENTITY", "ENTITIES", "NMTOKENS", "NMTOKEN"}) {
            if (keyword(i, type)) return i + type.length();
        }
        if (keyword(i, "NOTATION")) {
            i = needSpace(i + 8, "after NOTATION");
            if (!is(i, '(')) {
                problem(i, "the notations in ( ) are needed here");
                return i;
            }
            return enumeration(i, true);
        }
        if (is(i, '(')) return enumeration(i, false);
        problem(i, "a type of attribute is needed here: CDATA, ID, IDREF, IDREFS, ENTITY, ENTITIES, NMTOKEN, NMTOKENS, NOTATION or ( )");
        return i;
    }

    private int enumeration(int i, boolean names) {
        int j = space(i + 1);
        while (true) {
            j = names ? name(j, "the name of a notation") : nmtoken(j);
            j = space(j);
            if (is(j, ')')) return j + 1;
            if (!is(j, '|')) {
                problem(j, "a | or ) is needed here");
                return j;
            }
            j = space(j + 1);
        }
    }

    /** The text of a value in quotes: {@code <} only in an entity, {@code &} only as a reference. */
    private void value(int from, int to, boolean attribute) {
        for (int k = from; k < to; k++) {
            char c = s.charAt(k);
            if (attribute && c == '<') problem(k, "a < in a value: write &lt;");
            else if (c == '&' && reference(k, to) < 0) problem(k, "a & that starts no reference: write &amp;");
            else if (!attribute && c == '%') problem(k, "a parameter entity in the value of an entity, which only a DTD of its own may have");
        }
    }

    /** Where the reference at {@code k} ends, after its {@code ;}; -1 where it is none. */
    private int reference(int k, int to) {
        int j = k + 1;
        if (j < to && s.charAt(j) == '#') {
            j++;
            boolean hex = j < to && s.charAt(j) == 'x';
            if (hex) j++;
            int digits = j;
            while (j < to && (s.charAt(j) >= '0' && s.charAt(j) <= '9' || hex && "abcdefABCDEF".indexOf(s.charAt(j)) >= 0)) j++;
            return j > digits && j < to && s.charAt(j) == ';' ? j + 1 : -1;
        }
        if (j >= to || !XmlNames.isNameStart(s.charAt(j))) return -1;
        while (j < to && XmlNames.isName(s.charAt(j))) j++;
        return j < to && s.charAt(j) == ';' ? j + 1 : -1;
    }

    private void entity(int i) {
        i = needSpace(i, "after ENTITY");
        boolean parameter = is(i, '%');
        if (parameter) i = needSpace(i + 1, "after %");
        i = noColon(i, name(i, "the name of an entity"));
        i = needSpace(i, "after the name of an entity");
        if (is(i, '"') || is(i, '\'')) {
            int close = literal(i, "a value");
            if (close < 0) return;
            value(i + 1, close - 1, false);
            done(close);
            return;
        }
        i = externalId(i, false);
        if (found) return;
        int j = space(i);
        if (keyword(j, "NDATA")) {
            if (parameter) problem(j, "a parameter entity has no NDATA");
            if (j == i) problem(j, "a space is needed before NDATA");
            j = needSpace(j + 5, "after NDATA");
            j = name(j, "the name of a notation");
        }
        done(j);
    }

    private void notation(int i) {
        i = needSpace(i, "after NOTATION");
        i = noColon(i, name(i, "the name of a notation"));
        i = needSpace(i, "after the name of a notation");
        done(externalId(i, true));
    }

    /** {@code SYSTEM "..."} or {@code PUBLIC "..." "..."}; a notation may have the public id alone. */
    int externalId(int i, boolean publicAlone) {
        if (keyword(i, "SYSTEM")) {
            i = needSpace(i + 6, "after SYSTEM");
            int close = literal(i, "a system id");
            return close < 0 ? i : close;
        }
        if (keyword(i, "PUBLIC")) {
            i = needSpace(i + 6, "after PUBLIC");
            int close = literal(i, "a public id");
            if (close < 0) return i;
            publicId(i + 1, close - 1);
            int j = space(close);
            if (publicAlone && (j >= end || !is(j, '"') && !is(j, '\''))) return j;
            if (j == close) problem(j, "a space is needed before the system id");
            close = literal(j, "a system id");
            return close < 0 ? j : close;
        }
        problem(i, "SYSTEM or PUBLIC is needed here, or a value in quotes");
        return i;
    }

    private void publicId(int from, int to) {
        for (int k = from; k < to; k++) {
            char c = s.charAt(k);
            boolean ok = c == ' ' || c == '\r' || c == '\n' || c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9'
                    || "-'()+,./:=?;!*#@$_%".indexOf(c) >= 0;
            if (!ok) {
                problem(k, "a character that a public id may not have");
                return;
            }
        }
    }

    /** The external id of a DOCTYPE, from {@code i} up to {@code to}, for its public id and its quotes. */
    void doctypeId(int i, int to) {
        found = false;
        end = to;
        externalId(i, false);
    }

    // ---- The XML declaration ----

    /** {@code <?xml version="1.0" encoding="..." standalone="..."?>}: its data, from {@code from} to {@code to}. */
    void xmlDeclaration(int from, int to) {
        found = false;
        end = to;
        int i = from;
        String[] names = {"version", "encoding", "standalone"};
        int next = 0;
        boolean first = true;
        while (true) {
            int before = i;
            i = space(i);
            if (i >= end) break;
            if (!first && i == before) problem(i, "a space is needed between the parts of the declaration");
            int nameEnd = i;
            while (nameEnd < end && XmlNames.isName(s.charAt(nameEnd))) nameEnd++;
            String name = s.substring(i, nameEnd);
            int k = next;
            while (k < names.length && !names[k].equals(name)) k++;
            if (k == names.length) {
                problem(i, first && !name.equals("version") ? "the declaration starts with its version" : name.isEmpty() ? "a part of the declaration is needed here"
                        : name + " is no part of the declaration, or not here: version, encoding, standalone, in this order");
                return;
            }
            if (first && k != 0) {
                problem(i, "the declaration starts with its version");
                return;
            }
            next = k + 1;
            first = false;
            i = space(nameEnd);
            if (!is(i, '=')) {
                problem(i, "an = is needed here");
                return;
            }
            i = space(i + 1);
            int close = literal(i, "a value");
            if (close < 0) return;
            String value = s.substring(i + 1, close - 1);
            boolean ok = switch (name) {
                case "version" -> isVersion(value);
                case "encoding" -> isEncoding(value);
                default -> value.equals("yes") || value.equals("no");
            };
            if (!ok) problem(i, "not a value of " + name + (name.equals("standalone") ? ": yes or no" : ""));
            i = close;
        }
        if (first) problem(from, "the declaration needs its version");
    }

    private static boolean isVersion(String v) {
        if (!v.startsWith("1.") || v.length() == 2) return false;
        for (int i = 2; i < v.length(); i++) if (v.charAt(i) < '0' || v.charAt(i) > '9') return false;
        return true;
    }

    private static boolean isEncoding(String e) {
        if (e.isEmpty() || !(e.charAt(0) >= 'a' && e.charAt(0) <= 'z' || e.charAt(0) >= 'A' && e.charAt(0) <= 'Z')) return false;
        for (int i = 1; i < e.length(); i++) {
            char c = e.charAt(i);
            if (!(c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '.' || c == '_' || c == '-')) return false;
        }
        return true;
    }
}
