package com.calpano.portabletext.xml;

import com.calpano.portabletext.PortableText;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;

import javax.xml.parsers.DocumentBuilderFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

/**
 * One file for each of about 150 CVEs of parsers of XML, made after what triggered it: {@code src/test/resources/cve},
 * listed in its {@code cves.tsv} with what each file must show. Every file is read within a few seconds, loses nothing
 * in Portable Text, and fetches nothing; and then what its row expects:
 * <dl>
 *   <dt>external</dt><dd>the external entity stays as written, with a problem</dd>
 *   <dt>limited</dt><dd>the expansion stops at {@link XmlReader#MOST_EXPANDED} or by depth, with a problem</dd>
 *   <dt>problem</dt><dd>there is at least one problem</dd>
 *   <dt>raw</dt><dd>some of it is kept as raw source</dd>
 *   <dt>encoding</dt><dd>the bytes that are no characters become U+FFFD, and no half of a surrogate pair is left</dd>
 *   <dt>xinclude</dt><dd>{@code xi:include} stays an element: nothing is included</dd>
 *   <dt>comment</dt><dd>a comment within a signed text is no end of it: the element's text is the whole</dd>
 *   <dt>element:NAME</dt><dd>there is such an element, also where an entity stands for it</dd>
 *   <dt>same</dt><dd>where the JDK reads the file, it reads the same elements, attributes and text</dd>
 * </dl>
 */
class CveTest {

    private static final Path FOLDER = Path.of("src/test/resources/cve");

    @Test
    void everyFileIsReadSafely() throws Exception {
        List<String> rows = Files.readAllLines(FOLDER.resolve("cves.tsv"), StandardCharsets.UTF_8);
        assertThat(rows.size()).isGreaterThan(100);
        DocumentBuilderFactory factory = JdkOracleTest.factory();
        List<String> wrong = new ArrayList<>();
        int compared = 0;
        for (String row : rows.subList(1, rows.size())) {
            String[] cell = row.split("\t", -1);
            String cve = cell[0];
            byte[] bytes = Files.readAllBytes(FOLDER.resolve(cell[5]));
            AtomicReference<String> result = new AtomicReference<>();
            AtomicReference<Throwable> thrown = new AtomicReference<>();
            // A deep stack for the JDK and for the comparison, which go down element by element; not for ours.
            Thread thread = new Thread(null, () -> {
                try {
                    result.set(check(cve, bytes, cell[6], factory));
                } catch (Throwable t) {
                    thrown.set(t);
                }
            }, cve, 1 << 28);
            long start = System.nanoTime();
            thread.start();
            thread.join(20_000);
            long millis = (System.nanoTime() - start) / 1_000_000;
            if (thread.isAlive()) {
                wrong.add(cve + ": takes more than 20 s");
                thread.interrupt();
                continue;
            }
            if (thrown.get() != null) wrong.add(cve + ": " + thrown.get());
            else if (!result.get().isEmpty() && !result.get().equals("compared")) wrong.add(cve + ": " + result.get());
            if ("compared".equals(result.get())) compared++;
            if (millis > 5_000) wrong.add(cve + ": took " + millis + " ms");
        }
        assertWithMessage(rows.size() - 1 + " files, " + compared + " compared with the JDK").that(wrong).isEmpty();
        assertThat(compared).isGreaterThan(20);
    }

    /** What is wrong, or "" or "compared". */
    private static String check(String cve, byte[] bytes, String expect, DocumentBuilderFactory factory) {
        String source = XmlBytes.decode(bytes);
        XmlTree tree = XmlTree.parse(source);
        if (!PortableText.toPlainText(XmlToPortableText.of(source)).equals(source)) return "the Portable Text is not the source";
        StringBuilder all = new StringBuilder();
        for (int n = 0; n < tree.size(); n++) {
            if (tree.kind(n) == XmlTree.TEXT || tree.kind(n) == XmlTree.CDATA) all.append(tree.value(n));
            for (int i = 0; tree.kind(n) == XmlTree.ELEMENT && i < tree.attributeCount(n); i++) all.append(tree.attributeValue(n, i));
        }
        if (all.indexOf("root:") >= 0) return "a file was read";
        boolean compared = false;
        for (String e : expect.isEmpty() ? new String[0] : expect.split(" ")) {
            String failed = switch (e.contains(":") ? e.substring(0, e.indexOf(':')) : e) {
                case "external" -> all.indexOf("&xxe;") < 0 || tree.problems().isEmpty() ? "the external entity is not as written" : null;
                case "limited" -> all.length() > XmlReader.MOST_EXPANDED + source.length() || tree.problems().isEmpty()
                        ? "expanded " + all.length() + " characters" : null;
                case "problem" -> tree.problems().isEmpty() ? "no problem" : null;
                case "raw" -> has(tree, XmlTree.RAW, null) ? null : "nothing raw";
                case "encoding" -> encoding(source);
                case "xinclude" -> {
                    for (int n = 0; n < tree.size(); n++) if (tree.kind(n) == XmlTree.ELEMENT && tree.is(n, "http://www.w3.org/2001/XInclude", "include")) yield null;
                    yield "no xi:include";
                }
                case "comment" -> {
                    for (int n = 0; n < tree.size(); n++) {
                        if (tree.kind(n) == XmlTree.ELEMENT && "NameID".equals(tree.localName(n))) {
                            yield tree.text(n).equals("user@example.com.attacker.example") ? null : "NameID is " + tree.text(n);
                        }
                    }
                    yield "no NameID";
                }
                case "element" -> has(tree, XmlTree.ELEMENT, e.substring(e.indexOf(':') + 1)) ? null : "no " + e;
                case "same" -> {
                    Document document = JdkOracleTest.jdk(factory, bytes);
                    if (document == null) yield null;
                    compared = true;
                    String theirs = JdkOracleTest.dump(document.getDocumentElement());
                    String ours = tree.root() < 0 ? "" : JdkOracleTest.dump(tree, tree.root());
                    yield theirs.equals(ours) ? null : JdkOracleTest.firstDifference(theirs, ours);
                }
                default -> "what is " + e + "?";
            };
            if (failed != null) return failed;
        }
        return compared ? "compared" : "";
    }

    private static boolean has(XmlTree tree, int kind, String name) {
        for (int n = 0; n < tree.size(); n++) if (tree.kind(n) == kind && (name == null || name.equals(tree.name(n)))) return true;
        return false;
    }

    private static String encoding(String source) {
        if (source.indexOf('�') < 0) return "no U+FFFD";
        for (int i = 0; i < source.length(); i++) {
            char c = source.charAt(i);
            if (Character.isHighSurrogate(c) && (i + 1 >= source.length() || !Character.isLowSurrogate(source.charAt(i + 1)))) return "half a pair at " + i;
            if (Character.isLowSurrogate(c) && (i == 0 || !Character.isHighSurrogate(source.charAt(i - 1)))) return "half a pair at " + i;
        }
        return null;
    }
}
