package com.calpano.portabletext.html;

import com.calpano.portabletext.Keys;
import com.calpano.portabletext.Node;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * Reads HTML as Portable Text, as tolerantly as a browser. The names are those that portable-text-markdown and adoc-java
 * use, so one renderer draws all of them.
 *
 * <p>Nothing is loaded or run. Addresses are kept as they are written, also those that run a script when followed: who
 * writes HTML of the result has to look at them, as {@link PortableTextToHtml} does.
 */
public final class HtmlToPortableText {

    /** What becomes of an element that Portable Text has nothing for, such as {@code button}. */
    public enum Unknown {
        /** What is in it, as if the tags were not there. What is no text, such as a script, is dropped. */
        CONTENT,
        /** An object {@code html} for each of its two tags, as portable-text-markdown has them, with what is in it between them. */
        OBJECT
    }

    /**
     * @param keys where keys come from, or {@code null} for random ones
     * @param comments whether comments become objects {@code comment}
     * @param onLoss is told of each element that is not in the result
     * @param svg changes the source of each {@code svg}, and may answer {@code null} to drop it
     */
    public record Options(Supplier<String> keys, Unknown unknown, boolean comments, Consumer<Loss> onLoss, UnaryOperator<String> svg) {

        public static Options defaults() {
            return new Options(null, Unknown.CONTENT, true, loss -> { }, svg -> svg);
        }

        public Options withKeys(Supplier<String> value) {
            return new Options(value, unknown, comments, onLoss, svg);
        }

        public Options withUnknown(Unknown value) {
            return new Options(keys, value, comments, onLoss, svg);
        }

        public Options withComments(boolean value) {
            return new Options(keys, unknown, value, onLoss, svg);
        }

        public Options withOnLoss(Consumer<Loss> value) {
            return new Options(keys, unknown, comments, value, svg);
        }

        public Options withSvg(UnaryOperator<String> value) {
            return new Options(keys, unknown, comments, onLoss, value);
        }
    }

    private HtmlToPortableText() {}

    public static List<Node> convert(String html) {
        return convert(html, Options.defaults());
    }

    /** @param html a page, or a part of one */
    public static List<Node> convert(String html, Options options) {
        String text = html.startsWith("\uFEFF") ? html.substring(1) : html;
        return new Reading(options, new Keys(options.keys())).blocks(TreeBuilder.parse(text));
    }
}
