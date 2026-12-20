package com.calpano.portabletext.highlight;

import com.calpano.portabletext.highlight.Highlighter.Token;
import com.calpano.portabletext.highlight.jvm.TextMate;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

/** Runs the highlighter in Node.js, and compares it with the JVM's. */
class JsHighlighterTest {

    private static final String SOURCE = "<?php x = \"a ${b}\"; // c\n/* d */ <e f='g'>{{h}} # i</e>\n\n$ ls | grep -v \"\\n\" 'ü😀'\n"
            + "GET / HTTP/1.1\nfunc f(x: Int) -> {\n  key: [1, 2.5, 0xff, null, true]\n}\n# *a* `b`\npublic static int x = 1; -- d\n"
            + "a 😀 b = '😀'; // 👩‍💻 \ud835\udc9c \ud835\udcb6 😀😀 c = 2\nx😀y(\"😀\", 3)\nlet \ud835\udc9c = `😀` + 1\n";

    /** What {@code script} writes with {@code out(...)}, a line each. */
    private static List<String> node(String script) throws IOException, InterruptedException {
        Path file = Path.of("target/classes/check.mjs");
        Path out = Path.of("target/check.txt");
        Files.writeString(file, "import { writeFileSync } from 'node:fs';\nconst lines = [];\nconst out = line => lines.push(line);\n"
                + script + "\nwriteFileSync('" + out + "', lines.join('\\n'));\n");
        try {
            Process node = new ProcessBuilder("node", file.toString()).redirectErrorStream(true).start();
            node.getOutputStream().close();
            String said = new String(node.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertWithMessage(said).that(node.waitFor()).isEqualTo(0);
            return List.of(Files.readString(out).split("\n", -1));
        } finally {
            Files.delete(file);
        }
    }

    @Test
    void scopesAreTheSame() throws Exception {
        List<String> scopes = new ArrayList<>(List.of("", "source.java", "nothing.in.particular"));
        for (String line : Scopes.TABLE.split("\n")) {
            String scope = line.split(" ")[0];
            scopes.addAll(List.of(scope, scope + ".more.of.it", "string " + scope, scope + " source.x", scope + "x"));
        }
        List<String> expected = new ArrayList<>();
        for (String it : scopes) expected.add(it + ": " + Scopes.kind(List.of(it.split(" "))));
        Files.write(Path.of("target/scopes.txt"), scopes);
        assertThat(node("""
                import { readFileSync } from 'node:fs';
                import { kindOf } from './scopes.mjs';
                for (const it of readFileSync('target/scopes.txt', 'utf8').slice(0, -1).split('\\n')) out(it + ': ' + kindOf(it.split(' ')));
                """)).isEqualTo(expected);
    }

    @Test
    void everyLanguageHasTheSameTokens() throws Exception {
        List<String> languages = new ArrayList<>();
        for (String line : Files.readAllLines(Path.of("target/classes/languages.tsv"))) languages.add(line.split("\t")[2].split(" ")[0]);
        assertThat(languages.size()).isGreaterThan(50);
        Files.writeString(Path.of("target/source.txt"), SOURCE);
        List<String> js = node("""
                import { readFileSync } from 'node:fs';
                import { createHighlighter } from './highlight.mjs';
                const highlighter = await createHighlighter();
                const source = readFileSync('target/source.txt', 'utf8');
                for (const it of '%s'.split(' ')) out(it + ' ' + highlighter.tokens(source, it).map(line => line.join('|')).join('||'));
                """.formatted(String.join(" ", languages)));
        TextMate textMate = new TextMate();
        for (int i = 0; i < languages.size(); i++) {
            List<String> lines = new ArrayList<>();
            for (List<Token> line : textMate.tokens(SOURCE, languages.get(i))) {
                List<String> tokens = new ArrayList<>();
                for (Token t : line) tokens.add((t.kind() == null ? "" : t.kind()) + "|" + t.text());
                lines.add(String.join("|", tokens));
            }
            assertThat(js.get(i)).isEqualTo(languages.get(i) + " " + String.join("||", lines));
        }
    }

    @Test
    void itCanBeReadyForSomeLanguagesOnly() throws Exception {
        assertThat(node("""
                import { readFileSync } from 'node:fs';
                import { createHighlighter } from './highlight.mjs';
                const read = (name, binary) => { out(name); return readFileSync('target/classes/' + name, binary ? undefined : 'utf8'); };
                const some = await createHighlighter({ languages: ['json'], styles: ['github'], read });
                out(JSON.stringify(some.tokens('{"a": 1}', 'json')));
                out(JSON.stringify(some.tokens('int x;\\n', 'java')));
                """)).containsExactly("languages.tsv", "grammars/json.json", "styles/github.css",
                "[[\"p\",\"{\",\"nl\",\"\\\"a\\\"\",\"p\",\":\",null,\" \",\"mi\",\"1\",\"p\",\"}\"]]", "[[null,\"int x;\"],[]]").inOrder();
    }
}
