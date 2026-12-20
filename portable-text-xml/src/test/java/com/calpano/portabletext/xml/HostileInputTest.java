package com.calpano.portabletext.xml;

import com.calpano.portabletext.Block;
import com.calpano.portabletext.PortableText;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.function.IntFunction;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/**
 * Inputs made to take time or memory, at about a megabyte each: the reader, the tree and the Portable Text are done
 * with each in little time, lose nothing, and stay small. Made here rather than kept as files, for their size; the
 * files in {@code src/test/resources/cve} have the small ones.
 */
class HostileInputTest {

    private static final int SIZE = 1 << 20;

    /** Reads it all three ways within a few seconds, and gets the source back from the Portable Text. */
    private static XmlTree read(String xml) {
        return assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
            XmlTree tree = XmlTree.parse(xml);
            Block block = XmlToPortableText.of(xml);
            assertThat(XmlTree.parse(XmlWriter.write(tree)).size()).isAtMost(tree.size());
            assertThat(PortableText.toPlainText(block)).isEqualTo(xml);
            assertThat(tree.size()).isAtMost(xml.length() + XmlReader.MOST_EXPANDED + 1);
            return tree;
        });
    }

    private static String repeat(int times, IntFunction<String> piece) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < times; i++) out.append(piece.apply(i));
        return out.toString();
    }

    @Test
    void deepNesting() {
        int depth = SIZE / 8;
        XmlTree tree = read(repeat(depth, i -> "<g>") + repeat(depth, i -> "</g>"));
        assertThat(tree.size()).isEqualTo(depth + 1);
    }

    @Test
    void deepNestingThatIsNeverClosed() {
        read(repeat(SIZE / 4, i -> "<g>"));
    }

    @Test
    void manyAttributesInOneTag() {
        XmlTree tree = read("<a " + repeat(SIZE / 16, i -> "a" + i + "='1' ") + "a0='2'/>");
        assertThat(tree.attributeCount(tree.root())).isEqualTo(SIZE / 16 + 1);
        assertThat(tree.problems()).hasSize(1);
    }

    @Test
    void manyNamespacesAndPrefixesThatAreNotDeclared() {
        read("<a " + repeat(SIZE / 64, i -> "xmlns:p" + i + "='u" + i + "' ") + ">" + repeat(SIZE / 64, i -> "<q" + i + ":b/>") + "</a>");
    }

    @Test
    void manyBrokenEndTags() {
        read(repeat(SIZE / 4, i -> "</a "));
    }

    @Test
    void manyValuesWithoutTheirEndQuote() {
        read(repeat(SIZE / 8, i -> "<a b='x>"));
    }

    @Test
    void manyEndTagsThatCloseNothingInDeepNesting() {
        read(repeat(SIZE / 16, i -> "<g>") + repeat(SIZE / 16, i -> "</x>"));
    }

    @Test
    void billionLaughs() {
        StringBuilder xml = new StringBuilder("<!DOCTYPE a [<!ENTITY l0 'lol'>");
        for (int i = 1; i < 10; i++) xml.append("<!ENTITY l").append(i).append(" '").append(repeat(10, k -> "&l" + 0 + ";").replace("l0", "l" + (i - 1))).append("'>");
        xml.append("]><a b='&l9;'>&l9;</a>");
        XmlTree tree = read(xml.toString());
        assertThat(tree.text(tree.root()).length() + tree.attribute(tree.root(), "b").length()).isAtMost(XmlReader.MOST_EXPANDED);
    }

    @Test
    void quadraticBlowup() {
        String big = repeat(SIZE / 32, i -> "x");
        String xml = "<!DOCTYPE a [<!ENTITY e '" + big + "'>]><a>" + repeat(SIZE / 32, i -> "&e;") + "</a>";
        XmlTree tree = read(xml);
        // What is not read stays as written.
        assertThat(tree.text(tree.root()).length()).isAtMost(XmlReader.MOST_EXPANDED + xml.length());
    }

    @Test
    void manyEntitiesWithElements() {
        read("<!DOCTYPE a [<!ENTITY e 'x<b/>y'>]><a>" + repeat(SIZE / 8, i -> "&e;") + "</a>");
    }

    @Test
    void entitiesWithDeepElements() {
        String deep = repeat(2000, i -> "<g>") + repeat(2000, i -> "</g>");
        read("<!DOCTYPE a [<!ENTITY e '" + deep + "'>]><a>" + repeat(64, i -> "&e;") + "</a>");
    }

    @Test
    void manyProblems() {
        read("<a>" + repeat(SIZE / 4, i -> "& <") + "</a>");
    }

    @Test
    void aLongName() {
        String name = repeat(SIZE, i -> "n");
        XmlTree tree = read("<" + name + " " + name + "='1'></" + name + ">");
        assertThat(tree.name(tree.root()).length()).isEqualTo(SIZE);
    }

    @Test
    void longCommentsCdataAndInstructionsThatDoNotEnd() {
        read("<a><!--" + repeat(SIZE, i -> "-"));
        read("<a><![CDATA[" + repeat(SIZE, i -> "]"));
        read("<?a " + repeat(SIZE, i -> "?"));
        read("<!DOCTYPE a [" + repeat(SIZE / 8, i -> "<!ENTITY "));
    }

    @Test
    void manyReferencesToCharacters() {
        XmlTree tree = read("<a>" + repeat(SIZE / 8, i -> "&#x1F600;") + "</a>");
        assertThat(tree.text(tree.root()).length()).isEqualTo(SIZE / 4);
    }

    @Test
    void manyDeclarationsOfEntities() {
        read("<!DOCTYPE a [" + repeat(SIZE / 32, i -> "<!ENTITY e" + i + " 'v'>") + "]><a>" + repeat(SIZE / 32, i -> "&e" + i + ";") + "</a>");
    }
}
