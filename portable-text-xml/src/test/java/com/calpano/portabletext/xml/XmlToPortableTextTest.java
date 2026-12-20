package com.calpano.portabletext.xml;

import com.calpano.portabletext.Block;
import com.calpano.portabletext.Node;
import com.calpano.portabletext.ObjectNode;
import com.calpano.portabletext.PortableText;
import com.calpano.portabletext.Span;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

/** The source as Portable Text: all of it, each piece marked as what it is. */
class XmlToPortableTextTest {

    /** Each span as {@code text|marks}, the keys of elements as their names. */
    private static List<String> spans(String xml) {
        Block b = XmlToPortableText.of(xml);
        List<String> out = new ArrayList<>();
        for (Node n : b.children()) {
            Span s = (Span) n;
            StringBuilder marks = new StringBuilder();
            for (String m : s.marksOrNone()) {
                ObjectNode def = b.markDef(m);
                marks.append(marks.length() > 0 ? "," : "").append(def == null ? m.substring(4) : def.string("name"));
            }
            out.add(s.text() + "|" + marks);
        }
        return out;
    }

    @Test
    void tokensAreMarkedAndElementsAnnotated() {
        assertThat(spans("<g id=\"a\"><rect/> x&amp;y</g>")).containsExactly(
                "<|delimiter,g", "g|element,g", " |g", "id|attribute,g", "=|delimiter,g", "\"a\"|value,g", ">|delimiter,g",
                "<|delimiter,rect", "rect|element,rect", "/>|delimiter,rect", " x|g", "&amp;|entity,g", "y|g",
                "</|delimiter,g", "g|element,g", ">|delimiter,g").inOrder();
        Block b = XmlToPortableText.of("<g><rect/></g>");
        String g = b.markDefsOrNone().get(0).key();
        assertThat(b.markDefsOrNone().get(1).string("parent")).isEqualTo(g);
        assertThat(b.markDefsOrNone().get(0).string("parent")).isNull();
    }

    @Test
    void commentsInstructionsAndWhatCannotBeRead() {
        assertThat(spans("<?xml version='1.0'?><!DOCTYPE a><!-- c --><a/></b>")).containsExactly(
                "<?xml version='1.0'?>|instruction", "<!DOCTYPE a>|doctype", "<!-- c -->|comment",
                "<|delimiter,a", "a|element,a", "/>|delimiter,a", "</b>|error").inOrder();
    }

    @Test
    void anEntityWithElementsIsItsReference() {
        List<String> spans = spans("<!DOCTYPE a [<!ENTITY r '<b/>'>]><a>&r;</a>");
        assertThat(spans).contains("&r;|entity,a");
    }

    @Test
    void highlightingExchangesTheMarks() {
        Block b = XmlToPortableText.highlighted(XmlToPortableText.of("<a x='1'><!-- c --></a>"), XmlToPortableText.HIGHLIGHT);
        List<String> out = new ArrayList<>();
        for (Node n : b.children()) out.add(((Span) n).text() + "|" + String.join(",", ((Span) n).marksOrNone()));
        assertThat(out).containsExactly("<|", "a|code-name", " |", "x|code-keyword", "=|", "'1'|code-string", ">|",
                "<!-- c -->|code-comment", "</|", "a|code-name", ">|").inOrder();
        assertThat(b.markDefsOrNone()).isEmpty();
    }

    /** Whatever the input, its plain text is the source, and the reader ends. */
    @Test
    void nothingIsLostOfRandomInput() {
        String[] pieces = {"<", ">", "</", "/>", "a", "b:c", " ", "\n", "\r\n", "=", "\"", "'", "&", ";", "&amp;", "&#65;", "&#x;",
                "&e;", "&x;", "<!--", "-->", "<![CDATA[", "]]>", "<?", "?>", "<?xml ", "<!DOCTYPE a [<!ENTITY e '<b/>x'><!ENTITY x SYSTEM 'f'>]>",
                "<!ENTITY", "]", "[", "xmlns='u'", "xmlns:p='v'", "p:", "é", "😀", "﻿", "\t"};
        Random random = new Random(1);
        for (int i = 0; i < 20_000; i++) {
            StringBuilder xml = new StringBuilder();
            int n = random.nextInt(30);
            for (int k = 0; k < n; k++) xml.append(pieces[random.nextInt(pieces.length)]);
            String source = xml.toString();
            Block b = XmlToPortableText.of(source);
            String text = PortableText.toPlainText(b);
            assertWithMessage(source).that(text).isEqualTo(source);
            XmlTree.parse(source);
        }
    }
}
