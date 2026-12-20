package com.calpano.portabletext.xml;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

/** What the reader makes of a file, seen in the tree: also of broken files, which lose nothing. */
class XmlReaderTest {

    private static final String SVG = "http://www.w3.org/2000/svg";
    private static final String XLINK = "http://www.w3.org/1999/xlink";

    private static String tree(String xml) {
        return XmlTree.parse(xml).toString();
    }

    private static List<String> problems(String xml) {
        List<String> out = new ArrayList<>();
        for (XmlTree.Problem p : XmlTree.parse(xml).problems()) out.add(p.message());
        return out;
    }

    // ---- What the file says ----

    @Test
    void anElementIsItsNameItsAttributesAndWhatIsInsideIt() {
        XmlTree t = XmlTree.parse("<config name=\"app\" debug='true'><port>8080</port></config>");
        int root = t.root();
        assertThat(t.name(root)).isEqualTo("config");
        assertThat(t.attribute(root, "name")).isEqualTo("app");
        assertThat(t.attribute(root, "debug")).isEqualTo("true");
        assertThat(t.text(t.elements(root)[0])).isEqualTo("8080");
        assertThat(t.problems()).isEmpty();
    }

    @Test
    void theDoctypeGivesDefaultsForAttributes() {
        XmlTree t = XmlTree.parse("<!DOCTYPE a [<!ATTLIST a x CDATA 'one' y (p|q) #FIXED ' p ' z ID #IMPLIED>"
                + "<!ATTLIST a x CDATA 'two'>]><a z='  i  d '/>");
        int a = t.root();
        assertThat(t.attribute(a, "x")).isEqualTo("one");
        assertThat(t.attribute(a, "y")).isEqualTo("p");
        assertThat(t.attribute(a, "z")).isEqualTo("i d");
        // What the DOCTYPE gives is not in the tag: it has no width.
        assertThat(t.attributeFrom(a, 1)).isEqualTo(t.attributeTo(a, 1));
        assertThat(t.problems()).isEmpty();
    }

    @Test
    void aNameInNamespacesHasOneColonAtMost() {
        assertThat(XmlTree.parse("<a xmlns:a='u'><a:b:c/><d: :e='1'/></a>").problems().stream()
                .filter(p -> p.message().contains("no name in namespaces")).count()).isEqualTo(3);
    }

    @Test
    void parameterEntitiesInDeclarationsAreNotRead() {
        assertThat(XmlTree.parse("<!DOCTYPE a [<!ELEMENT a %content;>]><a/>").problems()).hasSize(1);
    }

    @Test
    void oneRootElementAndOneDoctype() {
        assertThat(XmlTree.parse("<!DOCTYPE a><a/> <b/>x<!DOCTYPE c>").problems()).hasSize(3);
    }

    @Test
    void charactersThatXmlDoesNotAllowAreAProblemARunAtATime() {
        XmlTree t = XmlTree.parse("<a b='\u0001'>x\u0000\u0002y\uD800z\uD83D\uDE00\uFFFE</a>\u0007");
        assertThat(t.problems().stream().map(XmlTree.Problem::message).toList()).containsAtLeast(
                "a character that XML does not allow, U+0001", "characters that XML does not allow, U+0000",
                "a character that XML does not allow, U+D800", "a character that XML does not allow, U+FFFE",
                "a character that XML does not allow, U+0007");
        assertThat(t.problems().stream().filter(p -> p.message().contains("does not allow")).count()).isEqualTo(5);
        assertThat(t.text(t.root())).isEqualTo("x\u0000\u0002y\uD800z\uD83D\uDE00\uFFFE");
    }

