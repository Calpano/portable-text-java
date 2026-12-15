package com.calpano.portabletext;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Text within a block, all of it marked alike.
 *
 * @param marks names of decorators, and keys of the block's mark definitions; {@code null} when not given
 * @param more further fields
 */
public record Span(String key, String text, List<String> marks, Map<String, Object> more) implements Node {

    public static final String TYPE = "span";

    public Span {
        text = text == null ? "" : text;
        marks = marks == null ? null : List.copyOf(marks);
        more = Json.copy(more);
    }

    public Span(String key, String text, List<String> marks) {
        this(key, text, marks, Map.of());
    }

    public static Span of(String text, String... marks) {
        return new Span(null, text, List.of(marks));
    }

    @Override
    public String type() {
        return TYPE;
    }

    /** The marks, of which there may be none. */
    public List<String> marksOrNone() {
        return marks == null ? List.of() : marks;
    }

    @Override
    public Span withKey(String replacement) {
        return new Span(replacement, text, marks, more);
    }

    public Span withText(String replacement) {
        return new Span(key, replacement, marks, more);
    }

    public Span withMarks(List<String> replacement) {
        return new Span(key, text, replacement, more);
    }

    static Span read(Map<String, ?> json) {
        Map<String, Object> more = new LinkedHashMap<>(json);
        List.of("_type", "_key", "text", "marks").forEach(more::remove);
        @SuppressWarnings("unchecked")
        List<String> marks = (List<String>) json.get("marks");
        return new Span((String) json.get("_key"), (String) json.get("text"), marks, more);
    }

    @Override
    public Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("_type", TYPE);
        if (key != null) {
            json.put("_key", key);
        }
        json.put("text", text);
        if (marks != null) {
            json.put("marks", marks);
        }
        json.putAll(more);
        return json;
    }
}
