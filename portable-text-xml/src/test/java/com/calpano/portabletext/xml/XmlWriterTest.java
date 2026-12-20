package com.calpano.portabletext.xml;

import org.junit.jupiter.api.Test;

import javax.xml.parsers.DocumentBuilderFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

class XmlWriterTest {

    private static String rewritten(String xml) {
        return XmlWriter.write(XmlTree.parse(xml));
    }

    @Test
    void whatIsWellFormedIsWrittenAsItIsBarTheSpellingOfIt() {
        assertThat(rewritten("<?xml version='1.0'?>\n<a x='1' y=\"2\"><b></b>t<!--c--><?p d?></a>\n"))
                .isEqualTo("<?xml version=\"1.0\"?>\n<a x=\"1\" y=\"2\"><b/>t<!--c--><?p d?></a>\n");
    }

    @Test
    void textAndValuesAreEscapedWhereTheyMustBe() {
        assertThat(rewritten("<a v='&lt;&amp;&quot;&#9;&#10;&#13;&apos;>'>&lt;&amp;&gt;&#13;\"'</a>"))
                .isEqualTo("<a v=\"&lt;&amp;&quot;&#9;&#10;&#13;'>\">&lt;&amp;&gt;&#13;\"'</a>");
    }

    @Test
    void entitiesAreWrittenAsWhatTheyStandFor() {
        assertThat(rewritten("<!DOCTYPE a [<!ENTITY e 'x<b/>y'>]><a>&e;</a>"))
                .isEqualTo("<!DOCTYPE a [<!ENTITY e 'x<b/>y'>]><a>x<b/>y</a>");
    }

    @Test
    void whatTheDoctypeGivesIsNotWrittenAgain() {
        assertThat(rewritten("<!DOCTYPE a PUBLIC \"-//p\" 's' [<!ATTLIST a x CDATA 'd'>]><a/>"))
                .isEqualTo("<!DOCTYPE a PUBLIC \"-//p\" \"s\" [<!ATTLIST a x CDATA 'd'>]><a/>");
    }

    @Test
    void whatCommentsCdataAndInstructionsMayNotHaveIsBroken() {
        XmlWriter w = new XmlWriter();
        w.comment(0, 0, "a--b-");
        w.cdata(0, 0, "x]]>y");
        w.instruction(0, 0, "p", "a?>b");
        assertThat(w.toString()).isEqualTo("<!--a- -b- --><![CDATA[x]]]]><![CDATA[>y]]><?p a? >b?>");
        assertThat(XmlTree.parse("<a>" + w + "</a>").problems()).isEmpty();
    }

