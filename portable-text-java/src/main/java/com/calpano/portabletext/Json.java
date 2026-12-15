package com.calpano.portabletext;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Reads and writes JSON, as maps, lists, strings, {@code Long}, {@code BigDecimal}, {@code Boolean} and {@code null}. */
public final class Json {

    private static final int DEEPEST = 500;

    private final String text;
    private int at;
    private int depth;

    private Json(String text) {
        this.text = text;
    }

    /** @throws IllegalArgumentException when the text is not JSON */
    public static Object parse(String text) {
        Json json = new Json(text);
        Object value = json.value();
        json.space();
        if (json.at < text.length()) {
            throw json.error("there is something after the value");
        }
        return value;
    }

    public static String write(Object value) {
        StringBuilder out = new StringBuilder();
        write(value, out, null, "");
        return out.toString();
    }

    /** With line ends, and two spaces per level. */
    public static String writePretty(Object value) {
        StringBuilder out = new StringBuilder();
        write(value, out, "  ", "\n");
        return out.toString();
    }

    // ------------------------------------------------------------------ values

    /** A copy that nobody changes, with the types that {@link #parse} gives, and nodes as JSON. */
    static Map<String, Object> copy(Map<String, ?> map) {
        if (map == null || map.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> copy = new LinkedHashMap<>();
        map.forEach((name, value) -> copy.put(name, copyOf(value)));
        return Collections.unmodifiableMap(copy);
    }

    private static Object copyOf(Object value) {
        return switch (value) {
            case null -> null;
            case String it -> it;
            case Boolean it -> it;
            case Long it -> it;
            case Byte it -> it.longValue();
            case Short it -> it.longValue();
            case Integer it -> it.longValue();
            case BigInteger it -> number(new BigDecimal(it));
            case BigDecimal it -> number(it);
            case Number it -> number(new BigDecimal(it.toString()));
            case Node it -> copy(it.toJson());
            case Map<?, ?> it -> copy(object(it));
            case Iterable<?> it -> {
                List<Object> list = new ArrayList<>();
                it.forEach(item -> list.add(copyOf(item)));
                yield Collections.unmodifiableList(list);
            }
            default -> throw new IllegalArgumentException("not JSON: " + value.getClass().getName());
        };
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> object(Object map) {
        return (Map<String, Object>) map;
    }

    private static Object number(BigDecimal value) {
        BigDecimal plain = value.signum() == 0 ? BigDecimal.ZERO : value.stripTrailingZeros();
        if (plain.scale() <= 0 && plain.precision() - plain.scale() < 19) {
            return plain.longValueExact();
        }
        return plain.scale() < 0 && plain.scale() > -400 ? plain.setScale(0) : plain;
    }

    // ------------------------------------------------------------------ writing

    private static void write(Object value, StringBuilder out, String indent, String line) {
        switch (value) {
            case null -> out.append("null");
            case String it -> quote(it, out);
            case BigDecimal it -> out.append(it);
            case Number it -> out.append(it);
            case Boolean it -> out.append(it);
            case Node it -> write(it.toJson(), out, indent, line);
            case Map<?, ?> it -> {
                if (it.isEmpty()) {
                    out.append("{}");
                    return;
                }
                String inner = indent == null ? "" : line + indent;
                char separator = '{';
                for (Map.Entry<?, ?> entry : it.entrySet()) {
                    out.append(separator).append(inner);
                    quote(entry.getKey().toString(), out);
                    out.append(indent == null ? ":" : ": ");
                    write(entry.getValue(), out, indent, inner);
                    separator = ',';
                }
                out.append(line).append('}');
            }
            case Iterable<?> it -> {
                if (!it.iterator().hasNext()) {
                    out.append("[]");
                    return;
                }
                String inner = indent == null ? "" : line + indent;
                char separator = '[';
                for (Object item : it) {
                    out.append(separator).append(inner);
                    write(item, out, indent, inner);
                    separator = ',';
                }
                out.append(line).append(']');
            }
            default -> throw new IllegalArgumentException("not JSON: " + value.getClass().getName());
        }
    }

    private static void quote(String value, StringBuilder out) {
        out.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                default -> {
                    boolean lone = Character.isHighSurrogate(c)
                                    && (i + 1 == value.length() || !Character.isLowSurrogate(value.charAt(i + 1)))
                            || Character.isLowSurrogate(c) && (i == 0 || !Character.isHighSurrogate(value.charAt(i - 1)));
                    if (c < 0x20 || c >= 0x7f && c < 0xa0 || c == 0x2028 || c == 0x2029 || lone) {
                        String hex = Integer.toHexString(c);
                        out.append("\\u").append("0000", 0, 4 - hex.length()).append(hex);
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
    }

    // ------------------------------------------------------------------ reading

    private Object value() {
        space();
        if (at == text.length()) {
            throw error("a value is missing");
        }
        if (++depth > DEEPEST) {
            throw error("nested too deep");
        }
        Object value = switch (text.charAt(at)) {
            case '{' -> map();
            case '[' -> list();
            case '"' -> string();
            case 't' -> word("true", true);
            case 'f' -> word("false", false);
            case 'n' -> word("null", null);
            default -> number();
        };
        depth--;
        return value;
    }

    private Map<String, Object> map() {
        Map<String, Object> map = new LinkedHashMap<>();
        at++;
        space();
        if (skip('}')) {
            return map;
        }
        do {
            space();
            if (at == text.length() || text.charAt(at) != '"') {
                throw error("a name is missing");
            }
            String name = string();
            space();
            if (!skip(':')) {
                throw error("a colon is missing");
            }
            map.put(name, value());
            space();
        } while (skip(','));
        if (!skip('}')) {
            throw error("the object does not end");
        }
        return map;
    }

    private List<Object> list() {
        List<Object> list = new ArrayList<>();
        at++;
        space();
        if (skip(']')) {
            return list;
        }
        do {
            list.add(value());
            space();
        } while (skip(','));
        if (!skip(']')) {
            throw error("the array does not end");
        }
        return list;
    }

    private String string() {
        StringBuilder out = new StringBuilder();
        at++;
        while (at < text.length()) {
            char c = text.charAt(at++);
            if (c == '"') {
                return out.toString();
            }
            if (c < 0x20) {
                throw error("a control character is not escaped");
            }
            if (c != '\\') {
                out.append(c);
                continue;
            }
            if (at == text.length()) {
                break;
            }
            char escaped = text.charAt(at++);
            switch (escaped) {
                case '"', '\\', '/' -> out.append(escaped);
                case 'n' -> out.append('\n');
                case 'r' -> out.append('\r');
                case 't' -> out.append('\t');
                case 'b' -> out.append('\b');
                case 'f' -> out.append('\f');
                case 'u' -> {
                    if (at + 4 > text.length() || !text.substring(at, at + 4).matches("[0-9a-fA-F]{4}")) {
                        throw error("four hex digits are missing");
                    }
                    out.append((char) Integer.parseInt(text.substring(at, at + 4), 16));
                    at += 4;
                }
                default -> throw error("no such escape");
            }
        }
        throw error("the string does not end");
    }

    private Object word(String word, Object value) {
        if (!text.startsWith(word, at)) {
            throw error("no such value");
        }
        at += word.length();
        return value;
    }

    private Object number() {
        int start = at;
        while (at < text.length() && "+-.eE0123456789".indexOf(text.charAt(at)) >= 0) {
            at++;
        }
        String digits = text.substring(start, at);
        if (!digits.matches("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]{1,4})?")) {
            throw error("no such value");
        }
        return number(new BigDecimal(digits));
    }

    private void space() {
        while (at < text.length() && " \t\r\n".indexOf(text.charAt(at)) >= 0) {
            at++;
        }
    }

    private boolean skip(char c) {
        boolean there = at < text.length() && text.charAt(at) == c;
        at += there ? 1 : 0;
        return there;
    }

    private IllegalArgumentException error(String what) {
        return new IllegalArgumentException("JSON, character " + at + ": " + what);
    }
}
