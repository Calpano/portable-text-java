package com.calpano.portabletext.html;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.Duration;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/** The tests of the sanitizer of adoc-java and ddotit-core, which this one is from. */
class HtmlSanitizerTest {

    /** Attribute values as the sanitizer writes them: always double-quoted, with {@code "} escaped. */
    private static final Pattern QUOTED_VALUE = Pattern.compile("\"[^\"]*\"");
    /** An event handler attribute anywhere inside a tag (run on the output with its quoted values removed). */
    private static final Pattern EVENT_HANDLER = Pattern.compile("<[^>]*[\\s/\"']on[a-z]+\\s*=", Pattern.CASE_INSENSITIVE);

    static Stream<String> attacks() {
        return Stream.of(
                "<script>alert(1)</script>",
                "<SCRIPT SRC=//evil.example/x.js></SCRIPT>",
                "<script>/*</script>*/alert(1)</script>",
                "<img src=x onerror=alert(1)>",
                "<img src=x OnError = 'alert(1)'>",
                "<img/src=x/onerror=alert(1)>",
                "<body onload=alert(1)>",
                "<svg onload=alert(1)>",
                "<svg><script>alert(1)</script></svg>",
                "<math><mtext><script>alert(1)</script></mtext></math>",
                "<a href=\"javascript:alert(1)\">x</a>",
                "<a href=\"JaVaScRiPt:alert(1)\">x</a>",
                "<a href=\" \t javascript:alert(1)\">x</a>",
                "<a href=\"java\tscript:alert(1)\">x</a>",
                "<a href=\"java&#x09;script:alert(1)\">x</a>",
                "<a href=\"javascript&colon;alert(1)\">x</a>",
                "<a href=\"&#106;&#97;&#118;&#97;&#115;&#99;&#114;&#105;&#112;&#116;&#58;alert(1)\">x</a>",
                "<a href=\"&#x6A&#x61&#x76&#x61&#x73&#x63&#x72&#x69&#x70&#x74&#x3A;alert(1)\">x</a>",
                "<a href=\"vbscript:msgbox(1)\">x</a>",
                "<a href=\"data:text/html,<script>alert(1)</script>\">x</a>",
                "<img src=\"data:image/svg+xml;base64,PHN2Zz48L3N2Zz4=\">",
                "<iframe src=\"https://evil.example\"></iframe>",
                "<iframe srcdoc=\"<script>alert(1)</script>\"></iframe>",
                "<object data=\"javascript:alert(1)\"></object>",
                "<embed src=\"javascript:alert(1)\">",
                "<form action=\"javascript:alert(1)\"><button>x</button></form>",
                "<button formaction=\"javascript:alert(1)\">x</button>",
                "<base href=\"javascript:/\">",
                "<meta http-equiv=\"refresh\" content=\"0;url=javascript:alert(1)\">",
                "<link rel=stylesheet href=\"javascript:alert(1)\">",
                "<style>@import 'javascript:alert(1)';</style>",
                "<div style=\"background:url(javascript:alert(1))\">x</div>",
                "<div style=\"width:expression(alert(1))\">x</div>",
                "<div style=\"background:url(java\\73 cript:alert(1))\">x</div>",
                "<details open ontoggle=alert(1)>",
                "<video><source onerror=alert(1)></video>",
                "<video poster=javascript:alert(1)></video>",
                "<a href=x onclick=alert(1)>x</a>",
                "<scr<script>ipt>alert(1)</script>",
                "<<script>script>alert(1)</script>",
                "<!--<script>alert(1)</script>-->",
                "<!--><script>alert(1)</script>-->",
                "<noscript><p title=\"</noscript><img src=x onerror=alert(1)>\"></noscript>",
                "<textarea></textarea><script>alert(1)</script>",
                "<title><script>alert(1)</script></title>",
                "<plaintext><script>alert(1)</script>",
                "<a href='x' title='\"><script>alert(1)</script>'>x</a>",
                "<p title=\"&quot;&gt;&lt;script&gt;alert(1)&lt;/script&gt;\">x</p>",
                "<img src=\"x\" onerror=\"alert(1)\"",
                "<a xlink:href=\"javascript:alert(1)\">x</a>",
                "<isindex action=javascript:alert(1) type=image>",
                "<input onfocus=alert(1) autofocus>",
                "<marquee onstart=alert(1)>",
                // Of SVG and MathML.
                "<svg><style><img src=x onerror=alert(1)></style></svg>",
                "<svg><a href=\"javascript:alert(1)\"><text>x</text></a></svg>",
                "<svg><a xlink:href=\"&#106;avascript:alert(1)\"><text>x</text></a></svg>",
                "<svg><use href=\"data:image/svg+xml,<svg id=x onload=alert(1)>#x\"/></svg>",
                "<svg><a><animate attributeName=href values=\"javascript:alert(1)\"/><text>x</text></a></svg>",
                "<svg><set attributeName=onmouseover to=alert(1)></svg>",
                "<svg><foreignObject><iframe src=x></iframe><img src=x onerror=alert(1)></foreignObject></svg>",
                "<svg><title><img src=x onerror=alert(1)></title></svg>",
                "<svg><title>&lt;/title>&lt;img src=x onerror=alert(1)></title></svg>",
                "<svg><![CDATA[</svg><img src=x onerror=alert(1)>]]></svg>",
                "<svg/onload=alert(1)>",
                "<math><maction actiontype=statusline xlink:href=javascript:alert(1)>x</maction></math>",
                "<math href=\"javascript:alert(1)\"><mi>x</mi></math>",
                "<math><annotation-xml encoding=\"text/html\"><img src=x onerror=alert(1)></annotation-xml></math>",
                "<math><mtext><table><mglyph><style><!--</style><img title=\"--&gt;&lt;img src=1 onerror=alert(1)&gt;\">",
                "<!--a--!><img src=x onerror=alert(1)>-->");
    }