    @Test
    void xmlBaseIsResolvedFromTheOutermostIn() {
        XmlTree t = XmlTree.parse("<svg xml:base='http://x.example/art/'><g xml:base='icons/'><use href='../a.svg#i'/></g><image/></svg>");
        int g = t.elements(t.root())[0];
        int use = t.elements(g)[0];
        int image = t.elements(t.root())[1];
        assertThat(t.base(use, null)).isEqualTo("http://x.example/art/icons/");
        assertThat(t.resolve(use, null, t.attribute(use, "href"))).isEqualTo("http://x.example/art/a.svg#i");
        assertThat(t.base(image, "file:///d/p.svg")).isEqualTo("http://x.example/art/");
        XmlTree plain = XmlTree.parse("<svg><g xml:base='sub/'><image/></g></svg>");
        int image2 = plain.elements(plain.elements(plain.root())[0])[0];
        assertThat(plain.base(image2, "file:///d/p.svg")).isEqualTo("file:///d/sub/");
        assertThat(plain.base(plain.root(), null)).isNull();
        assertThat(plain.resolve(image2, null, "i.png")).isEqualTo("sub/i.png");
    }

    @Test
    void lessThanByAReferenceIsAllowedInAValueButNotByAnEntityOfTheDocument() {
        XmlTree t = XmlTree.parse("<a b=\"&lt;x&gt;&#60;\"/>");
        assertThat(t.attribute(t.root(), "b")).isEqualTo("<x><");
        assertThat(t.problems()).isEmpty();
        assertThat(XmlTree.parse("<!DOCTYPE a [<!ENTITY e '&#60;'>]><a b='&e;'/>").problems()).hasSize(1);
    }

    @Test
    void theDeclarationsOfTheDoctypeAreCheckedAsXmlHasThem() {
        assertThat(problems("<!DOCTYPE a [<!ELEMENT a (b|c)*><!ELEMENT b (#PCDATA|c)*><!ELEMENT c EMPTY>"
                + "<!ATTLIST a x (p|q) 'p' y NOTATION (n) #IMPLIED z CDATA #FIXED 'v'><!NOTATION n PUBLIC 'pub'>"
                + "<!ENTITY e SYSTEM 'e.xml' NDATA n><!ENTITY % p 'x'><?pi data?><!-- c -->]><a/>")).isEmpty();
        for (String wrong : new String[] {"<!ELEMENT a (b,c|d)>", "<!ELEMENT a (#PCDATA)+>", "<!ELEMENT a (b *)>",
                "<!ELEMENT a CDATA>", "<!ATTLIST a x NUMBER #IMPLIED>", "<!ATTLIST a x CDATA>", "<!ENTITY e PUBLIC 'p'>",
                "<!ENTITY e \"a&b\">", "<!NOTATION n SYSTEM>", "<!DUNNO>", "<![INCLUDE[ ]]>", "<a/>", "<?xml version='1.0'?>",
                "<!ENTITY a:b 'x'>", "<!-- a - -- b -->", "<!ENTITY e PUBLIC '[x]' 's'>"}) {
            assertWithMessage(wrong).that(problems("<!DOCTYPE a [" + wrong + "]><a/>")).isNotEmpty();
        }
    }

    @Test
    void theXmlDeclarationIsCheckedAsXmlHasIt() {
        assertThat(problems("<?xml version='1.0' encoding='UTF-8' standalone='yes'?><a/>")).isEmpty();
        for (String wrong : new String[] {"encoding='UTF-8'", "version='1.0' standalone='yes' encoding='UTF-8'", "version='2.0'",
                "version='1.0\"", "version='1.0' standalone='YES'", "version='1.0'encoding='UTF-8'", "version='1.0' x='y'",
                "version='1.0' encoding=' UTF-8'"}) {
            assertWithMessage(wrong).that(problems("<?xml " + wrong + "?><a/>")).isNotEmpty();
        }
    }

    @Test
    void whatTheContentMayNotHave() {
        assertThat(problems("<a>x]]>y</a>")).isNotEmpty();
        assertThat(problems("<a/>&#32;")).isNotEmpty();
        assertThat(problems("<![CDATA[x]]><a/>")).isNotEmpty();
        assertThat(problems("<!-- only a comment -->")).containsExactly("no root element");
        assertThat(problems("<a><!-- ends with - ---></a>")).isNotEmpty();
    }

