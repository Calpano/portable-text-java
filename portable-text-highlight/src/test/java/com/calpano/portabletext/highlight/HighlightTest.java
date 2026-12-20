package com.calpano.portabletext.highlight;

import com.calpano.portabletext.Block;
import com.calpano.portabletext.Node;
import com.calpano.portabletext.ObjectNode;
import com.calpano.portabletext.ObjectNodes;
import com.calpano.portabletext.PortableText;
import com.calpano.portabletext.highlight.Highlighter.Token;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static com.google.common.truth.Truth.assertThat;

class HighlightTest {

    /** Knows one language, {@code x}, with one keyword, {@code if}. */
    private static final Highlighter HIGHLIGHTER = (code, language) -> {
        if (!language.equals("x")) return null;
        List<List<Token>> out = new ArrayList<>();
        for (String line : code.split("\n", -1)) {
            List<Token> tokens = new ArrayList<>();
            if (line.startsWith("if")) tokens.add(new Token("k", "if"));
            String rest = line.startsWith("if") ? line.substring(2) : line;
            if (!rest.isEmpty()) tokens.add(new Token(null, rest));
            out.add(tokens);
        }
        return out;
    };

    private static List<Node> read(String json) {
        return PortableText.parse(json.replace('\'', '"'));
    }

    @Test
    void codeGetsItsColoursAsMarksNextToIt() {
        List<Node> out = Highlight.apply(read("[{'_type':'code','language':'x','code':'if a // <1>\\n\\nb'}]"), HIGHLIGHTER);
        assertThat(PortableText.write(out)).isEqualTo(PortableText.write(read("""
                [{'_type':'code','language':'x','code':'if a // <1>\\n\\nb','highlighted':[{'_type':'block','style':'normal','children':[
                  {'_type':'span','text':'if','marks':['code-keyword']},
                  {'_type':'span','text':' a','marks':[]},
                  {'_type':'span','text':' // <1>\\n','marks':[]},
                  {'_type':'span','text':'\\n','marks':[]},
                  {'_type':'span','text':'b','marks':[]}],'markDefs':[]}]}]""")));
        assertThat(PortableText.toPlainText(Highlight.of((ObjectNode) out.get(0)))).isEqualTo("if a // <1>\n\nb");
    }

    @Test
    void whatCannotBeColouredStaysAsItIs() {
        List<Node> in = read("[{'_type':'code','language':'y','code':'if'},{'_type':'code','code':'if'},{'_type':'image','src':'a.png'}]");
        assertThat(Highlight.apply(in, HIGHLIGHTER)).isEqualTo(in);
        assertThat(Highlight.apply(read("[{'_type':'code','language':'x','code':'if'}]"), (c, l) -> List.of(List.of(new Token("k", "other")))))
                .isEqualTo(read("[{'_type':'code','language':'x','code':'if'}]"));
    }

    @Test
    void coloursOfCodeThatWasChangedSinceAreNotUsed() {
        ObjectNode code = (ObjectNode) Highlight.apply(read("[{'_type':'code','language':'x','code':'if'}]"), HIGHLIGHTER).get(0);
        assertThat(Highlight.of(code)).isNotNull();
        assertThat(Highlight.of(code.with("code", "if not"))).isNull();
    }

    @Test
    void objectsAreReplacedWhereverTheyAre() {
        String json = """
                [{'_type':'block','listItem':'bullet','level':1,'children':[{'_type':'note','content':[@]}],'content':[@]},
                 {'_type':'table','rows':[{'_type':'row','cells':[{'_type':'cell','value':[@]}]}]},
                 @]""";
        List<Node> out = ObjectNodes.replace(read(json.replace("@", "{'_type':'code','code':'a'}")),
                o -> o.type().equals("code") ? new ObjectNode("image", o.key(), java.util.Map.of("src", "a.svg")) : o);
        assertThat(PortableText.write(out)).isEqualTo(PortableText.write(read(json.replace("@", "{'_type':'image','src':'a.svg'}"))));
    }

    @Test
    void calloutsAreAtTheEndOfALineBehindACommentOrNot() {
        assertThat(Callouts.lines("a // <1>\nb <2> <13>  \n# <3>\nx<4>y\n<>\n<.>")).containsExactly(
                new Callouts.Line("a", List.of("1")), new Callouts.Line("b", List.of("2", "13")), new Callouts.Line("", List.of("3")),
                new Callouts.Line("x<4>y", null), new Callouts.Line("<>", null), new Callouts.Line("", List.of())).inOrder();
    }

    @Test
    void aBlockWithoutObjectsIsTheSame() {
        List<Node> in = List.of(Block.of("h2", com.calpano.portabletext.Span.of("a", "strong")));
        assertThat(ObjectNodes.replace(in, o -> null)).isEqualTo(in);
    }
}
