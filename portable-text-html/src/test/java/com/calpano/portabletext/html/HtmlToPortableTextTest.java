package com.calpano.portabletext.html;

import com.calpano.portabletext.Json;
import com.calpano.portabletext.Keys;
import com.calpano.portabletext.Node;
import com.calpano.portabletext.PortableText;
import com.calpano.portabletext.html.HtmlToPortableText.Options;
import com.calpano.portabletext.html.HtmlToPortableText.Unknown;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

class HtmlToPortableTextTest {

    private static final Options OPTIONS = Options.defaults().withKeys(Keys.counting());

    /** JSON without keys, with single quotes, and without what a block has anyway. */
    private static String read(String html) {
        return read(HtmlToPortableText.convert(html, OPTIONS));
    }

    static String read(List<Node> nodes) {
        return Json.write(PortableText.withoutKeys(nodes)).replace("\"", "'")
                .replace("'_type':'block',", "").replace("'markDefs':[],", "").replace("'marks':[],", "").replace("'_type':'span',", "")
                .replace(",'style':'normal'", "").replace("'level':1,", "");
    }

    @Test
    void textAndMarks() {
        assertThat(read("<p>a <b>b</b> <i>c</i></p>")).isEqualTo(
                "[{'children':[{'text':'a '},{'marks':['strong'],'text':'b'},{'text':' '},{'marks':['em'],'text':'c'}]}]");
        assertThat(read("<code>a</code><u>b</u><del>c</del><mark>d</mark><sub>e</sub><sup>f</sup>")).isEqualTo(
                "[{'children':[{'marks':['code'],'text':'a'},{'marks':['underline'],'text':'b'},{'marks':['strike-through'],'text':'c'},"
                        + "{'marks':['highlight'],'text':'d'},{'marks':['subscript'],'text':'e'},{'marks':['superscript'],'text':'f'}]}]");
        assertThat(read("<h2 id=x>a</h2>b")).isEqualTo("[{'anchor':'x','children':[{'text':'a'}],'style':'h2'},{'children':[{'text':'b'}]}]");
        assertThat(read("<p align=center>a</p><center>b</center><p style='text-align: right'>c</p>")).isEqualTo(
                "[{'children':[{'text':'a'}],'textAlign':'center'},{'children':[{'text':'b'}],'textAlign':'center'},{'children':[{'text':'c'}],'textAlign':'right'}]");
    }

    @Test
    void wrongNesting() {
        assertThat(read("<b>a<i>b</b>c</i>")).isEqualTo(
                "[{'children':[{'marks':['strong'],'text':'a'},{'marks':['em','strong'],'text':'b'},{'marks':['em'],'text':'c'}]}]");
        assertThat(read("<b><p>a</b>b</p>")).isEqualTo("[{'children':[{'marks':['strong'],'text':'a'},{'text':'b'}]}]");
        assertThat(read("<ul><li>a<li>b</ul>")).isEqualTo("[{'children':[{'text':'a'}],'listItem':'bullet','level':1},{'children':[{'text':'b'}],'listItem':'bullet','level':1}]"
                .replace("'listItem':'bullet','level':1", "'level':1,'listItem':'bullet'").replace("'level':1,", ""));
    }

    @Test
    void spaces() {
        assertThat(read("<p> a \n b <b> c </b> d </p>")).isEqualTo("[{'children':[{'text':'a b '},{'marks':['strong'],'text':'c '},{'text':'d'}]}]");
        assertThat(read("<p>a <br> b&nbsp;c<br></p>")).isEqualTo("[{'children':[{'text':'a\\nb\u00a0c'}]}]");
        assertThat(read("<div> <p> </p> <br> </div>")).isEqualTo("[]");
    }

    @Test
    void links() {
        assertThat(read("<a href=x title=t>a <b>b</b></a>")).isEqualTo("[{'children':[{'marks':['@1{\\'_type\\':\\'link\\',\\'href\\':\\'x\\',\\'title\\':\\'t\\'}'],'text':'a '},"
                .replace("\\'", "\\'") + "{'marks':['@1{\\'_type\\':\\'link\\',\\'href\\':\\'x\\',\\'title\\':\\'t\\'}','strong'],'text':'b'}],"
                + "'markDefs':[{'_type':'link','href':'x','title':'t'}]}]");
        // A link over two blocks is defined in each.
        assertThat(read("<a href=x><p>a</p><p>b</p></a>").split("'href':'x'", -1)).hasLength(3);
        assertThat(read("<a name=x></a><h1>a</h1>")).isEqualTo("[{'anchor':'x','children':[{'text':'a'}],'style':'h1'}]");
    }

