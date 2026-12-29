package com.calpano.portabletext.html;

import com.calpano.portabletext.Block;
import com.calpano.portabletext.Node;
import com.calpano.portabletext.ObjectNode;
import com.calpano.portabletext.PortableText;
import com.calpano.portabletext.Span;
import com.calpano.portabletext.html.PortableTextToHtml.Html;
import com.calpano.portabletext.html.PortableTextToHtml.Options;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.google.common.truth.Truth.assertThat;

class PortableTextToHtmlTest {

    private static final Options OPTIONS = Options.defaults();

    private static String write(Options options, Node... nodes) {
        return PortableTextToHtml.convert(List.of(nodes), options);
    }

    @Test
    void html() {
        ObjectNode html = new ObjectNode("html", null, Map.of("html", "<p onclick=x>a</p><script>b</script>"));
        assertThat(write(OPTIONS, html)).isEqualTo("<p>a</p>\n");
        assertThat(write(OPTIONS.withHtml(Html.RAW), html)).isEqualTo("<p onclick=x>a</p><script>b</script>\n");
        assertThat(write(OPTIONS.withHtml(Html.ESCAPED), html)).startsWith("&lt;p onclick=x&gt;a");
        assertThat(write(OPTIONS.withHtml(Html.SKIP), html)).isEqualTo("\n");
    }

    @Test
    void addresses() {
        List<Node> link = PortableText.parse("""
                [{"_type":"block","children":[{"_type":"span","text":"a","marks":["l"]}],
                  "markDefs":[{"_type":"link","_key":"l","href":"javascript:b"}]}]""");
        List<Loss> losses = new ArrayList<>();
        assertThat(PortableTextToHtml.convert(link, OPTIONS.withOnLoss(losses::add))).isEqualTo("<p><a>a</a></p>\n");
        assertThat(losses).containsExactly(new Loss(Loss.Kind.UNSAFE_ADDRESS, "javascript:b"));
        assertThat(PortableTextToHtml.convert(link, OPTIONS.withAnyAddress(true))).isEqualTo("<p><a href=\"javascript:b\">a</a></p>\n");
    }

    @Test
    void whatItDoesNotKnow() {
        List<Loss> losses = new ArrayList<>();
        assertThat(write(OPTIONS.withOnLoss(losses::add), Block.of("lead", Span.of("a", "loud"), new ObjectNode("chart", null, Map.of()))))
                .isEqualTo("<p>a</p>\n");
        assertThat(losses).containsExactly(new Loss(Loss.Kind.UNWRAPPED, "lead"), new Loss(Loss.Kind.UNWRAPPED, "loud"), new Loss(Loss.Kind.DROPPED, "chart"));
        assertThat(write(OPTIONS.withRenderer("loud", (o, content) -> "<big>" + content + "</big>"), Block.of("normal", Span.of("a<", "loud"))))
                .isEqualTo("<p><big>a&lt;</big></p>\n");
    }

    @Test
    void whatAsciiDocHas() {
        Map<String, Object> content = Map.of("title", "t", "tone", "tip", "content", List.of(Block.of("normal", Span.of("a")).toJson()));
        assertThat(write(OPTIONS, new ObjectNode("callout", null, content))).isEqualTo("<div class=\"callout tip\">\n<p><strong>t</strong></p>\n<p>a</p>\n</div>\n");
        assertThat(write(OPTIONS, Block.of("normal", new ObjectNode("math", null, Map.of("notation", "latexmath", "formula", "a<b"))))).isEqualTo("<p>\\(a&lt;b\\)</p>\n");
        assertThat(write(OPTIONS, Block.of("normal", new ObjectNode("image", null, Map.of("src", "a", "link", "b"))))).isEqualTo("<p><a href=\"b\"><img src=\"a\" alt=\"\"></a></p>\n");
    }

    @Test
    void highlightedCode() {
        ObjectNode code = new ObjectNode("code", null, Map.of("language", "java", "code", "int x",
                "highlighted", List.of(Block.of("normal", Span.of("int", "code-keyword"), Span.of(" x")).toJson())));
        assertThat(write(OPTIONS, code)).isEqualTo("<pre><code class=\"language-java\"><span class=\"code-keyword\">int</span> x\n</code></pre>\n");
        // Changed since.
        assertThat(write(OPTIONS, code.with("code", "int y"))).isEqualTo("<pre><code class=\"language-java\">int y\n</code></pre>\n");
    }
}