    @Test
    void namespacesOfXmlAndXmlnsAreTheirsAlone() {
        assertThat(problems("<a xmlns:xml='http://www.w3.org/XML/1998/namespace'/>")).isEmpty();
        for (String wrong : new String[] {"xmlns:xml='u'", "xmlns:y='http://www.w3.org/XML/1998/namespace'", "xmlns:xmlns='u'",
                "xmlns:y='http://www.w3.org/2000/xmlns/'", "xmlns='http://www.w3.org/XML/1998/namespace'",
                "xmlns:p='u' xmlns:q='u' p:x='1' q:x='2'"}) {
            assertWithMessage(wrong).that(problems("<a " + wrong + "/>")).isNotEmpty();
        }
    }

    @Test
    void wrongBytesAndEncodingsAreProblems() {
        assertThat(XmlTree.parse(new byte[] {'<', 'a', '>', (byte) 0xed, (byte) 0xa0, (byte) 0x80, '<', '/', 'a', '>'}).problems())
                .hasSize(1);
        byte[] bom = {(byte) 0xef, (byte) 0xbb, (byte) 0xbf};
        byte[] latin = "<?xml version='1.0' encoding='iso-8859-1'?><a/>".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        byte[] both = new byte[bom.length + latin.length];
        System.arraycopy(bom, 0, both, 0, bom.length);
        System.arraycopy(latin, 0, both, bom.length, latin.length);
        assertThat(XmlTree.parse(both).problems()).hasSize(1);
        assertThat(XmlTree.parse(latin).problems()).isEmpty();
        assertThat(XmlTree.parse("<?xml version='1.0' encoding='UTF-16'?><a/>".getBytes(java.nio.charset.StandardCharsets.US_ASCII)).problems())
                .hasSize(1);
    }

    @Test
    void xml11HasMoreLineEndsAndControlCharactersAsReferences() {
        XmlTree t = XmlTree.parse("<?xml version='1.1'?><a\u0085b='x\u2028y'>1\u00852\r\u00853\u20284&#1;&#x85;</a>");
        int a = t.root();
        assertThat(t.problems()).isEmpty();
        assertThat(t.attribute(a, "b")).isEqualTo("x y");
        assertThat(t.text(a)).isEqualTo("1\n2\n3\n4\u0001\u0085");
        assertThat(problems("<?xml version='1.1'?><a>\u0001</a>")).containsExactly("a character that XML 1.1 allows only as a reference, U+0001");
        assertThat(problems("<?xml version='1.1'?><a>&#0;</a>")).isNotEmpty();
        // In XML 1.0, NEL is a character like others, and &#1; none.
        XmlTree ten = XmlTree.parse("<a>1\u00852</a>");
        assertThat(ten.text(ten.root())).isEqualTo("1\u00852");
        assertThat(problems("<a>&#1;</a>")).isNotEmpty();
    }

    @Test
    void namespaces11UndeclareAPrefix() {
        String xml = "<a xmlns:p='u'><b xmlns:p=''><p:c/></b><p:d/></a>";
        assertThat(problems("<?xml version='1.1'?>" + xml)).containsExactly("the prefix p is not declared");
        // In XML 1.0 the empty declaration is wrong, and the prefix keeps its namespace.
        assertThat(problems(xml)).hasSize(1);
        assertThat(problems("<?xml version='1.1'?><a xmlns:xml=''/>")).isNotEmpty();
        assertThat(problems("<?xml version='1.1'?><a xmlns:xmlns=''/>")).isNotEmpty();
    }

    @Test
    void namesEndAtUEFFFF() {
        assertThat(problems("<a\uDB7F\uDFFF/>")).isEmpty();
        assertThat(problems("<a\uDB80\uDC00/>")).isNotEmpty();
    }

    @Test
    void anEmptyElementIsEmptyWhicheverWayItWasWritten() {
        assertThat(tree("<a><b/><b></b></a>")).isEqualTo("<a>\n  <b>\n  <b>\n");
    }

