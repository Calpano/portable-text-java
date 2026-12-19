package com.calpano.textblocks.xml;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads XML, also XML that is broken, and tells an {@link XmlHandler} what is there.
 *
 * <p>It never gives up. A file that is half edited, or written by a tool that got a quote wrong, still has something to
 * show, so what the reader cannot read becomes {@link XmlHandler#raw} with the source as it is, and what it can read
 * despite a mistake comes with a {@link XmlHandler#problem}. Two rules cover what broken files do:
 * <ul>
 *   <li>An end tag closes the element it names, and those still open in it. An end tag that names no element that is
 *   open is raw: {@code <a><b></a>} is an {@code a} with an empty {@code b}.
 *   <li>Whatever does not end, such as a comment, CDATA or a tag, is raw up to where it would end at the latest.
 * </ul>
 *
 * <p>What it does that files use, SVGs in particular: namespaces; entities declared in the internal subset of the
 * {@code DOCTYPE}, also with elements in them, as some programs write; references to characters; line ends and spaces
 * in attribute values as XML has them; defaults of attributes that an {@code <!ATTLIST>} of the internal subset gives;
 * a problem for each run of characters that XML does not allow. What it does not do: validate, or read an external DTD
 * or entity. Its input is text: {@link XmlBytes} makes text of bytes.
 *
 * <p>It runs where J2CL does.
 */
public final class XmlReader {

    /** How many characters entities may stand for in all, against files that grow a billion times when read. */
    static final int MOST_EXPANDED = 1 << 22;
    /** How deep entities may be in entities. */
    static final int DEEPEST = 16;

    private XmlReader() {}

    /** Reads {@code source} and tells {@code handler} what is there. */
    public static void read(String source, XmlHandler handler) {
        handler.startDocument(source);
        Reader reader = new Reader(source, handler, new Context(), -1, -1);
        // A byte order mark is no part of the document.
        if (source.startsWith("﻿")) reader.at = 1;
        reader.run();
        handler.endDocument();
    }

    /**
     * Whether the first line of a file is an XML declaration, as XML has it at the very start: then it is XML, whatever
     * its name ends with. A byte order mark may come before it.
     */
    public static boolean declaresXml(String firstLine) {
        if (firstLine == null) return false;
        String line = firstLine.startsWith("﻿") ? firstLine.substring(1) : firstLine;
        // <?xmlfoo is an instruction with an odd name.
        return line.startsWith("<?xml") && (line.length() == 5 || XmlNames.isSpace(line.charAt(5)) || line.startsWith("?>", 5));
    }

    /** What all readers of one document share, also those that read what an entity stands for. */
    private static final class Context {
        final XmlTag tag = new XmlTag();
        /** What the entities declared in the document stand for, with references to characters replaced. */
        final Map<String, String> entities = new HashMap<>();
        /** Entities that are declared, but in another file. */
        final Set<String> external = new HashSet<>();
        /** Those being read now, against an entity that stands for itself. */
        final List<String> reading = new ArrayList<>();
        int expanded;
        /** Whether the document has had its root element, and its DOCTYPE. */
        boolean root;
        boolean doctype;
        /** Per element, what its {@code <!ATTLIST>}s declare: name, type and default value (null for none), in threes. */
        final Map<String, List<String>> attlists = new HashMap<>();
        /** Where the last search for a character from a place found it: for each of " ' and >. */
        final int[] searchedFrom = {-1, -1, -1};
        final int[] found = new int[3];
        /** Per prefix, {@code ""} for the default one, the namespaces bound to it, the innermost last. */
        private final Map<String, List<String>> scopes = new HashMap<>();
        /** The prefixes in the order they were bound, to undo them. */
        private final List<String> boundPrefixes = new ArrayList<>();

        Context() {
            bind("xml", XmlTag.XML_NAMESPACE);
        }

        /** How many bindings there are; {@link #unbind} goes back to such a number. */
        int bound() {
            return boundPrefixes.size();
        }

        void bind(String prefix, String namespace) {
            List<String> scope = scopes.get(prefix);
            if (scope == null) {
                scope = new ArrayList<>();
                scopes.put(prefix, scope);
            }
            scope.add(namespace);
            boundPrefixes.add(prefix);
        }

        void unbind(int bound) {
            while (boundPrefixes.size() > bound) {
                List<String> scope = scopes.get(boundPrefixes.remove(boundPrefixes.size() - 1));
                scope.remove(scope.size() - 1);
            }
        }

        /** The namespace of a prefix, {@code ""} for the default one; null where there is none. */
        String namespace(String prefix) {
            List<String> scope = scopes.get(prefix);
            String namespace = scope == null || scope.isEmpty() ? null : scope.get(scope.size() - 1);
            return namespace == null || namespace.isEmpty() ? null : namespace;
        }

        boolean isBound(String prefix) {
            List<String> scope = scopes.get(prefix);
            return scope != null && !scope.isEmpty();
        }
    }

    /** One pass over a text: the document, or what an entity stands for. */
    private static final class Reader {

        private final String xml;
        private final int length;
        private final XmlHandler h;
        private final Context c;
        /** Where all that this reader finds is, when it reads what an entity stands for; else -1. */
        private final int fixedFrom;
        private final int fixedTo;
        int at;
        /** The elements open, and how many namespaces were bound before each. */
        private final List<String> open = new ArrayList<>();
        private final List<Integer> bound = new ArrayList<>();
        /** How often each name is open, so that an end tag finds out at once whether it closes anything. */
        private final Map<String, Integer> openCount = new HashMap<>();
        /** The names of the attributes of the tag being read, once it has many. */
        private final Set<String> attributeNames = new HashSet<>();
        private final StringBuilder text = new StringBuilder();
        private int textFrom;

        Reader(String xml, XmlHandler h, Context c, int fixedFrom, int fixedTo) {
            this.xml = xml;
            this.length = xml.length();
            this.h = h;
            this.c = c;
            this.fixedFrom = fixedFrom;
            this.fixedTo = fixedTo;
        }

        /** Where a place in this text is in the source. */
        private int from(int i) {
            return fixedFrom >= 0 ? fixedFrom : i;
        }

        private int to(int i) {
            return fixedFrom >= 0 ? fixedTo : i;
        }

        private void problem(int from, int to, String message) {
            h.problem(from(from), to(to), message);
        }

        private void raw(int from, int to, String why) {
            h.raw(from(from), to(to), xml.substring(from, to), why);
        }

        /** Up to where the characters are checked. */
        private int checked;

        /** A problem for each run of characters that XML does not allow, up to {@code to}; not in what an entity stands for. */
        private void checkCharacters(int to) {
            if (fixedFrom >= 0) return;
            while (checked < to) {
                int width = allowed(checked);
                if (width > 0) {
                    checked += width;
                    continue;
                }
                int start = checked;
                while (checked < length && allowed(checked) == 0) checked++;
                int first = xml.charAt(start);
                problem(start, checked, (checked - start == 1 ? "a character" : "characters") + " that XML does not allow, U+"
                        + Integer.toHexString(0x10000 | first).substring(1).toUpperCase());
            }
        }

        /** How many chars the character at {@code i} has, where XML allows it; else 0. */
        private int allowed(int i) {
            char ch = xml.charAt(i);
            if (ch >= 0x20 && ch < 0xd800 || ch == '\n' || ch == '\t' || ch == '\r' || ch >= 0xe000 && ch <= 0xfffd) return 1;
            if (ch >= 0xd800 && ch <= 0xdbff && i + 1 < length && xml.charAt(i + 1) >= 0xdc00 && xml.charAt(i + 1) <= 0xdfff) return 2;
            return 0;
        }

        void run() {
            textFrom = at;
            checked = at;
            while (at < length) {
                checkCharacters(at);
                char ch = xml.charAt(at);
                if (ch == '<' && startsMarkup()) {
                    flush();
                    markup();
                    textFrom = at;
                } else if (ch == '&') {
                    reference();
                } else if (ch == '\r') {
                    text.append('\n');
                    at += at + 1 < length && xml.charAt(at + 1) == '\n' ? 2 : 1;
                } else {
                    if (ch == '<') problem(at, at + 1, "a < that starts no tag: write &lt;");
                    int end = at + 1;
                    while (end < length && "<&\r".indexOf(xml.charAt(end)) < 0) end++;
                    text.append(xml, at, end);
                    at = end;
                }
            }
            flush();
            checkCharacters(length);
            for (int i = open.size() - 1; i >= 0; i--) {
                problem(length, length, "<" + open.get(i) + "> is not closed");
                close(length, length);
            }
        }

        private void flush() {
            if (fixedFrom < 0 && open.isEmpty() && !isSpace(text)) problem(textFrom, at, "text outside of the root element");
            if (at > textFrom || text.length() > 0) h.text(from(textFrom), to(at), text.toString());
            text.setLength(0);
            textFrom = at;
        }

        private static boolean isSpace(CharSequence s) {
            for (int i = 0; i < s.length(); i++) if (!XmlNames.isSpace(s.charAt(i))) return false;
            return true;
        }

        private boolean startsMarkup() {
            if (at + 1 >= length) return false;
            char next = xml.charAt(at + 1);
            return next == '!' || next == '?' || next == '/' || XmlNames.isNameStart(next);
        }

        private void markup() {
            if (xml.startsWith("<!--", at)) {
                int end = xml.indexOf("-->", at + 4);
                if (end < 0) {
                    raw(at, length, "a comment without -->");
                    at = length;
                    return;
                }
                String comment = xml.substring(at + 4, end);
                if (comment.contains("--")) problem(at, end + 3, "-- in a comment");
                h.comment(from(at), to(end + 3), lineEnds(comment));
                at = end + 3;
            } else if (xml.startsWith("<![CDATA[", at)) {
                int end = xml.indexOf("]]>", at + 9);
                if (end < 0) {
                    raw(at, length, "CDATA without ]]>");
                    at = length;
                    return;
                }
                h.cdata(from(at), to(end + 3), lineEnds(xml.substring(at + 9, end)));
                at = end + 3;
            } else if (xml.regionMatches(true, at, "<!DOCTYPE", 0, 9)) {
                doctype();
            } else if (xml.startsWith("<!", at)) {
                int end = xml.indexOf('>', at);
                raw(at, end < 0 ? length : end + 1, "a declaration that is only allowed in a DOCTYPE");
                at = end < 0 ? length : end + 1;
            } else if (xml.startsWith("<?", at)) {
                instruction();
            } else if (xml.startsWith("</", at)) {
                endTag();
            } else {
                startTag();
            }
        }

        // ---- Instructions and the declaration ----

        private void instruction() {
            int start = at;
            int end = xml.indexOf("?>", at + 2);
            if (end < 0) {
                raw(at, length, "an instruction without ?>");
                at = length;
                return;
            }
            int targetEnd = nameEnd(at + 2);
            String target = xml.substring(at + 2, targetEnd);
            at = end + 2;
            if (target.isEmpty() || targetEnd < end && !XmlNames.isSpace(xml.charAt(targetEnd))) {
                raw(start, at, "an instruction without a name");
                return;
            }
            String data = trimmed(xml.substring(targetEnd, end));
            if (target.equals("xml")) {
                if (start > 0 && !(start == 1 && xml.charAt(0) == '﻿') || fixedFrom >= 0) {
                    problem(start, at, "the declaration is only allowed at the very start");
                }
                String[] values = pseudoAttributes(data);
                h.declaration(from(start), to(at), values[0], values[1], values[2]);
            } else {
                if (target.equalsIgnoreCase("xml")) problem(start, at, "names that start with xml are reserved");
                h.instruction(from(start), to(at), target, lineEnds(data));
            }
        }

        /** version, encoding and standalone of a declaration, as far as they can be read. */
        private static String[] pseudoAttributes(String data) {
            String[] out = new String[3];
            int i = 0;
            while (i < data.length()) {
                while (i < data.length() && XmlNames.isSpace(data.charAt(i))) i++;
                int nameFrom = i;
                while (i < data.length() && XmlNames.isName(data.charAt(i))) i++;
                String name = data.substring(nameFrom, i);
                while (i < data.length() && XmlNames.isSpace(data.charAt(i))) i++;
                if (name.isEmpty() || i >= data.length() || data.charAt(i) != '=') return out;
                i++;
                while (i < data.length() && XmlNames.isSpace(data.charAt(i))) i++;
                if (i >= data.length()) return out;
                char quote = data.charAt(i);
                int end = quote == '"' || quote == '\'' ? data.indexOf(quote, i + 1) : -1;
                if (end < 0) return out;
                String value = data.substring(i + 1, end);
                i = end + 1;
                int slot = name.equals("version") ? 0 : name.equals("encoding") ? 1 : name.equals("standalone") ? 2 : -1;
                if (slot >= 0) out[slot] = value;
            }
            return out;
        }

        // ---- DOCTYPE and its entities ----

        private void doctype() {
            int start = at;
            if (!xml.startsWith("<!DOCTYPE", at)) problem(at, at + 9, "DOCTYPE is written in capitals");
            int i = skipSpace(at + 9);
            int nameEnd = nameEnd(i);
            String name = xml.substring(i, nameEnd);
            i = skipSpace(nameEnd);
            String publicId = null;
            String systemId = null;
            if (xml.startsWith("PUBLIC", i)) {
                int[] q = quoted(skipSpace(i + 6));
                if (q != null) {
                    publicId = xml.substring(q[0] + 1, q[1]);
                    i = skipSpace(q[1] + 1);
                    int[] s = quoted(i);
                    if (s != null) {
                        systemId = xml.substring(s[0] + 1, s[1]);
                        i = skipSpace(s[1] + 1);
                    }
                }
            } else if (xml.startsWith("SYSTEM", i)) {
                int[] q = quoted(skipSpace(i + 6));
                if (q != null) {
                    systemId = xml.substring(q[0] + 1, q[1]);
                    i = skipSpace(q[1] + 1);
                }
            }
            String subset = null;
            // Only one, before the root element: what another one declares counts for nothing.
            boolean counts = !c.doctype && !c.root && fixedFrom < 0;
            if (!counts) problem(start, start + 9, c.root ? "a DOCTYPE after the root element" : "a second DOCTYPE");
            if (i < length && xml.charAt(i) == '[') {
                int end = subsetEnd(i + 1);
                if (end >= 0) {
                    subset = xml.substring(i + 1, end);
                    if (counts) declarations(i + 1, end);
                    i = skipSpace(end + 1);
                } else {
                    i = -1;
                }
            }
            if (i < 0 || i >= length || xml.charAt(i) != '>' || name.isEmpty()) {
                // What is left, up to a > that is not in brackets or quotes.
                int end = looseEnd(start + 9);
                at = end < 0 ? length : end + 1;
                raw(start, at, "a DOCTYPE that cannot be read");
                return;
            }
            at = i + 1;
            c.doctype = true;
            h.doctype(from(start), to(at), name, publicId, systemId, subset);
        }

        /** Where the quoted string at {@code i} is: its quotes. Null where there is none. */
        private int[] quoted(int i) {
            if (i >= length || xml.charAt(i) != '"' && xml.charAt(i) != '\'') return null;
            int end = xml.indexOf(xml.charAt(i), i + 1);
            return end < 0 ? null : new int[] {i, end};
        }

        /** The {@code ]} that ends the internal subset: not one in a comment, an instruction or quotes. */
        private int subsetEnd(int i) {
            while (i < length) {
                char ch = xml.charAt(i);
                if (xml.startsWith("<!--", i)) {
                    int end = xml.indexOf("-->", i + 4);
                    if (end < 0) return -1;
                    i = end + 3;
                } else if (xml.startsWith("<?", i)) {
                    int end = xml.indexOf("?>", i + 2);
                    if (end < 0) return -1;
                    i = end + 2;
                } else if (ch == '<') {
                    // A declaration: up to its >, quotes and all.
                    i++;
                    while (i < length && xml.charAt(i) != '>') {
                        char q = xml.charAt(i);
                        if (q == '"' || q == '\'') {
                            int end = xml.indexOf(q, i + 1);
                            if (end < 0) return -1;
                            i = end;
                        }
                        i++;
                    }
                    i++;
                } else if (ch == ']') {
                    return i;
                } else {
                    i++;
                }
            }
            return -1;
        }

        /** The > that ends a broken DOCTYPE at the latest. */
        private int looseEnd(int i) {
            int depth = 0;
            for (; i < length; i++) {
                char ch = xml.charAt(i);
                if (ch == '[') depth++;
                else if (ch == ']') depth = Math.max(0, depth - 1);
                else if (ch == '>' && depth == 0) return i;
            }
            return -1;
        }

        /** The entities declared between {@code from} and {@code to}; the rest of what is declared there is not read. */
        private void declarations(int from, int to) {
            int i = from;
            while (i < to) {
                if (xml.startsWith("<!--", i)) {
                    i = Math.max(i + 1, xml.indexOf("-->", i + 4) + 3);
                } else if (xml.startsWith("<?", i)) {
                    i = Math.max(i + 1, xml.indexOf("?>", i + 2) + 2);
                } else if (xml.startsWith("<!ENTITY", i)) {
                    i = entity(i, to);
                } else if (xml.charAt(i) == '<') {
                    if (xml.startsWith("<!ATTLIST", i)) attlist(i + 9, to);
                    while (i < to && xml.charAt(i) != '>') {
                        char q = xml.charAt(i);
                        if (q == '"' || q == '\'') i = Math.max(i, xml.indexOf(q, i + 1));
                        else if (q == '%' && i + 1 < to && XmlNames.isNameStart(xml.charAt(i + 1))) problem(i, i + 1, "parameter entities are not read");
                        i++;
                    }
                    i++;
                } else {
                    if (xml.charAt(i) == '%') problem(i, i + 1, "parameter entities are not read");
                    i++;
                }
            }
        }

        /** The attributes that an {@code <!ATTLIST>} declares, from just after its keyword; the first declaration counts. */
        private void attlist(int i, int to) {
            i = skipSpace(i);
            int nameEnd = nameEnd(i);
            if (nameEnd == i) return;
            String element = xml.substring(i, nameEnd);
            List<String> declared = c.attlists.get(element);
            if (declared == null) {
                declared = new ArrayList<>();
                c.attlists.put(element, declared);
            }
            i = skipSpace(nameEnd);
            while (i < to && xml.charAt(i) != '>') {
                nameEnd = nameEnd(i);
                if (nameEnd == i) return;
                String name = xml.substring(i, nameEnd);
                i = skipSpace(nameEnd);
                String type;
                if (i < to && xml.charAt(i) == '(') {
                    type = "ENUMERATION";
                } else {
                    int typeEnd = nameEnd(i);
                    if (typeEnd == i) return;
                    type = xml.substring(i, typeEnd);
                    i = skipSpace(typeEnd);
                }
                if (i < to && xml.charAt(i) == '(') {
                    int close = xml.indexOf(')', i);
                    if (close < 0 || close >= to) return;
                    i = skipSpace(close + 1);
                }
                String value = null;
                if (xml.startsWith("#REQUIRED", i) || xml.startsWith("#IMPLIED", i)) {
                    i = skipSpace(nameEnd(i + 1));
                } else {
                    if (xml.startsWith("#FIXED", i)) i = skipSpace(i + 6);
                    int[] q = quoted(i);
                    if (q == null || q[1] >= to) return;
                    value = expanded(xml.substring(q[0] + 1, q[1]), from(q[0]), to(q[1] + 1), true);
                    i = skipSpace(q[1] + 1);
                }
                boolean known = false;
                for (int d = 0; d < declared.size(); d += 3) known |= declared.get(d).equals(name);
                if (!known) {
                    declared.add(name);
                    declared.add(type);
                    declared.add(value);
                }
            }
        }

        /** An entity declaration at {@code i}; where it ends. */
        private int entity(int i, int to) {
            int start = i;
            i = skipSpace(i + 8);
            boolean parameter = i < to && xml.charAt(i) == '%';
            if (parameter) i = skipSpace(i + 1);
            int nameEnd = nameEnd(i);
            String name = xml.substring(i, nameEnd);
            i = skipSpace(nameEnd);
            int end = i;
            int[] q = quoted(i);
            if (q != null) {
                end = q[1] + 1;
                if (!parameter && !name.isEmpty() && !c.entities.containsKey(name) && !c.external.contains(name)) {
                    c.entities.put(name, characters(xml.substring(q[0] + 1, q[1])));
                }
            } else if (xml.startsWith("SYSTEM", i) || xml.startsWith("PUBLIC", i)) {
                if (!parameter && !name.isEmpty() && !c.entities.containsKey(name)) c.external.add(name);
            } else {
                problem(start, i, "an entity declaration that cannot be read");
            }
            while (end < to && xml.charAt(end) != '>') {
                char ch = xml.charAt(end);
                if (ch == '"' || ch == '\'') end = Math.max(end, xml.indexOf(ch, end + 1));
                end++;
            }
            return end + 1;
        }

        /** The value of an entity: references to characters are replaced when it is declared, others when it is used. */
        private static String characters(String value) {
            if (value.indexOf("&#") < 0) return value;
            StringBuilder out = new StringBuilder();
            int i = 0;
            while (i < value.length()) {
                int end = value.startsWith("&#", i) ? value.indexOf(';', i) : -1;
                int code = end < 0 ? -1 : codePoint(value.substring(i + 2, end));
                if (code < 0) {
                    out.append(value.charAt(i++));
                } else {
                    XmlNames.append(out, code);
                    i = end + 1;
                }
            }
            return out.toString();
        }

        // ---- References ----

        /** Just after a reference at {@code i}: {@code &name;} or {@code &#...;}; -1 where there is none. */
        private static int referenceEnd(String s, int i) {
            int j = i + 1;
            if (j < s.length() && s.charAt(j) == '#') {
                j++;
                boolean hex = j < s.length() && s.charAt(j) == 'x';
                if (hex) j++;
                int digits = j;
                while (j < s.length() && j - digits < 8
                        && (s.charAt(j) >= '0' && s.charAt(j) <= '9' || hex && "abcdefABCDEF".indexOf(s.charAt(j)) >= 0)) j++;
                return j > digits && j < s.length() && s.charAt(j) == ';' ? j + 1 : -1;
            }
            if (j >= s.length() || !XmlNames.isNameStart(s.charAt(j))) return -1;
            while (j < s.length() && XmlNames.isName(s.charAt(j))) j++;
            return j < s.length() && s.charAt(j) == ';' ? j + 1 : -1;
        }

        /** The character of {@code #65} or {@code #x41}, or -1 where it is none that XML allows. */
        private static int codePoint(String number) {
            boolean hex = number.startsWith("x");
            String digits = hex ? number.substring(1) : number;
            if (digits.isEmpty() || digits.length() > 7) return -1;
            int value = 0;
            for (int i = 0; i < digits.length(); i++) {
                int d = Character.digit(digits.charAt(i), hex ? 16 : 10);
                if (d < 0) return -1;
                value = value * (hex ? 16 : 10) + d;
            }
            return XmlNames.isChar(value) ? value : -1;
        }

        private static String predefined(String name) {
            switch (name) {
                case "lt": return "<";
                case "gt": return ">";
                case "amp": return "&";
                case "quot": return "\"";
                case "apos": return "'";
                default: return null;
            }
        }

        /** A reference in text, at {@code at}. */
        private void reference() {
            int end = referenceEnd(xml, at);
            if (end < 0) {
                problem(at, at + 1, "& that starts no reference: write &amp;");
                text.append('&');
                at++;
                return;
            }
            String name = xml.substring(at + 1, end - 1);
            String replacement = replacement(name, at, end, false);
            if (replacement == null) {
                text.append(xml, at, end);
            } else if (name.startsWith("#") || predefined(name) != null || replacement.indexOf('<') < 0) {
                text.append(replacement);
            } else {
                // Elements in an entity are read where it is used.
                int from = at;
                flush();
                c.reading.add(name);
                c.expanded += replacement.length();
                Reader inner = new Reader(replacement, h, c, from(from), to(end));
                inner.run();
                c.reading.remove(c.reading.size() - 1);
                at = end;
                textFrom = at;
                return;
            }
            at = end;
        }

        /**
         * What a reference stands for, or null where it is to stay as written; also says why. What an entity stands for
         * is given with its references replaced, but for one whose text has elements: then those are read when it is.
         *
         * @param attribute whether it is in the value of an attribute, where line ends and tabs are spaces
         */
        private String replacement(String name, int from, int to, boolean attribute) {
            if (name.startsWith("#")) {
                int code = codePoint(name.substring(1));
                if (code < 0) {
                    problem(from, to, "&" + name + "; is no character of XML");
                    return null;
                }
                StringBuilder out = new StringBuilder();
                XmlNames.append(out, code);
                return out.toString();
            }
            String known = predefined(name);
            if (known != null) return known;
            String value = c.entities.get(name);
            if (value == null) {
                problem(from, to, c.external.contains(name) ? "&" + name + "; is in a file of its own, which is not read" : "&" + name + "; is not declared");
                return null;
            }
            if (c.reading.contains(name) || c.reading.size() >= DEEPEST || c.expanded + value.length() > MOST_EXPANDED) {
                problem(from, to, "&" + name + "; is not read: it stands for itself, or for too much");
                return null;
            }
            if (!attribute && value.indexOf('<') >= 0) return value;
            c.reading.add(name);
            c.expanded += value.length();
            String out = expanded(value, from, to, attribute);
            c.reading.remove(c.reading.size() - 1);
            return out;
        }

        /** Text, or the value of an attribute, with its references replaced; problems are at {@code from} to {@code to}. */
        private String expanded(String value, int from, int to, boolean attribute) {
            if (value.indexOf('&') < 0 && (!attribute || !hasSpace(value))) return value;
            StringBuilder out = new StringBuilder();
            int i = 0;
            while (i < value.length()) {
                char ch = value.charAt(i);
                int end = ch == '&' ? referenceEnd(value, i) : -1;
                if (end > 0) {
                    String name = value.substring(i + 1, end - 1);
                    String replacement = replacement(name, from, to, attribute);
                    if (replacement == null) out.append(value, i, end);
                    else if (attribute && !name.startsWith("#") && predefined(name) == null && replacement.indexOf('<') >= 0) problem(from, to, "a < in the value of an attribute");
                    if (replacement != null) out.append(replacement);
                    i = end;
                } else {
                    if (ch == '&') problem(from, to, "& that starts no reference: write &amp;");
                    // A line end of two characters is one space.
                    if (!(attribute && ch == '\r' && i + 1 < value.length() && value.charAt(i + 1) == '\n')) {
                        out.append(attribute && (ch == '\n' || ch == '\t' || ch == '\r') ? ' ' : ch);
                    }
                    i++;
                }
            }
            return out.toString();
        }

        private static boolean hasSpace(String s) {
            return s.indexOf('\n') >= 0 || s.indexOf('\t') >= 0 || s.indexOf('\r') >= 0;
        }

        // ---- Tags ----

        private void startTag() {
            int start = at;
            int nameEnd = nameEnd(at + 1);
            XmlTag tag = c.tag;
            tag.clear(start, xml.substring(at + 1, nameEnd));
            int i = nameEnd;
            while (true) {
                int before = i;
                i = skipSpace(i);
                if (i >= length) {
                    broken(start);
                    return;
                }
                char ch = xml.charAt(i);
                if (ch == '>' || ch == '/' && xml.startsWith("/>", i)) {
                    tag.empty = ch == '/';
                    at = i + (tag.empty ? 2 : 1);
                    break;
                }
                if (i == before) problem(i, i + 1, "attributes need a space between them");
                i = attribute(i);
                if (i < 0) {
                    broken(start);
                    return;
                }
            }
            tag.to = at;
            tag.specified = tag.count;
            defaults(tag, at - (tag.empty ? 2 : 1));
            if (fixedFrom >= 0) {
                tag.from = fixedFrom;
                tag.to = fixedTo;
                // Those that the DOCTYPE gives keep no width.
                for (int k = 0; k < 3 * tag.count; k++) tag.places[k] = k % 3 == 0 && k < 3 * tag.specified ? fixedFrom : fixedTo;
            }
            int before = c.bound();
            if (fixedFrom < 0 && open.isEmpty()) {
                if (c.root) problem(start, at, "a second root element");
                c.root = true;
            }
            namespaces(tag, start);
            h.startElement(tag);
            if (tag.empty) {
                h.endElement(to(at), to(at), tag.name);
                c.unbind(before);
            } else {
                open.add(tag.name);
                bound.add(before);
                Integer count = openCount.get(tag.name);
                openCount.put(tag.name, count == null ? 1 : count + 1);
            }
        }

        /**
         * The next {@code ch}, one of " ' and >, from {@code from}, or -1. Remembers what it found, so that many broken
         * tags in a row do not each search to the end of the file.
         */
        private int next(char ch, int from) {
            if (c != null && fixedFrom < 0) {
                int k = ch == '"' ? 0 : ch == '\'' ? 1 : 2;
                if (c.searchedFrom[k] >= 0 && c.searchedFrom[k] <= from && (c.found[k] < 0 || from <= c.found[k])) return c.found[k];
                c.searchedFrom[k] = from;
                c.found[k] = xml.indexOf(ch, from);
                return c.found[k];
            }
            return xml.indexOf(ch, from);
        }

        /** A tag that does not end: raw up to the next {@code >}, or to the end. */
        private void broken(int start) {
            int end = next('>', start);
            at = end < 0 ? length : end + 1;
            raw(start, at, "a tag that does not end");
        }

        /** The attribute at {@code i}; where it ends, or -1 where it cannot be read. */
        private int attribute(int i) {
            int nameEnd = nameEnd(i);
            if (nameEnd == i) return -1;
            String name = xml.substring(i, nameEnd);
            XmlTag tag = c.tag;
            if (tag.count < 16) {
                for (int k = 0; k < tag.count; k++) {
                    if (tag.names[k].equals(name)) problem(i, nameEnd, name + " is there twice");
                }
            } else {
                // Many attributes: a set, so that a tag of thousands takes no longer than thousands of tags.
                if (tag.count == 16) {
                    attributeNames.clear();
                    for (int k = 0; k < 16; k++) attributeNames.add(tag.names[k]);
                }
                if (!attributeNames.add(name)) problem(i, nameEnd, name + " is there twice");
            }
            int j = skipSpace(nameEnd);
            if (j >= length || xml.charAt(j) != '=') {
                problem(i, nameEnd, name + " has no value");
                tag.add(name, "", i, nameEnd, nameEnd);
                return nameEnd;
            }
            j = skipSpace(j + 1);
            if (j >= length) return -1;
            char quote = xml.charAt(j);
            int valueFrom = j;
            int valueEnd;
            int to;
            if (quote == '"' || quote == '\'') {
                valueEnd = next(quote, j + 1);
                if (valueEnd < 0) return -1;
                j++;
                to = valueEnd + 1;
                for (int lt = j; lt < valueEnd; lt++) {
                    if (xml.charAt(lt) == '<') {
                        problem(lt, lt + 1, "a < in the value of an attribute: write &lt;");
                        break;
                    }
                }
            } else {
                valueEnd = j;
                while (valueEnd < length && !XmlNames.isSpace(xml.charAt(valueEnd)) && xml.charAt(valueEnd) != '>'
                        && !xml.startsWith("/>", valueEnd)) valueEnd++;
                if (valueEnd == j) return -1;
                problem(j, valueEnd, "a value without quotes");
                to = valueEnd;
            }
            tag.add(name, expanded(xml.substring(j, valueEnd), from(i), to(to), true), i, valueFrom, to);
            return to;
        }

        /** Adds the defaults that {@code <!ATTLIST>} declares, and normalizes the values whose type is not CDATA. */
        private void defaults(XmlTag tag, int end) {
            List<String> declared = c.attlists.get(tag.name);
            if (declared == null) return;
            for (int d = 0; d < declared.size(); d += 3) {
                String name = declared.get(d);
                boolean cdata = declared.get(d + 1).equals("CDATA");
                int k = 0;
                while (k < tag.specified && !tag.names[k].equals(name)) k++;
                if (k < tag.specified) {
                    if (!cdata) tag.values[k] = collapsed(tag.values[k]);
                } else if (declared.get(d + 2) != null) {
                    tag.add(name, cdata ? declared.get(d + 2) : collapsed(declared.get(d + 2)), end, end, end);
                }
            }
        }

        /** Without spaces at either end, and one space for those within. */
        private String collapsed(String value) {
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < value.length(); i++) {
                char ch = value.charAt(i);
                if (ch != ' ') out.append(ch);
                else if (out.length() > 0 && out.charAt(out.length() - 1) != ' ') out.append(' ');
            }
            if (out.length() > 0 && out.charAt(out.length() - 1) == ' ') out.setLength(out.length() - 1);
            return out.toString();
        }

        /** Binds what the tag declares, and finds the namespaces of its name and of its attributes. */
        private void namespaces(XmlTag tag, int start) {
            for (int k = 0; k < tag.count; k++) {
                String name = tag.names[k];
                if (name.equals("xmlns")) {
                    c.bind("", tag.values[k]);
                } else if (name.startsWith("xmlns:")) {
                    if (tag.values[k].isEmpty()) problem(tag.places[3 * k], tag.places[3 * k + 2], name + " may not be empty");
                    else c.bind(name.substring(6), tag.values[k]);
                }
            }
            notQualified(tag.name, start + 1);
            for (int k = 0; k < tag.specified; k++) notQualified(tag.names[k], tag.places[3 * k]);
            String prefix = XmlNames.prefix(tag.name);
            tag.namespace = c.namespace(prefix == null ? "" : prefix);
            if (prefix != null && !c.isBound(prefix)) problem(start, start + 1 + tag.name.length(), "the prefix " + prefix + " is not declared");
            for (int k = 0; k < tag.count; k++) {
                String name = tag.names[k];
                String p = XmlNames.prefix(name);
                if (name.equals("xmlns") || "xmlns".equals(p)) {
                    tag.namespaces[k] = XmlTag.XMLNS_NAMESPACE;
                } else if (p != null) {
                    tag.namespaces[k] = c.namespace(p);
                    if (!c.isBound(p)) problem(tag.places[3 * k], tag.places[3 * k] + name.length(), "the prefix " + p + " is not declared");
                }
            }
        }

        /** A problem where a name has more than one colon, or one at either end. */
        private void notQualified(String name, int at) {
            int colon = name.indexOf(':');
            if (colon < 0) return;
            if (colon == 0 || colon == name.length() - 1 || name.indexOf(':', colon + 1) >= 0) {
                problem(at, at + name.length(), name + " is no name in namespaces: one colon at most, and not at its ends");
            }
        }

        private void endTag() {
            int start = at;
            int nameEnd = nameEnd(at + 2);
            String name = xml.substring(at + 2, nameEnd);
            int i = skipSpace(nameEnd);
            int end;
            if (i < length && xml.charAt(i) == '>') {
                end = i + 1;
            } else {
                // Up to the next < at most, so that many broken end tags take no longer than one.
                int gt = i;
                while (gt < length && xml.charAt(gt) != '>' && xml.charAt(gt) != '<') gt++;
                if (name.isEmpty() || gt >= length || xml.charAt(gt) == '<') {
                    at = gt;
                    raw(start, at, "an end tag that cannot be read");
                    return;
                }
                problem(i, gt, "an end tag has nothing but its name");
                end = gt + 1;
            }
            at = end;
            int k = openCount.containsKey(name) ? open.lastIndexOf(name) : -1;
            if (k < 0) {
                raw(start, end, "</" + name + "> closes no element that is open");
                return;
            }
            for (int j = open.size() - 1; j > k; j--) {
                problem(start, start, "<" + open.get(j) + "> is not closed");
                close(start, start);
            }
            close(start, end);
        }

        private void close(int from, int to) {
            int last = open.size() - 1;
            String name = open.remove(last);
            c.unbind(bound.remove(last));
            int count = openCount.get(name);
            if (count == 1) openCount.remove(name);
            else openCount.put(name, count - 1);
            h.endElement(from(from), to(to), name);
        }

        // ---- Small things ----

        private int skipSpace(int i) {
            while (i < length && XmlNames.isSpace(xml.charAt(i))) i++;
            return i;
        }

        private int nameEnd(int from) {
            if (from >= length || !XmlNames.isNameStart(xml.charAt(from))) return from;
            int end = from + 1;
            while (end < length && XmlNames.isName(xml.charAt(end))) end++;
            return end;
        }

        private static String trimmed(String s) {
            int from = 0;
            int to = s.length();
            while (from < to && XmlNames.isSpace(s.charAt(from))) from++;
            while (to > from && XmlNames.isSpace(s.charAt(to - 1))) to--;
            return s.substring(from, to);
        }

        /** Line ends as {@code \n}, as XML has them. */
        private static String lineEnds(String s) {
            if (s.indexOf('\r') < 0) return s;
            StringBuilder out = new StringBuilder(s.length());
            for (int i = 0; i < s.length(); i++) {
                char ch = s.charAt(i);
                if (ch != '\r') out.append(ch);
                else if (i + 1 >= s.length() || s.charAt(i + 1) != '\n') out.append('\n');
            }
            return out.toString();
        }
    }
}