    @Test
    void images() {
        assertThat(read("<p><img src=a alt=b width=3></p>")).isEqualTo("[{'_type':'image','alt':'b','src':'a','width':'3'}]");
        assertThat(read("<p>x<img src=a></p>")).isEqualTo("[{'children':[{'text':'x'},{'_type':'image','src':'a'}]}]");
        assertThat(read("<figure><img src=a><figcaption>c</figcaption></figure>")).isEqualTo(
                "[{'_type':'image','src':'a','title':'c','titleContent':[{'children':[{'text':'c'}]}]}]");
    }

    @Test
    void lists() {
        assertThat(read("<ol start=3><li>a<ul><li>b</ul></ol>")).isEqualTo("[{'children':[{'text':'a'}],'list':{'attributes':{'start':'3'}},'listItem':'number'},"
                .replace("'list':{'attributes':{'start':'3'}},'listItem':'number'", "'level':1,'list':{'attributes':{'start':'3'}},'listItem':'number'").replace("'level':1,", "")
                + "{'children':[{'text':'b'}],'level':2,'listItem':'bullet'}]");
        assertThat(read("<ul><li><input type=checkbox checked> a</ul>")).isEqualTo("[{'checked':true,'children':[{'text':'a'}],'listItem':'task'}]");
        assertThat(read("<ul><li><p>a</p><pre>b</pre></ul>")).isEqualTo(
                "[{'children':[{'text':'a'}],'content':[{'_type':'code','code':'b'}],'listItem':'bullet','loose':true}]");
        // As many write it, though it is wrong.
        assertThat(read("<ul><li>a</li><ul><li>b</li></ul></ul>")).isEqualTo("[{'children':[{'text':'a'}],'listItem':'bullet'},{'children':[{'text':'b'}],'level':2,'listItem':'bullet'}]");
    }

    @Test
    void codeAndQuotes() {
        assertThat(read("<pre><code class='x language-java'>\na  &lt;\n b\n</code></pre>")).isEqualTo("[{'_type':'code','code':'\\na  <\\n b','language':'java'}]");
        assertThat(read("<div class='highlight highlight-source-js'><pre><span>a</span>\n</pre></div>")).isEqualTo("[{'_type':'code','code':'a','language':'js'}]");
        assertThat(read("<blockquote><p>a</p></blockquote>")).isEqualTo("[{'children':[{'text':'a'}],'style':'blockquote'}]");
        assertThat(read("<blockquote><p>a<p>b</blockquote>")).isEqualTo("[{'_type':'quote','content':[{'children':[{'text':'a'}]},{'children':[{'text':'b'}]}]}]");
    }

    @Test
    void tables() {
        assertThat(read("<table><caption>c</caption><tr><th align=right>a<th>b<tr><td rowspan=2>c<td>d<tr><td align=center>e<tfoot><tr><td colspan=2>f</table>"))
                .isEqualTo("[{'_type':'table','alignment':['right',null],'footerRows':1,'headerRows':1,'rows':["
                        + "{'_type':'row','cells':[{'_type':'cell','value':[{'children':[{'text':'a'}]}]},{'_type':'cell','value':[{'children':[{'text':'b'}]}]}]},"
                        + "{'_type':'row','cells':[{'_type':'cell','rowSpan':2,'value':[{'children':[{'text':'c'}]}]},{'_type':'cell','value':[{'children':[{'text':'d'}]}]}]},"
                        + "{'_type':'row','cells':[{'_type':'cell','align':'center','value':[{'children':[{'text':'e'}]}]}]},"
                        + "{'_type':'row','cells':[{'_type':'cell','colSpan':2,'value':[{'children':[{'text':'f'}]}]}]}],'title':'c'}]");
    }

    @Test
    void otherBlocks() {
        assertThat(read("<dl><dt>a<dt>b<dd>c<dt>d<dd>e</dl>")).isEqualTo("[{'_type':'definition-list','items':["
                + "{'_type':'definition','content':[{'children':[{'text':'c'}]}],'terms':[{'children':[{'text':'a'}]},{'children':[{'text':'b'}]}]},"
                + "{'_type':'definition','content':[{'children':[{'text':'e'}]}],'terms':[{'children':[{'text':'d'}]}]}]}]");
        assertThat(read("<details open><summary>a</summary>b</details>")).isEqualTo(
                "[{'_type':'example','attributes':{'options':'open'},'collapsible':true,'content':[{'children':[{'text':'b'}]}],'title':'a'}]");
        assertThat(read("<kbd>Ctrl</kbd> <kbd><kbd>A</kbd>+<kbd>B</kbd></kbd>")).isEqualTo(
                "[{'children':[{'_type':'key','keys':['Ctrl']},{'text':' '},{'_type':'key','keys':['A','B']}]}]");
        assertThat(read("<video><source src=a></video><hr>")).isEqualTo("[{'_type':'video','src':'a'},{'_type':'horizontal-rule'}]");
    }

