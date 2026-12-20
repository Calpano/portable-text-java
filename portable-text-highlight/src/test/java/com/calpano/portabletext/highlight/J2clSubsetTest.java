package com.calpano.portabletext.highlight;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.google.common.truth.Truth.assertThat;

/**
 * The main sources keep to what J2CL has: some of this does not compile there, and some compiles and then fails, or
 * answers differently. It is quick, and says where; only {@code mvn -Pjs verify} is the proof.
 */
class J2clSubsetTest {

    private static final Pattern GAP = Pattern.compile(
            "java\\.(util\\.regex|awt|io|nio|net|time|text|sql|lang\\.reflect)\\b"
                    + "|\\.(getFirst|getLast|removeFirst|removeLast|addFirst|addLast|reversed)\\("
                    + "|(?<!Collectors)\\.toList\\(\\)|\\.class::|\\.(chars|codePoints|clone|strip|stripLeading|stripTrailing|isBlank)\\(\\)"
                    + "|Character\\.is(Letter|Digit|Whitespace|Alphabetic|UpperCase|LowerCase)"
                    + "|String\\.format|\\.formatted\\(|\\.(split|matches|replaceAll|replaceFirst)\\(");

    @Test
    void mainSourcesKeepToWhatJ2clHas() throws IOException {
        List<Path> sources;
        try (var files = Files.walk(Path.of("src/main/java"))) {
            sources = files.filter(p -> p.toString().endsWith(".java")).toList();
        }
        assertThat(sources).isNotEmpty();
        List<String> gaps = new ArrayList<>();
        for (Path source : sources) {
            int n = 0;
            for (String line : Files.readAllLines(source)) {
                n++;
                String code = line.strip();
                if (code.startsWith("*") || code.startsWith("/*") || code.startsWith("//")) continue;
                Matcher m = GAP.matcher(code);
                if (m.find()) gaps.add(source.getFileName() + ":" + n + ": " + m.group());
            }
        }
        assertThat(gaps).isEmpty();
    }
}