    @Test
    void aBrokenFileIsWrittenWellFormed() throws Exception {
        String written = rewritten("<a><b x=1 y>t</c><!-- no end");
        assertThat(written).isEqualTo("<a><b x=\"1\" y=\"\">t</b></a>");
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new java.io.ByteArrayInputStream(written.getBytes()));
    }

    @Test
    void indentedWhereThereIsNoTextButSpaces() {
        String xml = "<svg>\n<g><rect/>  <rect/></g><text>a <tspan>b</tspan></text><g xml:space='preserve'> <r/></g></svg>";
        assertThat(XmlWriter.write(XmlTree.parse(xml), "  ")).isEqualTo("""
                <svg>
                  <g>
                    <rect/>
                    <rect/>
                  </g>
                  <text>a <tspan>b</tspan></text>
                  <g xml:space="preserve"> <r/></g>
                </svg>
                """);
    }

    @Test
    void xml11ControlCharactersAndLineEndsAreWrittenAsReferences() {
        String xml = "<?xml version='1.1'?><a b='&#1;&#x85;'>&#x7F;&#x2028;x</a>";
        String written = rewritten(xml);
        assertThat(written).isEqualTo("<?xml version=\"1.1\"?><a b=\"&#x1;&#x85;\">&#x7F;&#x2028;x</a>");
        XmlTree again = XmlTree.parse(written);
        assertThat(again.problems()).isEmpty();
        assertThat(again.text(again.root())).isEqualTo("\u007F\u2028x");
    }

    @Test
    void theEventsAreWrittenAsTheTreeIs() {
        String xml = "<?xml version='1.0'?><!DOCTYPE a [<!ENTITY e '<b/>'>]><a x='1'>&e;<c></c><![CDATA[d]]><!--e--></a>";
        XmlWriter w = new XmlWriter();
        XmlReader.read(xml, w);
        assertThat(w.toString()).isEqualTo(rewritten(xml));
    }

    /** All test files: what is written reads back to the same, with nothing raw, also indented; the events write it alike. */
    @Test
    void everyFileReadsBackTheSame() throws Exception {
        List<Path> files = new ArrayList<>(JdkOracleTest.files());
        try (var cves = Files.list(Path.of("src/test/resources/cve"))) {
            cves.filter(p -> !p.toString().endsWith(".tsv") && !p.toString().endsWith(".adoc")).sorted().forEach(files::add);
        }
        List<String> wrong = new ArrayList<>();
        for (Path file : files) {
            String source = XmlBytes.decode(Files.readAllBytes(file));
            XmlTree tree = XmlTree.parse(source);
            String written = XmlWriter.write(tree);
            XmlTree again = XmlTree.parse(written);
            XmlWriter events = new XmlWriter();
            XmlReader.read(source, events);
            String indented = XmlWriter.write(tree, " ");
            if (!dump(tree, false).equals(dump(again, false))) wrong.add(file + ": " + JdkOracleTest.firstDifference(dump(tree, false), dump(again, false)));
            else if (has(again, XmlTree.RAW)) wrong.add(file + ": raw when read again");
            else if (tree.problems().isEmpty() && !again.problems().isEmpty()) wrong.add(file + ": " + again.problems().get(0));
            else if (!events.toString().equals(written)) wrong.add(file + ": the events are written otherwise");
            else if (!dump(tree, true).equals(dump(XmlTree.parse(indented), true))) wrong.add(file + ": indented");
        }
        assertWithMessage(files.size() + " files").that(wrong).isEmpty();
    }

    private static boolean has(XmlTree t, int kind) {
        for (int n = 0; n < t.size(); n++) if (t.kind(n) == kind) return true;
        return false;
    }

    /** Elements, attributes, text, comments and instructions in order; spaces between elements left out where asked. */
    private static String dump(XmlTree t, boolean withoutSpaces) {
        StringBuilder out = new StringBuilder();
        for (int n = t.firstChild(0); n >= 0; n = t.following(n, 0)) {
            int kind = t.kind(n);
            if (kind == XmlTree.RAW || kind == XmlTree.TEXT && (withoutSpaces || t.parent(n) == 0) && t.value(n).isBlank()) continue;
            int depth = 0;
            for (int p = t.parent(n); p > 0; p = t.parent(p)) depth++;
            out.append(depth).append(' ').append(kind).append(' ');
            if (kind == XmlTree.ELEMENT) {
                TreeSet<String> attributes = new TreeSet<>();
                for (int i = 0; i < t.attributeCount(n); i++) attributes.add(t.attributeNamespace(n, i) + " " + t.attributeName(n, i) + "=" + t.attributeValue(n, i));
                out.append(t.namespace(n)).append(' ').append(t.name(n)).append(' ').append(attributes);
            } else if (kind == XmlTree.TEXT || kind == XmlTree.CDATA) {
                out.append(t.value(n).replace("\n", "\\n"));
            } else if (kind == XmlTree.INSTRUCTION) {
                out.append(t.name(n)).append(' ').append(t.value(n));
            } else if (kind == XmlTree.COMMENT) {
                out.append(t.value(n).contains("--") || t.value(n).endsWith("-") ? "(changed)" : t.value(n));
            }
            out.append('\n');
        }
        return out.toString();
    }
}