    @Test
    void comments() {
        assertThat(read("<!-- a --><p>b<!-- c --> d</p><!-- e -->")).isEqualTo(
                "[{'_type':'comment','text':' a '},{'children':[{'text':'b'},{'_type':'comment','text':' c '},{'text':' d'}]},{'_type':'comment','text':' e '}]");
        // They do not cut a list in two.
        assertThat(read("<ul><!--x--><li>a</li><!--y--><li>b</li></ul>")).isEqualTo("[{'children':[{'_type':'comment','text':'x'},{'text':'a'},{'_type':'comment','text':'y'}],'listItem':'bullet'},"
                + "{'children':[{'text':'b'}],'listItem':'bullet'}]");
        assertThat(read("<table><tr><!--x--><td>a</td></tr></table>")).endsWith("{'_type':'comment','text':'x'}]");
        assertThat(read(HtmlToPortableText.convert("a<!--b-->", OPTIONS.withComments(false)))).isEqualTo("[{'children':[{'text':'a'}]}]");
        assertThat(read("<!doctype html><!--a--><html><head><title>t</title><!--b--></head><body>c</body></html><!--d-->"))
                .isEqualTo("[{'children':[{'_type':'comment','text':'a'},{'_type':'comment','text':'b'},{'text':'c'},{'_type':'comment','text':'d'}]}]");
    }

    @Test
    void drawingsAndFormulas() {
        assertThat(read("<p>a <svg viewBox='0 0 1 1'><path d=M0,0 /><linearGradient id=g></svg></p>").replace("\\'", "\"")).isEqualTo(
                "[{'children':[{'text':'a '},{'_type':'svg','svg':'<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 1 1\"><path d=\"M0,0\"/><linearGradient id=\"g\"/></svg>'}]}]");
        assertThat(read("<math><mi>x</mi></math>").replace("\\'", "\"")).isEqualTo(
                "[{'_type':'math','formula':'<math xmlns=\"http://www.w3.org/1998/Math/MathML\"><mi>x</mi></math>','notation':'mathml'}]");
        assertThat(read(HtmlToPortableText.convert("<svg></svg>", OPTIONS.withSvg(svg -> "<svg id=\"mine\"/>")))).contains("mine");
        assertThat(read(HtmlToPortableText.convert("a<svg></svg>", OPTIONS.withSvg(svg -> null)))).isEqualTo("[{'children':[{'text':'a'}]}]");
    }