    @Test
    void spacesBetweenElementsAreTextThatTheTreeCanTellFromContent() {
        XmlTree t = XmlTree.parse("<g>\n  <rect/>\n</g>");
        int space = t.firstChild(t.root());
        assertThat(t.kind(space)).isEqualTo(XmlTree.TEXT);
        assertThat(t.isIndentation(space)).isTrue();
    }

    @Test
    void aSpaceBetweenTwoWordsIsContent() {
        XmlTree t = XmlTree.parse("<text>a <tspan>b</tspan> c</text>");
        assertThat(t.text(t.root())).isEqualTo("a b c");
        assertThat(t.isIndentation(t.lastChild(t.root()))).isFalse();
    }

    @Test
    void xmlSpacePreserveKeepsEvenSpacesBetweenElements() {
        XmlTree t = XmlTree.parse("<text xml:space='preserve'><tspan>a</tspan> <tspan>b</tspan></text>");
        int space = t.children(t.root())[1];
        assertThat(t.isIndentation(space)).isFalse();
        assertThat(t.attribute(t.root(), XmlTag.XML_NAMESPACE, "space")).isEqualTo("preserve");
    }

    @Test
    void referencesAreReplacedInTextAndInAttributes() {
        XmlTree t = XmlTree.parse("<a title=\"&lt;&amp;&gt;&quot;&apos;&#65;&#x42;\">&lt;&#x1F600;&#169;</a>");
        assertThat(t.attribute(t.root(), "title")).isEqualTo("<&>\"'AB");
        assertThat(t.text(t.root())).isEqualTo("<😀©");
    }

    @Test
    void aCdataSectionIsTextAsWritten() {
        XmlTree t = XmlTree.parse("<style><![CDATA[a > b &amp; c]]></style>");
        int cdata = t.firstChild(t.root());
        assertThat(t.kind(cdata)).isEqualTo(XmlTree.CDATA);
        assertThat(t.value(cdata)).isEqualTo("a > b &amp; c");
    }

    @Test
    void theDeclarationTheDoctypeCommentsAndInstructions() {
        String xml = "<?xml version=\"1.0\" encoding='UTF-8' standalone=\"no\"?>\n"
                + "<!DOCTYPE svg PUBLIC \"-//W3C//DTD SVG 1.1//EN\" \"http://www.w3.org/Graphics/SVG/1.1/DTD/svg11.dtd\">\n"
                + "<?xml-stylesheet href=\"a.css\" type=\"text/css\"?>\n<!-- made by hand --><svg/>";
        XmlTree t = XmlTree.parse(xml);
        int[] top = t.children(0);
        assertThat(t.kind(top[0])).isEqualTo(XmlTree.DECLARATION);
        assertThat(t.attribute(top[0], "encoding")).isEqualTo("UTF-8");
        assertThat(t.attribute(top[0], "standalone")).isEqualTo("no");
        assertThat(t.kind(top[2])).isEqualTo(XmlTree.DOCTYPE);
        assertThat(t.name(top[2])).isEqualTo("svg");
        assertThat(t.attribute(top[2], "publicId")).isEqualTo("-//W3C//DTD SVG 1.1//EN");
        assertThat(t.attribute(top[2], "systemId")).isEqualTo("http://www.w3.org/Graphics/SVG/1.1/DTD/svg11.dtd");
        assertThat(t.kind(top[4])).isEqualTo(XmlTree.INSTRUCTION);
        assertThat(t.name(top[4])).isEqualTo("xml-stylesheet");
        assertThat(t.value(top[4])).isEqualTo("href=\"a.css\" type=\"text/css\"");
        assertThat(t.value(top[6])).isEqualTo(" made by hand ");
        assertThat(t.problems()).isEmpty();
    }

    @Test
    void lineEndsAreLineFeedsAndInAttributesSpaces() {
        XmlTree t = XmlTree.parse("<a d='M0 0\r\nL1\t1&#10;'>x\r\ny\rz</a>");
        assertThat(t.attribute(t.root(), "d")).isEqualTo("M0 0 L1 1\n");
        assertThat(t.text(t.root())).isEqualTo("x\ny\nz");
    }

