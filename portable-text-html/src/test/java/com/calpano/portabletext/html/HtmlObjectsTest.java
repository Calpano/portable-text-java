package com.calpano.portabletext.html;

import com.calpano.portabletext.Block;
import com.calpano.portabletext.Node;
import com.calpano.portabletext.ObjectNode;
import com.calpano.portabletext.PortableText;
import com.calpano.portabletext.Span;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static com.google.common.truth.Truth.assertThat;

class HtmlObjectsTest {

    private static ObjectNode html(String html) {
        return new ObjectNode("html", null, Map.of("html", html));
    }

    private static String resolved(Node... nodes) {
        return HtmlToPortableTextTest.read(HtmlObjects.resolve(List.of(nodes)));
    }

    @Test
    void tagsInText() {
        assertThat(resolved(Block.of("normal", Span.of("a "), html("<u>"), Span.of("b", "strong"), html("</u>"), html("<br>"), Span.of("c"))))
                .isEqualTo("[{'children':[{'text':'a '},{'marks':['strong','underline'],'text':'b'},{'text':'\\n'},{'text':'c'}]}]");
        assertThat(resolved(Block.of("h1", html("<kbd>"), Span.of("x"), html("</kbd>"), html("<!-- c -->"))))
                .isEqualTo("[{'children':[{'_type':'key','keys':['x']},{'_type':'comment','text':' c '}],'style':'h1'}]");
        // What there is nothing for stays.
        assertThat(resolved(Block.of("normal", html("<x>"), Span.of("a"), html("</x>")))).isEqualTo(
                "[{'children':[{'_type':'html','html':'<x>'},{'text':'a'},{'_type':'html','html':'</x>'}]}]");
    }

    @Test
    void tagsAroundBlocks() {
        assertThat(resolved(html("<details>\n<summary>s</summary>\n"), Block.of("normal", Span.of("a")), Block.item("bullet", 1, Span.of("b")), html("</details>")))
                .isEqualTo("[{'_type':'example','collapsible':true,'content':[{'children':[{'text':'a'}]},{'children':[{'text':'b'}],'listItem':'bullet'}],'title':'s'}]");
        assertThat(resolved(html("<div align=center>"), Block.of("h1", Span.of("a")), html("</div>"), Block.of("normal", Span.of("b"))))
                .isEqualTo("[{'children':[{'text':'a'}],'style':'h1','textAlign':'center'},{'children':[{'text':'b'}]}]");
    }

    @Test
    void inOtherObjects() {
        List<Object> content = List.of(html("<p>a<b>b</b></p>").toJson());
        assertThat(resolved(new ObjectNode("quote", null, Map.of("content", content)))).isEqualTo(
                "[{'_type':'quote','content':[{'children':[{'text':'a'},{'marks':['strong'],'text':'b'}]}]}]");
    }

    @Test
    void leavesTheRest() {
        List<Node> nodes = PortableText.parse("""
                [{"_type":"block","_key":"k","children":[{"_type":"span","_key":"s","text":"a","marks":["l"]}],
                  "markDefs":[{"_type":"link","_key":"l","href":"x"}]},{"_type":"mine","n":1,"rows":[{"_type":"row","x":[1,2]}]}]""");
        assertThat(HtmlObjects.resolve(nodes)).isEqualTo(nodes);
    }
}