    @Test
    void unknownElements() {
        List<Loss> losses = new ArrayList<>();
        String html = "<form><button>a</button><iframe src=x></iframe><x-y>b</x-y></form>";
        assertThat(read(HtmlToPortableText.convert(html, OPTIONS.withOnLoss(losses::add)))).isEqualTo("[{'children':[{'text':'ab'}]}]");
        assertThat(losses).containsExactly(new Loss(Loss.Kind.UNWRAPPED, "form"), new Loss(Loss.Kind.UNWRAPPED, "button"),
                new Loss(Loss.Kind.DROPPED, "iframe"), new Loss(Loss.Kind.UNWRAPPED, "x-y"));
        assertThat(read(HtmlToPortableText.convert(html, OPTIONS.withUnknown(Unknown.OBJECT))).replace("\\'", "\"")).isEqualTo("[{'_type':'html','html':'<form>'},"
                + "{'children':[{'_type':'html','html':'<button>'},{'text':'a'},{'_type':'html','html':'</button>'},{'_type':'html','html':'<iframe src=\"x\"></iframe>'},"
                + "{'_type':'html','html':'<x-y>'},{'text':'b'},{'_type':'html','html':'</x-y>'}]},{'_type':'html','html':'</form>'}]");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "<p>a <strong>b</strong> <em>c</em> <a href=\"x\" title=\"y\">d <u>e</u></a><br>f <code>g</code></p>",
            "<h1 id=\"i\">a</h1><h6 style=\"text-align:center\">b</h6><hr>",
            "<ul><li>a<ol start=\"4\"><li>b<ul><li>c</li></ul></li></ol></li><li>d</li></ul><ul><li>e</li></ul><ol><li>f</li></ol>",
            "<ul><li><p>a</p></li><li><p>b</p><p>c</p><pre><code class=\"language-x\">d\n\n e</code></pre></li></ul>",
            "<ul><li>a<p>b</p><blockquote>c</blockquote></li><li><h3>d</h3></li></ul>",
            "<ul><li><input type=checkbox> a</li><li><input type=checkbox checked> b</li></ul>",
            "<blockquote><p>a</p></blockquote><blockquote><p>a</p><ul><li>b</li></ul></blockquote>",
            "<table><caption>x <b>y</b></caption><thead><tr><th align=right>a</th><th>b</th></tr></thead><tbody><tr><td rowspan=2>c</td><td>d</td></tr>"
                    + "<tr><td align=center><p>e</p><p>f</p></td></tr></tbody><tfoot><tr><th colspan=2>g</th></tr></tfoot></table>",
            "<table><tr><td>a</td><td><table><tr><td>b</td></tr></table></td></tr></table>",
            "<dl><dt>a</dt><dt>b</dt><dd>c</dd><dt>d</dt><dd><p>e</p><p>f</p></dd></dl>",
            "<details open id=q><summary>a <i>b</i></summary><p>c</p></details><details><p>d</p></details>",
            "<figure><a href=x><img src=y alt=z></a><figcaption>a <b>b</b></figcaption></figure><p><img src=q title=r></p><p>a <img src=s> b</p>",
            "<p>a <kbd>b</kbd> <kbd><kbd>c</kbd>+<kbd>d</kbd></kbd> <mark>e</mark><sub>f</sub><sup>g</sup><del>h</del></p>",
            "<!-- a --><p>b <!-- c -- d -->e</p><ul><li>f</li><!--g--><li>h</li></ul>",
            "<p>a <svg viewBox=\"0 0 1 1\"><g fill=\"url(#x)\"><path d=\"M0 0\"/></g><text>a &amp; b</text></svg></p><math><mfrac><mi>x</mi><mn>2</mn></mfrac></math>",
            "<video src=a poster=b width=3></video><audio src=c></audio><p><a id=x></a>a &lt;b&gt; &amp;amp; \"c\"</p>",
    })
    void thereAndBack(String html) {
        List<Node> nodes = HtmlToPortableText.convert(html, OPTIONS);
        List<Loss> losses = new ArrayList<>();
        String written = PortableTextToHtml.convert(nodes, PortableTextToHtml.Options.defaults().withOnLoss(losses::add));
        assertWithMessage(written).that(read(HtmlToPortableText.convert(written, OPTIONS))).isEqualTo(read(nodes));
        assertThat(losses).isEmpty();
        assertThat(PortableText.write(PortableText.parse(PortableText.write(nodes)))).isEqualTo(PortableText.write(nodes));
    }

    /** What is read once is stable: writing and reading it again changes nothing. */
    @Test
    void thereAndBackAtRandom() {
        String[] pieces = {"<p>", "</p>", "<b>", "</b>", "<i>", "</i>", "<a href=x>", "</a>", "<code>", "<div>", "</div>", "<ul>", "</ul>", "<ol>", "</ol>",
                "<li>", "</li>", "<h1>", "</h1>", "<br>", "<hr>", "<img src=y>", "<blockquote>", "</blockquote>", "<pre>", "</pre>", "<dl>", "<dt>", "<dd>", "</dl>",
                "<!--c-->", "<table>", "<tr>", "<td>", "<th>", "</table>", "<details>", "<summary>", "</summary>", "</details>", "<figure>", "<figcaption>", "</figure>",
                "<kbd>k</kbd>", "<svg></svg>", "<input type=checkbox>", "x", "y", " ", "z ", "&amp;"};
        java.util.Random random = new java.util.Random(Long.getLong("seed", 1));
        List<String> wrong = new ArrayList<>();
        for (int i = 0; i < Integer.getInteger("fuzz", 50_000); i++) {
            StringBuilder html = new StringBuilder();
            for (int k = random.nextInt(10) + 1; k > 0; k--) {
                String piece = pieces[random.nextInt(pieces.length)];
                // Two links could be in and around the same mark, which is the same but for the order.
                if (!piece.startsWith("<a") || html.indexOf(piece) < 0) html.append(piece);
            }
            List<Node> once = HtmlToPortableText.convert(html.toString(), OPTIONS);
            String written = PortableTextToHtml.convert(once);
            String twice = read(HtmlToPortableText.convert(written, OPTIONS));
            if (!twice.equals(read(once))) wrong.add(html + "\n   is:        " + twice + "\n   should be: " + read(once) + "\n   html: " + written.replace("\n", ""));
        }
        wrong.sort(java.util.Comparator.comparingInt(String::length));
        assertThat(wrong.isEmpty() ? "" : wrong.size() + " differ\n" + String.join("\n", wrong.subList(0, Math.min(12, wrong.size())))).isEmpty();
    }
}