    // ---- Namespaces ----

    @Test
    void namespacesAreFoundForElementsAndAttributes() {
        XmlTree t = XmlTree.parse("<svg xmlns='" + SVG + "' xmlns:xlink='" + XLINK + "'><use xlink:href='#a' x='1'/></svg>");
        int use = t.elements(t.root())[0];
        assertThat(t.namespace(use)).isEqualTo(SVG);
        assertThat(t.is(use, SVG, "use")).isTrue();
        assertThat(t.attribute(use, XLINK, "href")).isEqualTo("#a");
        assertThat(t.attributeNamespace(use, 1)).isNull();
        assertThat(t.attributeNamespace(t.root(), 0)).isEqualTo(XmlTag.XMLNS_NAMESPACE);
    }

    @Test
    void aPrefixedRootIsInItsNamespace() {
        XmlTree t = XmlTree.parse("<svg:svg xmlns:svg='" + SVG + "'><svg:rect/></svg:svg>");
        assertThat(t.is(t.elements(t.root())[0], SVG, "rect")).isTrue();
        assertThat(t.prefix(t.root())).isEqualTo("svg");
    }

    @Test
    void aNamespaceHoldsOnlyWithinTheElementThatDeclaresIt() {
        XmlTree t = XmlTree.parse("<a><b xmlns='urn:x'><c/></b><d/></a>");
        int[] in = t.elements(t.root());
        assertThat(t.namespace(t.elements(in[0])[0])).isEqualTo("urn:x");
        assertThat(t.namespace(in[1])).isNull();
        assertThat(t.namespace(t.root())).isNull();
    }

    @Test
    void anEmptyDefaultNamespaceUndoesIt() {
        XmlTree t = XmlTree.parse("<a xmlns='urn:x'><b xmlns=''/></a>");
        assertThat(t.namespace(t.elements(t.root())[0])).isNull();
    }

    @Test
    void aPrefixThatIsNotDeclaredIsAProblemAndNoNamespace() {
        XmlTree t = XmlTree.parse("<sodipodi:namedview inkscape:zoom='1'/>");
        assertThat(t.namespace(t.root())).isNull();
        assertThat(problems("<sodipodi:namedview inkscape:zoom='1'/>"))
                .containsExactly("the prefix sodipodi is not declared", "the prefix inkscape is not declared");
    }

    // ---- Entities ----

    @Test
    void entitiesDeclaredInTheDoctypeAreReplaced() {
        // As Adobe Illustrator writes them.
        String xml = "<!DOCTYPE svg [\n<!ENTITY ns_svg \"http://www.w3.org/2000/svg\">\n<!ENTITY st0 'fill:#FFF;'>\n]>\n"
                + "<svg xmlns=\"&ns_svg;\"><path style=\"&st0;\"/>&st0;</svg>";
        XmlTree t = XmlTree.parse(xml);
        assertThat(t.namespace(t.root())).isEqualTo(SVG);
        assertThat(t.attribute(t.elements(t.root())[0], "style")).isEqualTo("fill:#FFF;");
        assertThat(t.text(t.root())).isEqualTo("fill:#FFF;");
        assertThat(t.problems()).isEmpty();
    }

    @Test
    void entitiesWithElementsInThemAreReadWhereTheyAreUsed() {
        String xml = "<!DOCTYPE svg [<!ENTITY Rect \"<rect id='r' width='20'/><use href='#r'/>\">]>"
                + "<svg><g>&Rect;</g><g>&Rect;</g></svg>";
        assertThat(tree(xml)).isEqualTo("<!DOCTYPE svg [<!ENTITY Rect \"<rect id='r' width='20'/><use href='#r'/>\">]>\n"
                + "<svg>\n  <g>\n    <rect id=\"r\" width=\"20\">\n    <use href=\"#r\">\n"
                + "  <g>\n    <rect id=\"r\" width=\"20\">\n    <use href=\"#r\">\n");
    }

