package com.calpano.portabletext.xml;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The W3C XML Conformance Test Suite. The whole suite is read where it is unpacked: {@code -Dxmlconf=.../xmlconf}, or
 * {@code xmlconf} next to this repository; download {@code xmlts20130923.tar.gz} from {@code https://www.w3.org/XML/Test/}.
 * Where it is not there, the parts that may be passed on are read, from {@code src/test/resources/xmlconf}: see the
 * README there. A test whose file is not there is skipped.
 *
 * <p>Writes a report to {@code target/xmlconf-report.txt}: per kind of test, how many are as expected, and each that
 * is not. Fails where a file that is not well formed has no problem, or where one that is well formed, without external
 * entities and with namespaces, has a problem or is read otherwise, but for the two in {@link #KNOWN}. The others are
 * what the reader leaves out on purpose: external DTDs and entities, documents without namespaces.
 */
class XmlConfTest {

    /** Well formed, but not as this reader has it: an instruction in the DTD, and an entity that is not declared. */
    static final java.util.Set<String> KNOWN = java.util.Set.of(
            // The canonical form has the instructions of the DTD; the tree keeps none of the DTD but its text.
            "ibm-valid-P29-ibm29v01.xml",
            // After a parameter entity, an entity that is not declared is invalid, not broken: still a problem here.
            "rmt-e3e-13",
            // XML 1.1 with an external DTD that is XML 1.0: broken only with the DTD read.
            "ibm-1-1-not-wf-P77-ibm77n14.xml");

    static final Path XMLCONF = suite();

    private static Path suite() {
        String named = System.getProperty("xmlconf");
        if (named != null) return Path.of(named);
        Path whole = Path.of("../../xmlconf");
        return Files.isRegularFile(whole.resolve("xmlconf.xml")) ? whole : Path.of("src/test/resources/xmlconf");
    }

    record Case(String id, Path file, String type, String entities, String version, String edition, String namespace, Path output,
            String recommendation) {}

    static List<Case> cases() throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setExpandEntityReferences(true);
        // The catalog is made of its parts by entities: more than the JDK allows by default.
        factory.setAttribute("http://www.oracle.com/xml/jaxp/properties/totalEntitySizeLimit", "0");
        factory.setAttribute("http://www.oracle.com/xml/jaxp/properties/maxGeneralEntitySizeLimit", "0");
        Document catalog = factory.newDocumentBuilder().parse(XMLCONF.resolve("xmlconf.xml").toFile());
        List<Case> out = new ArrayList<>();
        NodeList tests = catalog.getElementsByTagName("TEST");
        for (int i = 0; i < tests.getLength(); i++) {
            Element t = (Element) tests.item(i);
            // The JDK gives the parts it reads an xml:base of their own, absolute.
            URI base = XMLCONF.toAbsolutePath().resolve("xmlconf.xml").toUri();
            List<String> bases = new ArrayList<>();
            for (Node n = t.getParentNode(); n instanceof Element e; n = n.getParentNode()) {
                if (e.hasAttribute("xml:base")) bases.add(0, e.getAttribute("xml:base"));
            }
            for (String b : bases) base = base.resolve(b);
            String output = t.getAttribute("OUTPUT");
            out.add(new Case(t.getAttribute("ID"), Path.of(base.resolve(t.getAttribute("URI"))), t.getAttribute("TYPE"),
                    t.getAttribute("ENTITIES"), t.getAttribute("VERSION"), t.getAttribute("EDITION"), t.getAttribute("NAMESPACE"),
                    output.isEmpty() ? null : Path.of(base.resolve(output)), t.getAttribute("RECOMMENDATION")));
        }
        return out;
    }

    @Test
    void theConformanceSuite() throws Exception {
        assumeTrue(Files.isRegularFile(XMLCONF.resolve("xmlconf.xml")), "the suite is not there");
        Map<String, int[]> counts = new TreeMap<>();
        Map<String, List<String>> wrong = new TreeMap<>();
        for (Case c : cases()) {
            String group = group(c);
            if (group == null || !Files.exists(c.file())) continue;
            String failure = check(c);
            int[] count = counts.computeIfAbsent(group, g -> new int[2]);
            count[failure == null ? 0 : 1]++;
            if (failure != null) wrong.computeIfAbsent(group, g -> new ArrayList<>()).add(c.id() + " " + XMLCONF.toAbsolutePath().normalize().relativize(c.file()) + ": " + failure);
        }
        StringBuilder report = new StringBuilder();
        counts.forEach((g, n) -> report.append(g).append(": ").append(n[0]).append(" as expected, ").append(n[1]).append(" not\n"));
        wrong.forEach((g, list) -> {
            report.append("\n== ").append(g).append('\n');
            for (String w : list) report.append(w).append('\n');
        });
        Files.writeString(Path.of("target/xmlconf-report.txt"), report);
        System.out.println(report.substring(0, report.indexOf("\n==") < 0 ? report.length() : report.indexOf("\n==")));
        List<String> unexpected = new ArrayList<>();
        for (String g : new String[] {"not well formed", "well formed", "not well formed, XML 1.1", "well formed, XML 1.1"}) {
            for (String w : wrong.getOrDefault(g, List.of())) if (!KNOWN.contains(w.substring(0, w.indexOf(' ')))) unexpected.add(w);
        }
        org.junit.jupiter.api.Assertions.assertTrue(unexpected.isEmpty(), String.join("\n", unexpected));
    }

    /** Which kind of test it is; null for those that test what this reader leaves out on purpose. */
    private static String group(Case c) {
        if (c.type().equals("error")) return null;
        if (!c.edition().isEmpty() && !c.edition().contains("5")) return null;
        String entities = c.entities().equals("none") || c.entities().isEmpty() ? "" : " (external " + c.entities() + ")";
        String kind = c.type().equals("not-wf") ? "not well formed" : "well formed";
        if (c.namespace().equals("no")) kind += ", no namespaces";
        if (c.version().equals("1.1") || c.recommendation().endsWith("1.1")) kind += ", XML 1.1";
        return kind + entities;
    }

    /** Null where it is as expected; else what is not. */
    private static String check(Case c) throws Exception {
        byte[] bytes = Files.readAllBytes(c.file());
        String source = XmlBytes.decode(bytes);
        XmlTree tree;
        try {
            tree = XmlTree.parse(bytes);
        } catch (RuntimeException e) {
            return "throws " + e;
        }
        boolean broken = !tree.problems().isEmpty() || has(tree, XmlTree.RAW);
        if (c.type().equals("not-wf")) return broken ? null : "no problem found";
        if (broken) {
            if (!tree.problems().isEmpty()) {
                XmlTree.Problem p = tree.problems().get(0);
                return p.message() + " at " + p.from() + ": " + excerpt(source, p.from());
            }
            return "raw";
        }
        if (c.output() != null && Files.exists(c.output())) {
            String expected = Files.readString(c.output(), StandardCharsets.UTF_8);
            String ours = canonical(tree);
            // The second canonical form has the notations of the DOCTYPE, which the reader does not keep.
            int doctype = expected.indexOf("<!DOCTYPE");
            if (doctype >= 0) expected = expected.substring(0, doctype) + expected.substring(expected.indexOf("]>\n", doctype) + 3);
            if (!ours.equals(expected)) return "output\n  expected " + show(expected) + "\n  ours     " + show(ours);
        }
        return null;
    }

    private static String excerpt(String s, int at) {
        return show(s.substring(Math.max(0, at - 20), Math.min(s.length(), at + 20)));
    }

    private static String show(String s) {
        String t = s.length() > 300 ? s.substring(0, 300) + "..." : s;
        return t.replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t");
    }

    private static boolean has(XmlTree t, int kind) {
        for (int n = 0; n < t.size(); n++) if (t.kind(n) == kind) return true;
        return false;
    }

    /** James Clark's canonical form: no comments, no DOCTYPE, attributes in order, end tags always, few escapes. */
    static String canonical(XmlTree t) {
        StringBuilder out = new StringBuilder();
        int first = t.firstChild(0);
        boolean xml11 = first >= 0 && t.kind(first) == XmlTree.DECLARATION && "1.1".equals(t.attribute(first, "version"));
        // That of XML 1.1 has its declaration, and the control characters as references.
        if (xml11) out.append("<?xml version=\"1.1\"?>");
        for (int n = first; n >= 0; n = t.next(n)) node(t, n, out);
        if (!xml11) return out.toString();
        StringBuilder escaped = new StringBuilder();
        for (int i = 0; i < out.length(); i++) {
            char c = out.charAt(i);
            if (XmlNames.isRestricted11(c) || c == 0x85 || c == 0x2028) escaped.append("&#").append((int) c).append(';');
            else escaped.append(c);
        }
        return escaped.toString();
    }

    private static void node(XmlTree t, int n, StringBuilder out) {
        switch (t.kind(n)) {
            case XmlTree.ELEMENT -> {
                out.append('<').append(t.name(n));
                TreeMap<String, String> attributes = new TreeMap<>();
                for (int i = 0; i < t.attributeCount(n); i++) attributes.put(t.attributeName(n, i), t.attributeValue(n, i));
                attributes.forEach((k, v) -> out.append(' ').append(k).append("=\"").append(escape(v)).append('"'));
                out.append('>');
                for (int c = t.firstChild(n); c >= 0; c = t.next(c)) node(t, c, out);
                out.append("</").append(t.name(n)).append('>');
            }
            case XmlTree.TEXT, XmlTree.CDATA -> {
                if (t.parent(n) != 0) out.append(escape(t.value(n)));
            }
            case XmlTree.INSTRUCTION -> out.append("<?").append(t.name(n)).append(' ').append(t.value(n)).append("?>");
            default -> {}
        }
    }

    private static String escape(String s) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\t' -> out.append("&#9;");
                case '\n' -> out.append("&#10;");
                case '\r' -> out.append("&#13;");
                default -> out.append(c);
            }
        }
        return out.toString();
    }
}
