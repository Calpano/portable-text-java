package com.calpano.portabletext.html;

import com.calpano.portabletext.Json;
import com.calpano.portabletext.Keys;
import com.calpano.portabletext.Node;
import com.calpano.portabletext.PortableText;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Counts what Portable Text has nothing for in files of HTML, to see what is worth a mapping. No test: run it with a
 * file that lists the files, one a line. It also says which files are not the same after writing and reading them again.
 */
final class ElementCensus {

    private static final class Count {
        final Set<Path> files = new HashSet<>();
        int elements;
        long text;
        String example = "";
    }

    private ElementCensus() {}

    public static void main(String[] args) throws Exception {
        Map<String, Count> counts = new HashMap<>();
        int files = 0;
        int nanosFor = 0;
        long nanos = 0;
        long all = 0;
        long blocks = 0;
        long objects = 0;
        List<String> unstable = new ArrayList<>();
        for (String line : Files.readAllLines(Path.of(args[0]))) {
            Path file = Path.of(line);
            if (!Files.isRegularFile(file)) continue;
            String html = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            files++;
            Set<String> lost = new HashSet<>();
            long start = System.nanoTime();
            List<Node> nodes = HtmlToPortableText.convert(html, HtmlToPortableText.Options.defaults().withKeys(Keys.counting()).withOnLoss(l -> lost.add(l.name())));
            nanos += System.nanoTime() - start;
            nanosFor += html.length();
            HtmlNode root = TreeBuilder.parse(html);
            all += text(root);
            count(root, lost, file, counts);
            checkSafe(file, PortableTextToHtml.convert(nodes));
            blocks += nodes.size();
            objects += Json.write(HtmlToPortableText.convert(html, HtmlToPortableText.Options.defaults().withUnknown(HtmlToPortableText.Unknown.OBJECT)))
                    .split("\"_type\":\"html\"", -1).length - 1;
            String again = PortableTextToHtml.convert(nodes, PortableTextToHtml.Options.defaults()
                    .withHtml(PortableTextToHtml.Html.RAW).withAnyAddress(true));
            String twice = Json.write(PortableText.withoutKeys(HtmlToPortableText.convert(again)));
            String once = Json.write(PortableText.withoutKeys(nodes));
            if (!once.equals(twice)) {
                int i = 0;
                while (i < Math.min(once.length(), twice.length()) && once.charAt(i) == twice.charAt(i)) i++;
                unstable.add(file.getFileName() + "\n    " + around(once, i) + "\n    " + around(twice, i));
            }
        }
        System.out.printf("%d files, %.1f MB, %d MB/s, %d characters of text%n", files, nanosFor / 1e6, nanosFor * 1000L / Math.max(1, nanos), all);
        System.out.printf("%d blocks at the top; with Unknown.OBJECT there would be %d objects html in the result%n", blocks, objects);
        System.out.printf("%-22s %6s %9s %10s %7s  %s%n", "element", "files", "elements", "text", "% text", "text of one");
        long total = all;
        counts.entrySet().stream().sorted((a, b) -> b.getValue().files.size() - a.getValue().files.size()).limit(70).forEach(e -> {
            Count c = e.getValue();
            System.out.printf("%-22s %6d %9d %10d %6.2f%%  %s%n", e.getKey(), c.files.size(), c.elements, c.text, 100.0 * c.text / total, c.example);
        });
        System.out.println(unstable.size() + " files change when written and read again");
        unstable.stream().limit(12).forEach(System.out::println);
    }

    /** By what another parser sees, as the text may be about scripts. */
    private static void checkSafe(Path file, String html) {
        for (org.jsoup.nodes.Element e : org.jsoup.Jsoup.parseBodyFragment(html).body().getAllElements()) {
            if (Set.of("script", "style", "iframe", "object", "embed", "form", "link", "meta", "base", "foreignobject").contains(e.normalName())) {
                throw new AssertionError(file + ": " + e.normalName());
            }
            for (org.jsoup.nodes.Attribute a : e.attributes()) {
                String value = a.getValue().replaceAll("[\\x00-\\x20]", "").toLowerCase(java.util.Locale.ROOT);
                if (a.getKey().toLowerCase(java.util.Locale.ROOT).startsWith("on") || value.startsWith("javascript:") || value.startsWith("data:text")) {
                    if (!Set.of("title", "alt", "id").contains(a.getKey())) throw new AssertionError(file + ": " + a);
                }
            }
        }
    }

    private static String around(String s, int i) {
        return s.substring(Math.max(0, i - 90), Math.min(s.length(), i + 110));
    }

    private static void count(HtmlNode parent, Set<String> lost, Path file, Map<String, Count> counts) {
        for (HtmlNode n : parent.children) {
            if (n.isElement() && lost.contains(n.name)) {
                Count c = counts.computeIfAbsent(n.name, k -> new Count());
                c.files.add(file);
                c.elements++;
                c.text += text(n);
                if (c.example.isEmpty() && !Elements.RAW_TEXT.contains(n.name)) {
                    String text = n.textContent().replaceAll("\\s+", " ").trim();
                    c.example = text.substring(0, Math.min(40, text.length()));
                }
            }
            count(n, lost, file, counts);
        }
    }

    private static long text(HtmlNode n) {
        if (n.kind == Token.Kind.TEXT) return Characters.isBlank(n.text) ? 0 : n.text.trim().length();
        if (n.isElement() && (n.is("script") || n.is("style") || n.is("template"))) return 0;
        long sum = 0;
        for (HtmlNode child : n.children) sum += text(child);
        return sum;
    }
}