    static void assertSafe(String attack, String out, boolean drawings) {
        String visible = out.replaceAll("(?s)<!--.*?-->", "");
        String lower = visible.toLowerCase(Locale.ROOT);
        String markup = QUOTED_VALUE.matcher(visible).replaceAll("\"\"");
        assertWithMessage("%s -> %s", attack, out).that(EVENT_HANDLER.matcher(markup).find()).isFalse();
        for (String forbidden : new String[] {"<script", "<iframe", "<object", "<embed", "<style", "<base", "<meta", "<link", "<form",
                "<input", "<button", "<noscript", "<textarea", "\"javascript:", "vbscript:", "data:text", "data:image/svg", "expression(",
                "srcdoc", "formaction", "foreignobject", "annotation-xml"}) {
            assertWithMessage("%s -> %s", attack, out).that(lower).doesNotContain(forbidden);
        }
        if (drawings) return;
        for (String forbidden : new String[] {"<svg", "<math", "<title", "javascript:"}) {
            assertWithMessage("%s -> %s", attack, out).that(lower).doesNotContain(forbidden);
        }
    }

    @ParameterizedTest
    @MethodSource("attacks")
    void noScriptSurvives(String attack) {
        String out = HtmlSanitizer.sanitize(attack);
        assertSafe(attack, out, false);
        assertThat(HtmlSanitizer.sanitize(out)).isEqualTo(out);
        assertSafe(attack, HtmlSanitizer.sanitize(attack, true), false);
    }

    @ParameterizedTest
    @MethodSource("attacks")
    void noScriptSurvivesPortableText(String attack) {
        for (var unknown : HtmlToPortableText.Unknown.values()) {
            var nodes = HtmlToPortableText.convert(attack, HtmlToPortableText.Options.defaults().withUnknown(unknown));
            assertSafe(attack, PortableTextToHtml.convert(nodes), true);
        }
        var object = java.util.List.of(new com.calpano.portabletext.ObjectNode("html", null, java.util.Map.of("html", attack)),
                new com.calpano.portabletext.ObjectNode("svg", null, java.util.Map.of("svg", attack)),
                new com.calpano.portabletext.ObjectNode("math", null, java.util.Map.of("notation", "mathml", "formula", attack)));
        assertSafe(attack, PortableTextToHtml.convert(object), true);
        assertSafe(attack, PortableTextToHtml.convert(HtmlObjects.resolve(object)), true);
    }

