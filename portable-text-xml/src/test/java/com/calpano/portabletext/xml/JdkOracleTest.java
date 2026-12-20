package com.calpano.portabletext.xml;

import com.calpano.portabletext.PortableText;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Attr;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.stream.Stream;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The SVG files of vector-shapes' tests, read by the JDK's parser and by this one: where the JDK reads a file, both
 * find the same elements, namespaces, attributes and text. Skipped where vector-shapes is not next to this repository.
 */
class JdkOracleTest {

    /** Where vector-shapes is: {@code -Dvector-shapes=...}. */
    static final Path VECTOR_SHAPES = Path.of(System.getProperty("vector-shapes", "../../vector-shapes"));
    static final Path[] FOLDERS = {
            VECTOR_SHAPES.resolve("vector-shapes-svg/src/test/resources"),
            VECTOR_SHAPES.resolve("corpus-full"),
            Path.of("src/test/resources")};

    static List<Path> files() throws IOException {
        List<Path> out = new ArrayList<>();
        for (Path folder : FOLDERS) {
            if (!Files.isDirectory(folder)) continue;
            try (Stream<Path> files = Files.walk(folder)) {
                // The files of src/test/resources/cve are CveTest's, those of xmlconf XmlConfTest's.
                files.filter(p -> !p.toString().contains("/cve/") && !p.toString().contains("/xmlconf/"))
                        .filter(p -> p.toString().endsWith(".svg") || p.toString().endsWith(".xml")).sorted().forEach(out::add);
            }
        }
        return out;
    }

    /** The JDK's parser, which reads no file and nothing from the net. */
    static DocumentBuilderFactory factory() throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setExpandEntityReferences(true);
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        return factory;
    }

    /** The document as the JDK reads it, or null where it does not. */
    static Document jdk(DocumentBuilderFactory factory, byte[] bytes) {
        try {
            DocumentBuilder builder = factory.newDocumentBuilder();
            builder.setErrorHandler(null);
            builder.setEntityResolver((publicId, systemId) -> new org.xml.sax.InputSource(new StringReader("")));
            return builder.parse(new ByteArrayInputStream(bytes));
        } catch (Exception e) {
            return null;
        }
    }

    @Test
    void readsWhatTheJdkReads() throws Exception {
        List<Path> files = files();
        assumeTrue(files.size() > 100, "vector-shapes is not there");
        DocumentBuilderFactory factory = factory();
        int compared = 0;
        List<String> wrong = new ArrayList<>();
        for (Path file : files) {
            byte[] bytes = Files.readAllBytes(file);
            String source = XmlBytes.decode(bytes);
            XmlTree tree = XmlTree.parse(source);
            assertWithMessage(file.toString()).that(PortableText.toPlainText(XmlToPortableText.of(source))).isEqualTo(source);
            Document document = jdk(factory, bytes);
            // Not well formed, or not for the JDK: then only that nothing is lost counts.
            if (document == null) continue;
            compared++;
            String theirs = dump(document.getDocumentElement());
            String ours = tree.root() < 0 ? "" : dump(tree, tree.root());
            if (!theirs.equals(ours)) wrong.add(file + "\n" + firstDifference(theirs, ours));
        }
        assertThat(compared).isGreaterThan(100);
        assertWithMessage("compared " + compared).that(wrong).isEmpty();
    }

    static String firstDifference(String a, String b) {
        String[] x = a.split("\n");
        String[] y = b.split("\n");
        for (int i = 0; i < Math.min(x.length, y.length); i++) {
            if (!x[i].equals(y[i])) return "jdk:  " + x[i] + "\nours: " + y[i];
        }
        return "lengths " + x.length + " " + y.length;
    }

    static String dump(Element e) {
        StringBuilder out = new StringBuilder();
        dump(e, 0, out);
        return out.toString();
    }

    private static void dump(Element e, int depth, StringBuilder out) {
        TreeSet<String> attributes = new TreeSet<>();
        NamedNodeMap map = e.getAttributes();
        for (int i = 0; i < map.getLength(); i++) {
            Attr a = (Attr) map.item(i);
            attributes.add("{" + a.getNamespaceURI() + "}" + local(a.getName()) + "=" + a.getValue());
        }
        StringBuilder text = new StringBuilder();
        for (Node n = e.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n.getNodeType() == Node.TEXT_NODE || n.getNodeType() == Node.CDATA_SECTION_NODE) text.append(n.getNodeValue());
        }
        line(depth, e.getNamespaceURI(), local(e.getTagName()), attributes, text, out);
        for (Node n = e.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element child) dump(child, depth + 1, out);
        }
    }

    static String dump(XmlTree t, int root) {
        StringBuilder out = new StringBuilder();
        dump(t, root, 0, out);
        return out.toString();
    }

    private static void dump(XmlTree t, int e, int depth, StringBuilder out) {
        TreeSet<String> attributes = new TreeSet<>();
        for (int i = 0; i < t.attributeCount(e); i++) {
            attributes.add("{" + t.attributeNamespace(e, i) + "}" + t.attributeName(e, i).substring(t.attributeName(e, i).indexOf(':') + 1) + "=" + t.attributeValue(e, i));
        }
        StringBuilder text = new StringBuilder();
        for (int n = t.firstChild(e); n >= 0; n = t.next(n)) {
            if (t.kind(n) == XmlTree.TEXT || t.kind(n) == XmlTree.CDATA) text.append(t.value(n));
        }
        line(depth, t.namespace(e), t.localName(e), attributes, text, out);
        for (int n : t.elements(e)) dump(t, n, depth + 1, out);
    }

    private static void line(int depth, String namespace, String name, TreeSet<String> attributes, CharSequence text, StringBuilder out) {
        out.append("  ".repeat(depth)).append('{').append(namespace).append('}').append(name).append(' ').append(attributes)
                .append(' ').append(text.toString().replace("\n", "\\n")).append('\n');
    }

    private static String local(String name) {
        return name.substring(name.indexOf(':') + 1);
    }
}
