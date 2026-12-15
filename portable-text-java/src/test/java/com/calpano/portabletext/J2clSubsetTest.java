package com.calpano.portabletext;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * J2CL transpiles the main sources as they are. This finds what its library is known to lack; only a run of J2CL
 * finds the rest.
 */
class J2clSubsetTest {

    private static final Pattern MISSING = Pattern.compile(
            "\\.toList\\(\\)|\\.class::(isInstance|cast)|\\.(getFirst|getLast|removeFirst|removeLast|addFirst|addLast|reversed)\\("
                    + "|\\.chars\\(\\)|\\.clone\\(\\)|String\\.format|\\.formatted\\("
                    + "|java\\.(util\\.regex|nio|io|time|awt|lang\\.reflect)\\b");

    @Test
    void mainSourcesUseOnlyWhatJ2clHas() throws IOException {
        List<String> found = new ArrayList<>();
        List<Path> sources;
        try (var files = Files.walk(Path.of("src/main/java"))) {
            sources = files.filter(it -> it.toString().endsWith(".java")).toList();
        }
        assertThat(sources).isNotEmpty();
        for (Path source : sources) {
            List<String> lines = Files.readAllLines(source);
            for (int i = 0; i < lines.size(); i++) {
                String code = lines.get(i).replace("Collectors.toList()", "");
                if (MISSING.matcher(code).find()) {
                    found.add(source.getFileName() + ":" + (i + 1) + ": " + code.strip());
                }
            }
        }
        assertThat(found).isEmpty();
    }
}
