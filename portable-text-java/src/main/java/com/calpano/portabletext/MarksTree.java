package com.calpano.portabletext;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A block's children as a tree, in which what has a mark in common is below one node. Formats in which
 * marks nest need this. It is the tree of {@code buildMarksTree} in @portabletext/toolkit, apart from
 * the order of marks that nothing else decides, which there depends on the keys.
 */
public sealed interface MarksTree {

    /**
     * What a mark is on.
     *
     * @param mark the mark, as spans name it
     * @param definition what the mark stands for, or {@code null} for a decorator
     */
    record Marked(String mark, ObjectNode definition, List<MarksTree> children) implements MarksTree {

        /** The name of the decorator, or the type of the definition. */
        public String type() {
            return definition == null ? mark : definition.type();
        }
    }

    record Text(String text) implements MarksTree {}

    record Inline(ObjectNode object) implements MarksTree {}

    List<String> DECORATORS = List.of("strong", "em", "code", "underline", "strike-through");

    static List<MarksTree> of(Block block) {
        return of(block, false);
    }

    /**
     * @param asGiven whether marks on the same spans nest as they are listed, rather than in an order of their own.
     *     Inline objects can have marks here too, as an array in the field {@code marks}.
     */
    static List<MarksTree> of(Block block, boolean asGiven) {
        List<MarksTree> root = new ArrayList<>();
        List<Marked> open = new ArrayList<>();
        for (int i = 0; i < block.children().size(); i++) {
            List<String> needed = sorted(block, i, asGiven);
            int depth = 0;
            while (depth < open.size() && needed.remove(open.get(depth).mark())) {
                depth++;
            }
            open.subList(depth, open.size()).clear();
            List<MarksTree> current = open.isEmpty() ? root : open.get(open.size() - 1).children();
            for (String mark : needed) {
                Marked marked = new Marked(mark, block.markDef(mark), new ArrayList<>());
                current.add(marked);
                open.add(marked);
                current = marked.children();
            }
            switch (block.children().get(i)) {
                case Span span -> current.add(new Text(span.text()));
                case ObjectNode object -> current.add(new Inline(object));
                // A block in a block is not Portable Text, but it is an object.
                case Block inner -> current.add(new Inline(ObjectNode.read(inner.toJson())));
            }
        }
        return root;
    }

    /** The marks of a child, those that the most siblings after it share first. */
    private static List<String> sorted(Block block, int index, boolean asGiven) {
        Map<String, Integer> shared = new HashMap<>();
        List<String> marks = new ArrayList<>(new java.util.LinkedHashSet<>(marks(block.children().get(index), asGiven)));
        for (String mark : marks) {
            int count = 1;
            for (int i = index + 1; i < block.children().size()
                    && marks(block.children().get(i), asGiven).contains(mark); i++) {
                count++;
            }
            shared.put(mark, count);
        }
        Comparator<String> longest = Comparator.comparingInt(mark -> -shared.get(mark));
        // Sorting leaves what is the same in its order.
        marks.sort(asGiven ? longest : longest.thenComparingInt(mark -> rank(block, mark))
                .thenComparing(mark -> block.markDef(mark) == null ? mark : ""));
        return marks;
    }

    private static List<String> marks(Node child, boolean onObjects) {
        return child instanceof Span span ? span.marksOrNone()
                : onObjects && child instanceof ObjectNode object ? object.marks() : List.of();
    }

    /** Definitions come first, in their order, and then decorators. */
    private static int rank(Block block, String mark) {
        ObjectNode definition = block.markDef(mark);
        if (definition != null) {
            return block.markDefsOrNone().indexOf(definition) - block.markDefsOrNone().size() - 1;
        }
        return DECORATORS.contains(mark) ? DECORATORS.indexOf(mark) : DECORATORS.size();
    }
}
