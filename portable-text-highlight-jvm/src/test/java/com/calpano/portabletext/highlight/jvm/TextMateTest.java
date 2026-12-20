package com.calpano.portabletext.highlight.jvm;

import com.calpano.portabletext.highlight.Highlighter;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import org.eclipse.tm4e.core.internal.oniguruma.OnigScanner;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

class TextMateTest {

    private static final Path RESOURCES = Path.of("src/main/resources/com/calpano/portabletext/highlight/jvm");

    @Test
    @DisplayName("the regex engine takes every pattern of every grammar")
    void patterns() throws IOException {
        Map<String, String> bad = new TreeMap<>();
        int[] count = {0};
        try (var files = Files.list(RESOURCES.resolve("grammars"))) {
            for (Path file : files.toList()) {
                check(JsonParser.parseString(Files.readString(file)), file.getFileName().toString(), bad, count);
            }
        }
        assertThat(bad).isEmpty();
        assertThat(count[0]).isGreaterThan(5000);
    }

    private static void check(JsonElement node, String file, Map<String, String> bad, int[] count) {
        if (node.isJsonArray()) node.getAsJsonArray().forEach(child -> check(child, file, bad, count));
        if (!node.isJsonObject()) return;
        node.getAsJsonObject().asMap().forEach((name, value) -> {
            boolean end = name.equals("end") || name.equals("while");
            if (value.isJsonPrimitive() && (end || name.matches("match|begin"))) {
                count[0]++;
                // Here the end may refer to what the begin has found.
                String pattern = value.getAsString();
                try {
                    new OnigScanner(List.of(end ? pattern.replaceAll("\\\\\\d+", "x") : pattern));
                } catch (RuntimeException e) {
                    bad.put(file, pattern + ": " + e);
                }
            }
            if (name.toLowerCase().endsWith("captures") && !value.isJsonObject()) bad.put(file, name + ": " + value);
            check(value, file, bad, count);
        });
    }

    @Test
    @DisplayName("every language takes any text and gives it back")
    void everyLanguage() throws IOException {
        TextMate textMate = new TextMate();
        String source = "<?php x = \"a ${b}\"; // c\n/* d */ <e f='g'>{{h}} # i</e>\n\n$ ls | grep -v \"\\n\" 'ü😀'\n"
                + "GET / HTTP/1.1\nfunc f(x: Int) -> {\n  key: [1, 2.5, 0xff, null, true]\n}\n# *a* `b`\n";
        for (String language : Files.readString(RESOURCES.resolve("languages.tsv")).lines()
                .flatMap(line -> Pattern.compile(" ").splitAsStream(line.split("\t")[2])).toList()) {
            List<List<Highlighter.Token>> tokens = textMate.tokens(source, language);
            assertWithMessage(language).that(tokens.stream()
                            .map(line -> line.stream().map(Highlighter.Token::text).collect(Collectors.joining()))
                            .collect(Collectors.joining("\n")))
                    .isEqualTo(source);
            boolean colours = tokens.stream().flatMap(List::stream).anyMatch(token -> token.kind() != null);
            assertWithMessage(language + " has tokens").that(colours || language.matches("cpp_embedded_latex|source\\..*|git-.*|jsonl|diff|patch|.*regex.*")).isTrue();
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '~', value = {
        "java | int x = 1; // c | kt:int o:= mi:1 p:; c1:// c",
        "java | return \"a\\n\"; | k:return s2:\"a se:\\n s2:\" p:;",
        "json | {\"a\": [true, 1]} | p:{ nl:\"a\" p::  p:[ kc:true p:, mi:1 p:]}",
        "bash | echo \"$X\" # c | nb:echo s2:\" nv:$X s2:\" c1:# c",
        "xml | <a b=\"c\"/> | nt:<a na:b s2:\"c\" nt:/>",
        "yaml | a: b | na:a p:: s:b",
        "sql | SELECT 1 -- c | k:SELECT mi:1 c1:-- c",
        "go | x := '😀' | nv:x o::= s:' no:😀 s:'",
        "swift | a 😀 b = 1 | o:= mi:1",
        "ruby | def größe(x) | k:def nf:größe p:( p:)",
        "python | def f(): # c | kd:def nf:f p:(): c1:# c",
    })
    void tokens(String language, String source, String expected) {
        List<String> found = new ArrayList<>();
        for (Highlighter.Token token : new TextMate().tokens(source.strip(), language).getFirst()) {
            if (token.kind() != null) {
                found.add(token.kind() + ":" + token.text().strip());
            }
        }
        assertThat(String.join(" ", found)).isEqualTo(expected.strip().replace(":  ", ": "));
    }

    @Test
    @DisplayName("characters outside the basic plane are not cut in two, nor is what follows them")
    void supplementary() {
        assertThat(new TextMate().tokens("<b>\ud83d\udca1 \ud835\udc9c</b>", "html").getFirst().stream().map(Highlighter.Token::text).toList())
                .containsExactly("<b>", "\ud83d\udca1 \ud835\udc9c", "</b>").inOrder();
    }

    @Test
    void aLanguageThatIsNotKnownStaysPlain() {
        assertThat(new TextMate().tokens("a\n", "nope")).containsExactly(List.of(new Highlighter.Token(null, "a")), List.of()).inOrder();
        assertThat(new TextMate().tokens("a", null)).containsExactly(List.of(new Highlighter.Token(null, "a")));
    }

    @Test
    void stylesAreCss() {
        assertThat(new TextMate().stylesheet("monokai")).contains("#75715e");
        assertThat(new TextMate().stylesheet("../NOTICE")).isNull();
    }
}