    @Test
    void entitiesInEntitiesAndReferencesToCharacters() {
        String xml = "<!DOCTYPE a [<!ENTITY b 'B&c;'><!ENTITY c \"&#67;\"><!ENTITY lt2 '&#38;#60;'>]><a>&b;&lt2;</a>";
        assertThat(XmlTree.parse(xml).text(XmlTree.parse(xml).root())).isEqualTo("BC<");
    }

    @Test
    void anEntityThatIsNotDeclaredStaysAsWritten() {
        XmlTree t = XmlTree.parse("<a>&nbsp;x&product;</a>");
        assertThat(t.text(t.root())).isEqualTo("&nbsp;x&product;");
        assertThat(problems("<a>&nbsp;</a>")).containsExactly("&nbsp; is not declared");
    }

    @Test
    void anExternalEntityIsNotRead() {
        String xml = "<!DOCTYPE a [<!ENTITY x SYSTEM 'file:///etc/passwd'>]><a>&x;</a>";
        XmlTree t = XmlTree.parse(xml);
        assertThat(t.text(t.root())).isEqualTo("&x;");
        assertThat(problems(xml)).containsExactly("&x; is in a file of its own, which is not read");
    }

    @Test
    void anEntityThatStandsForItselfIsNotRead() {
        String xml = "<!DOCTYPE a [<!ENTITY x '&y;'><!ENTITY y '&x;'>]><a>&x;</a>";
        assertThat(XmlTree.parse(xml).text(XmlTree.parse(xml).root())).isEqualTo("&x;");
    }

    @Test
    void entitiesThatGrowTooMuchAreNotRead() {
        StringBuilder xml = new StringBuilder("<!DOCTYPE a [<!ENTITY e0 'aaaaaaaaaa'>");
        for (int i = 1; i < 10; i++) {
            xml.append("<!ENTITY e").append(i).append(" '");
            for (int k = 0; k < 10; k++) xml.append("&e").append(i - 1).append(';');
            xml.append("'>");
        }
        xml.append("]><a>&e9;</a>");
        XmlTree t = XmlTree.parse(xml.toString());
        assertThat(t.text(t.root()).length()).isLessThan(XmlReader.MOST_EXPANDED + 100);
        assertThat(problems(xml.toString())).isNotEmpty();
    }

    @Test
    void aBareAmpersandIsText() {
        XmlTree t = XmlTree.parse("<a>Tom & Jerry &x</a>");
        assertThat(t.text(t.root())).isEqualTo("Tom & Jerry &x");
    }

    // ---- Broken files lose nothing ----

    @Test
    void anUnterminatedCommentIsRaw() {
        assertThat(tree("<a/><!-- no end")).isEqualTo("<a>\nRAW (a comment without -->) \"<!-- no end\"\n");
    }

    @Test
    void anUnterminatedCdataSectionIsRaw() {
        assertThat(tree("<a><![CDATA[x</a>")).isEqualTo("<a>\n  RAW (CDATA without ]]>) \"<![CDATA[x</a>\"\n");
    }

    @Test
    void anEndTagClosesTheElementsStillOpenInIt() {
        assertThat(tree("<a><b></a>")).isEqualTo("<a>\n  <b>\n");
        assertThat(problems("<a><b></a>")).containsExactly("<b> is not closed");
    }

    @Test
    void anEndTagThatClosesNothingIsRawWhereItIs() {
        assertThat(tree("<a><b></x></b></a>")).isEqualTo("<a>\n  <b>\n    RAW (</x> closes no element that is open) \"</x>\"\n");
    }

    @Test
    void elementsThatAreNotClosedEndWithTheFile() {
        assertThat(tree("<a><b>x")).isEqualTo("<a>\n  <b>\n    \"x\"\n");
    }

    @Test
    void aTagThatDoesNotEndIsRaw() {
        assertThat(tree("<a><b x='1'</a>")).contains("RAW (a tag that does not end)");
    }

