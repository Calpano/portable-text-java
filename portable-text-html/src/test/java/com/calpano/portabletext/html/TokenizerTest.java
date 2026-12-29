package com.calpano.portabletext.html;

import com.calpano.portabletext.Json;
import com.calpano.portabletext.html.Token.Kind;
import com.calpano.portabletext.html.Tokenizer.Mode;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.google.common.truth.Truth.assertThat;

/** The tests of html5lib, without the errors they expect, and without what a doctype says. An instruction is a comment here. */
class TokenizerTest {

    private static final Map<String, Mode> MODES = Map.of("Data state", Mode.DATA, "PLAINTEXT state", Mode.PLAINTEXT,
            "RCDATA state", Mode.RCDATA, "RAWTEXT state", Mode.RAWTEXT, "Script data state", Mode.SCRIPT, "CDATA section state", Mode.CDATA);

    @Test
    void html5lib() throws Exception {
        int count = 0;
        List<String> wrong = new ArrayList<>();
        List<Path> files;
        try (var all = Files.list(Path.of("src/test/resources/html5lib"))) {
            files = all.filter(it -> it.toString().endsWith(".test")).sorted().toList();
        }
        for (Path file : files) {
            Map<?, ?> json = (Map<?, ?>) Json.parse(Files.readString(file));
            for (Object it : (List<?>) json.get("tests")) {
                Map<?, ?> test = (Map<?, ?>) it;
                boolean escaped = Boolean.TRUE.equals(test.get("doubleEscaped"));
                String input = text(test.get("input"), escaped);
                List<?> states = test.get("initialStates") instanceof List<?> list ? list : List.of("Data state");
                for (Object state : states) {
                    count++;
                    String until = test.get("lastStartTag") instanceof String s ? s : "none";
                    String ours = String.join("\n", tokens(new Tokenizer(input, true).in(MODES.get(state), until)));
                    String theirs = String.join("\n", expected((List<?>) test.get("output"), escaped));
                    if (!ours.equals(theirs)) {
                        wrong.add(file.getFileName() + " " + state + ": " + test.get("description") + "\n  in: " + input
                                + "\n  is: " + ours + "\n  should be: " + theirs);
                    }
                }
            }
        }
        assertThat(count).isGreaterThan(6000);
        assertThat(wrong).isEmpty();
    }

    private static String text(Object value, boolean escaped) {
        return escaped ? (String) Json.parse("\"" + ((String) value).replace("\"", "\\\"") + "\"") : (String) value;
    }

    private static List<String> tokens(Tokenizer tokenizer) {
        List<String> out = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        for (Token t = tokenizer.next(); t != null; t = tokenizer.next()) {
            if (t.kind() == Kind.TEXT) {
                text.append(t.text());
                continue;
            }
            flush(text, out);
            out.add(switch (t.kind()) {
                case START -> "<" + t.name() + " " + new java.util.TreeMap<>(t.attributes()) + (t.selfClosing() ? "/" : "") + ">";
                case END -> "</" + t.name() + ">";
                case COMMENT -> "<!--" + t.text() + "-->";
                default -> "<!DOCTYPE>";
            });
        }
        flush(text, out);
        return out;
    }

    private static List<String> expected(List<?> output, boolean escaped) {
        List<String> out = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        for (Object it : output) {
            List<?> token = (List<?>) it;
            if (token.get(0).equals("Character")) {
                text.append(text(token.get(1), escaped));
                continue;
            }
            flush(text, out);
            out.add(switch ((String) token.get(0)) {
                case "StartTag" -> {
                    Map<String, String> attributes = new java.util.TreeMap<>();
                    ((Map<?, ?>) token.get(2)).forEach((k, v) -> attributes.put(text(k, escaped), text(v, escaped)));
                    yield "<" + text(token.get(1), escaped) + " " + attributes + (token.size() > 3 ? "/" : "") + ">";
                }
                case "EndTag" -> "</" + text(token.get(1), escaped) + ">";
                case "Comment" -> "<!--" + text(token.get(1), escaped) + "-->";
                case "ProcessingInstruction" -> "<!--?" + token.get(1) + (token.get(2).equals("") ? "" : " " + token.get(2)) + "-->";
                default -> "<!DOCTYPE>";
            });
        }
        flush(text, out);
        return out;
    }

    private static void flush(StringBuilder text, List<String> out) {
        if (text.length() > 0) out.add("text " + text);
        text.setLength(0);
    }
}