    @Test
    void keepsHarmlessHtml() {
        String html = "<div class=\"note\" id=\"n1\"><h2>Title</h2><p>Some <strong>bold</strong> and <em>em</em>, "
                + "<a href=\"https://ddot.it/spec\" title=\"Spec\" target=\"_blank\" rel=\"noopener\">a link</a>, "
                + "<a href=\"../other.adoc#x\">relative</a>, <a href=\"mailto:a@example.com\">mail</a>.</p>"
                + "<img src=\"img/a.png\" alt=\"A\" width=\"10\"><img src=\"data:image/png;base64,iVBORw0KGgo=\" alt=\"B\">"
                + "<table><tr><th colspan=\"2\">h</th></tr><tr><td>1</td><td>2</td></tr></table>"
                + "<ul><li>one</li></ul><pre><code>a &lt; b</code></pre>"
                + "<span style=\"color:red\" data-x=\"1\" aria-label=\"l\">styled</span></div>";
        assertThat(HtmlSanitizer.sanitize(html)).isEqualTo(html);
    }

    @Test
    void dropsUnknownTagsButKeepsTheirText() {
        assertThat(HtmlSanitizer.sanitize("<custom-el foo=\"1\">text</custom-el>")).isEqualTo("text");
        assertThat(HtmlSanitizer.sanitize("<form><button>Go</button></form>")).isEqualTo("Go");
    }

    @Test
    void escapesStrayLessThan() {
        assertThat(HtmlSanitizer.sanitize("a < b and 1<2")).isEqualTo("a &lt; b and 1&lt;2");
    }

    @Test
    void writesAttributesNormalized() {
        assertThat(HtmlSanitizer.sanitize("<A HREF=x.html TITLE='say \"hi\"' title=second>x</A>"))
                .isEqualTo("<a href=\"x.html\" title=\"say &quot;hi&quot;\">x</a>");
    }

    @Test
    void keepsCommentsWhenAsked() {
        assertThat(HtmlSanitizer.sanitize("a<!-- b -->c")).isEqualTo("ac");
        assertThat(HtmlSanitizer.sanitize("a<!-- b -->c", true)).isEqualTo("a<!-- b -->c");
    }

    @Test
    void isLinear() {
        String[] inputs = {
                "<".repeat(200_000), "<a ".repeat(70_000), "<a href=\"".repeat(20_000), "<!--".repeat(50_000),
                "<script>".repeat(25_000), "</".repeat(100_000), "<a b=c ".repeat(30_000), "&#".repeat(100_000),
                "<a href=\"" + "&#x6A".repeat(40_000) + "\">", "<!---->".repeat(50_000), "<svg>".repeat(50_000),
                "<svg><p>".repeat(30_000), "<b>".repeat(70_000), "<b><p>".repeat(30_000), "<a><div>".repeat(30_000),
                "<div>".repeat(50_000), "<table><b>".repeat(20_000), "<table>x".repeat(30_000), "<ul><li>".repeat(30_000),
                "<blockquote>".repeat(20_000), "a<wbr>".repeat(50_000), "<table>" + "<tr><td>x".repeat(30_000),
                "<table>" + "<tr><td colspan=1000 rowspan=9999>".repeat(1_000), "<!--x-->".repeat(30_000), "<ul>" + "<li>a<!--x-->".repeat(20_000),
        };
        for (String in : inputs) {
            assertTimeoutPreemptively(Duration.ofSeconds(8), () -> HtmlSanitizer.sanitize(in), in.substring(0, 12));
            assertTimeoutPreemptively(Duration.ofSeconds(8), () -> PortableTextToHtml.convert(HtmlToPortableText.convert(in)), in.substring(0, 12));
        }
    }
}
