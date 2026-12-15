package com.calpano.portabletext;

import java.util.ArrayList;
import java.util.List;

/**
 * Portable Text has the items of a list as blocks of their own. This is what they say about lists: which
 * items are in one list, and which lists are nested. It is the tree of {@code nestLists} in
 * @portabletext/toolkit, with what is below an item in it.
 */
public sealed interface ListTree {

    /** A node that is not in a list. */
    record Single(Node node) implements ListTree {}

    /** Items of one kind and level. */
    record Items(String kind, int level, List<Item> items) implements ListTree {}

    /** @param block the item, or {@code null} where a list is nested without one to be nested in */
    record Item(Block block, List<Items> lists) {}

    static List<ListTree> of(List<? extends Node> nodes) {
        List<ListTree> tree = new ArrayList<>();
        List<Items> open = new ArrayList<>();
        for (Node node : nodes) {
            if (!(node instanceof Block block && block.isListItem())) {
                tree.add(new Single(node));
                open.clear();
                continue;
            }
            int level = Math.max(1, block.levelOrFirst());
            while (open.size() > level) {
                open.remove(open.size() - 1);
            }
            if (open.size() == level && !open.get(open.size() - 1).kind().equals(block.listItem())) {
                open.remove(open.size() - 1);
            }
            while (open.size() < level) {
                Items list = new Items(block.listItem(), open.size() + 1, new ArrayList<>());
                if (open.isEmpty()) {
                    tree.add(list);
                } else {
                    Items parent = open.get(open.size() - 1);
                    if (parent.items().isEmpty()) {
                        parent.items().add(new Item(null, new ArrayList<>()));
                    }
                    parent.items().get(parent.items().size() - 1).lists().add(list);
                }
                open.add(list);
            }
            open.get(open.size() - 1).items().add(new Item(block, new ArrayList<>()));
        }
        return tree;
    }
}