    @Test
    void htmlHabitsAreReadWithAProblem() {
        XmlTree t = XmlTree.parse("<input disabled value=x>");
        assertThat(t.attribute(t.root(), "disabled")).isEqualTo("");
        assertThat(t.attribute(t.root(), "value")).isEqualTo("x");
        assertThat(problems("<input disabled value=x/>")).containsExactly("disabled has no value", "a value without quotes");
    }

    @Test
    void aBareAngleBracketIsText() {
        XmlTree t = XmlTree.parse("<a>1 < 2</a>");
        assertThat(t.text(t.root())).isEqualTo("1 < 2");
    }

    @Test
    void everyNodeSaysWhereItIs() {
        String xml = "<a>\n  <b x='1'/>\n  <!-- c -->\n</a>";
        XmlTree t = XmlTree.parse(xml);
        int b = t.elements(t.root())[0];
        assertThat(t.line(b)).isEqualTo(2);
        assertThat(xml.substring(t.from(b), t.to(b))).isEqualTo("<b x='1'/>");
        assertThat(xml.substring(t.attributeFrom(b, 0), t.attributeTo(b, 0))).isEqualTo("x='1'");
        assertThat(xml.substring(t.from(t.root()), t.to(t.root()))).isEqualTo(xml);
    }

    @Test
    void declaresXml() {
        assertThat(XmlReader.declaresXml("<?xml version=\"1.0\"?>")).isTrue();
        assertThat(XmlReader.declaresXml("﻿<?xml version=\"1.0\"?>")).isTrue();
        assertThat(XmlReader.declaresXml("<?xml-stylesheet href='a'?>")).isFalse();
        assertThat(XmlReader.declaresXml(" <?xml version=\"1.0\"?>")).isFalse();
    }

    // ---- Bytes ----

    @Test
    void bytesAreReadAsTheFileSays() {
        String text = "<?xml version='1.0'?><a>é€😀</a>";
        assertThat(XmlBytes.decode(text.getBytes(StandardCharsets.UTF_8))).isEqualTo(text);
        assertThat(XmlBytes.decode(bom(new byte[] {(byte) 0xef, (byte) 0xbb, (byte) 0xbf}, text.getBytes(StandardCharsets.UTF_8)))).isEqualTo(text);
        assertThat(XmlBytes.decode(text.getBytes(StandardCharsets.UTF_16BE))).isEqualTo(text);
        assertThat(XmlBytes.decode(bom(new byte[] {(byte) 0xff, (byte) 0xfe}, text.getBytes(StandardCharsets.UTF_16LE)))).isEqualTo(text);
        String latin = "<?xml version='1.0' encoding='ISO-8859-1'?><a>é</a>";
        assertThat(XmlBytes.decode(latin.getBytes(StandardCharsets.ISO_8859_1))).isEqualTo(latin);
        String windows = "<?xml version=\"1.0\" encoding=\"windows-1252\"?><a>€“”</a>";
        assertThat(XmlBytes.decode(windows.getBytes(java.nio.charset.Charset.forName("windows-1252")))).isEqualTo(windows);
        String cyrillic = "<?xml version=\"1.0\" encoding=\"Windows-1251\"?><a>Привет мир ЁёЂ№</a>";
        assertThat(XmlBytes.decode(cyrillic.getBytes(java.nio.charset.Charset.forName("windows-1251")))).isEqualTo(cyrillic);
    }

    @Test
    void wrongBytesAreReplacementCharacters() {
        assertThat(XmlBytes.decode(new byte[] {'<', 'a', '>', (byte) 0xc3, '<', '/', 'a', '>', (byte) 0xf0, (byte) 0x9f})).isEqualTo("<a>�</a>�");
        assertThat(XmlBytes.decode(new byte[] {(byte) 0xed, (byte) 0xa0, (byte) 0x80})).isEqualTo("�");
    }

    private static byte[] bom(byte[] bom, byte[] rest) {
        byte[] out = new byte[bom.length + rest.length];
        System.arraycopy(bom, 0, out, 0, bom.length);
        System.arraycopy(rest, 0, out, bom.length, rest.length);
        return out;
    }
}
