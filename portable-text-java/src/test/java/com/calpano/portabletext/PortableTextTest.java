package com.calpano.portabletext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PortableTextTest {

    /** The first example of the specification. */
    private static final String EXAMPLE = """
            {"style": "normal", "_type": "block",
             "children": [{"_type": "span", "marks": ["a-key", "emphasis"], "text": "some text"}],
             "markDefs": [{"_key": "a-key", "_type": "markType", "extraData": "some data"}]}""";

    @Test
    @DisplayName("the example of the specification")
    void example() {
        Block block = (Block) PortableText.parse(EXAMPLE).getFirst();
        assertThat(block.style()).isEqualTo("normal");
        assertThat(block.children()).containsExactly(Span.of("some text", "a-key", "emphasis"));
        assertThat(block.markDef("a-key")).isEqualTo(new ObjectNode("markType", "a-key", Map.of("extraData", "some data")));
        assertThat(block.markDef("emphasis")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        EXAMPLE,
        "{\"_type\":\"block\",\"children\":[]}",
        "{\"_type\":\"block\",\"_key\":\"k\",\"style\":\"h1\",\"children\":[{\"_type\":\"span\",\"text\":\"a\"}],\"x\":{\"y\":[1,2.50,null,true]}}",
        "{\"_type\":\"block\",\"listItem\":\"square\",\"level\":3,\"children\":[{\"_type\":\"image\",\"_key\":\"i\",\"asset\":{\"_ref\":\"r\"}}]}",
        "{\"_type\":\"custom\",\"children\":[{\"_type\":\"span\",\"text\":\"\"}],\"markDefs\":[]}",
        "{\"_type\":\"code\",\"language\":\"javascript\",\"code\":\"console.log(\\\"hello world\\\");\"}",
        // None of these is what its type says, and none is lost.
        "{\"_type\":\"span\",\"text\":1}",
        "{\"_type\":\"span\",\"text\":\"a\",\"marks\":[1]}",
        "{\"_type\":\"block\",\"children\":[1]}",
        "{\"_type\":\"block\",\"children\":[],\"level\":1.5}",
        "{\"_type\":\"block\",\"_key\":7,\"children\":[]}"})
    @DisplayName("what is read is written again")
    void thereAndBack(String json) {
        assertThat(Json.parse(Json.write(PortableText.parse(json).getFirst()))).isEqualTo(Json.parse(json));
    }

    @Test
    @DisplayName("the example file of the specification")
    void exampleFile() throws IOException {
        try (var in = getClass().getResourceAsStream("/withLink.json")) {
            String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            List<Node> nodes = PortableText.parse(json);
            Object value = Json.parse(json);
            assertThat(Json.parse(PortableText.writePretty(nodes))).isEqualTo(value instanceof List<?> ? value : List.of(value));
            assertThat(nodes).hasOnlyElementsOfType(Block.class);
        }
    }

    @Test
    void malformed() {
        assertThatThrownBy(() -> PortableText.parse("[{\"x\":1}]")).hasMessageContaining("_type");
        for (String bad : List.of("", "[", "{\"a\"}", "01", "\"a", "nul", "[1,]", "{} x", "\"\\x\"", "[".repeat(1000))) {
            assertThatThrownBy(() -> Json.parse(bad)).as(bad).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void json() {
        assertThat(Json.parse(" [1, -2.5e1, 0.10, 12345678901234567890, \"\\u00e4\\n\\ud83d\\ude00\"] ")).isEqualTo(
                List.of(1L, -25L, new BigDecimal("0.1"), new BigDecimal("12345678901234567890"), "ä\n😀"));
        assertThat(Json.write(new ObjectNode("a", null, Map.of("x", "\u0001\ud800<"))))
                .isEqualTo("{\"_type\":\"a\",\"x\":\"\\u0001\\ud800<\"}");
        assertThat(new ObjectNode("a", null, Map.of("n", 1)).fields()).isEqualTo(Map.of("n", 1L));
    }

    @Test
    void plainText() {
        Block a = Block.of("normal", Span.of("Hello "), Span.of("world", "strong"));
        Block b = Block.of("h1", Span.of("a"), new ObjectNode("image", null, Map.of()), Span.of("b"));
        assertThat(PortableText.toPlainText(List.of(a, new ObjectNode("image", null, Map.of()), b)))
                .isEqualTo("Hello world\n\na b");
    }

    @Test
    @DisplayName("keys are no difference, but what they stand for is")
    void withoutKeys() {
        Object a = PortableText.withoutKeys(PortableText.parse(EXAMPLE));
        assertThat(PortableText.withoutKeys(PortableText.parse(EXAMPLE.replace("a-key", "other")))).isEqualTo(a);
        assertThat(PortableText.withoutKeys(PortableText.parse(EXAMPLE.replace("some data", "else")))).isNotEqualTo(a);
    }

    @Test
    void keys() {
        Keys keys = new Keys(() -> "k");
        keys.reserve(List.of("k-2"));
        assertThat(List.of(keys.get(), keys.get(), keys.get())).containsExactly("k", "k-3", "k-4");
        assertThat(new Keys(null).get()).matches("[0-9a-f]{12}");
    }

    private static String marks(List<MarksTree> nodes) {
        StringBuilder out = new StringBuilder();
        for (MarksTree node : nodes) {
            switch (node) {
                case MarksTree.Text text -> out.append(text.text());
                case MarksTree.Inline inline -> out.append('<').append(inline.object().type()).append('>');
                case MarksTree.Marked marked ->
                        out.append(marked.type()).append('(').append(marks(marked.children())).append(')');
            }
        }
        return out.toString();
    }

    @Test
    @DisplayName("what has marks in common is marked together")
    void marksTree() {
        Block block = Block.of("normal", Span.of("contains ", "strong"), Span.of("a link", "strong", "l"),
                Span.of(" and bold", "strong"), Span.of(" x", "em"), new ObjectNode("image", null, Map.of()),
                Span.of("y", "em", "code"));
        ObjectNode link = new ObjectNode("link", "l", Map.of());
        assertThat(marks(MarksTree.of(block.withMarkDefs(List.of(link)))))
                .isEqualTo("strong(contains link(a link) and bold)em( x)<image>em(code(y))");
    }

    private static String lists(List<? extends ListTree> nodes) {
        List<String> out = new ArrayList<>();
        for (ListTree node : nodes) {
            out.add(switch (node) {
                case ListTree.Single single -> single.node().type();
                case ListTree.Items items -> items.kind() + items.level() + items.items().stream().map(item ->
                        (item.block() == null ? "-" : PortableText.toPlainText(item.block())) + lists(item.lists())).toList();
            });
        }
        return out.isEmpty() ? "" : out.toString();
    }

    @Test
    void listTree() {
        assertThat(lists(ListTree.of(List.of(
                        Block.item("bullet", 1, Span.of("a")),
                        Block.item("number", 2, Span.of("b")),
                        Block.item("bullet", 2, Span.of("c")),
                        Block.item("bullet", 1, Span.of("d")),
                        Block.of("normal", Span.of("e")),
                        Block.item("bullet", 2, Span.of("f")),
                        Block.item("number", 1, Span.of("g"))))))
                .isEqualTo("[bullet1[a[number2[b], bullet2[c]], d], block, bullet1[-[bullet2[f]]], number1[g]]");
    }

    @Test
    void validator() {
        Schema schema = Schema.empty().withStyles("normal").withLists("bullet").withDecorators("strong")
                .withAnnotations(Schema.Type.of("link", Schema.Field.string("href")))
                .withBlockObjects(Schema.Type.of("box", Schema.Field.array("content", Schema.Type.of("block"))));
        String good = """
                [{"_type":"block","style":"normal","listItem":"bullet","level":1,
                  "children":[{"_type":"span","text":"a","marks":["strong","l"]}],
                  "markDefs":[{"_type":"link","_key":"l","href":"x"}]},
                 {"_type":"box","content":[{"_type":"block","children":[]}]}]""";
        assertThat(Validator.validate(PortableText.parse(good), schema)).isEmpty();
        String bad = """
                [{"_type":"block","_key":"a","style":"h9","listItem":"x","level":0,"y":1,
                  "children":[{"_type":"span","text":"a","marks":["gone"]},{"_type":"span"},{"_type":"image"}],
                  "markDefs":[{"_type":"link","_key":"l","href":1},{"_type":"z","_key":"m"}]},
                 {"_type":"span","text":""}, {"_type":"block","_key":"a"},
                 {"_type":"box","content":[{"_type":"image"}],"more":1}]""";
        assertThat(Validator.validate(PortableText.parse(bad), schema)).extracting(Validator.Problem::toString).containsExactly(
                "[]: the key a is there twice",
                "[0]: the level is below 1",
                "[0]: the schema has no style h9",
                "[0]: the schema has no list x",
                "[0]: the schema has no block field y",
                "[0].markDefs[0].href: this is not of the kind string",
                "[0].markDefs[1]: the schema has no annotation z",
                "[0].children[0]: the mark gone is neither a decorator nor defined",
                "[0].children[1]: a span is malformed",
                "[0].children[2]: the schema has no inline object image",
                "[1]: a span is outside a block",
                "[2]: a block is malformed",
                "[3].content[0]: the schema does not allow image here",
                "[3]: the schema has no field more of box");
        assertThat(Validator.validate(PortableText.parse(bad), null)).hasSize(5);
    }
}
