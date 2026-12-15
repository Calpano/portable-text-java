package com.calpano.portabletext;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** JSON without its keys. */
final class Neutral {

    private Neutral() {}

    static Object of(Object value) {
        return of(value, Map.of());
    }

    private static Object of(Object value, Map<String, String> aliases) {
        return switch (value) {
            case null -> null;
            case Node node -> of(node.toJson(), aliases);
            case Map<?, ?> map -> {
                Map<String, String> inner = map.get("markDefs") instanceof List<?> definitions
                        ? aliases(definitions) : aliases;
                Map<String, Object> result = new TreeMap<>();
                Json.object(map).forEach((name, it) -> {
                    if (name.equals("marks") && it instanceof List<?> marks) {
                        result.put(name, marks.stream().map(mark -> inner.getOrDefault(mark, String.valueOf(mark)))
                                .sorted().collect(Collectors.toUnmodifiableList()));
                    } else if (!name.equals("_key")) {
                        result.put(name, of(it, inner));
                    }
                });
                yield result;
            }
            case Iterable<?> list -> {
                List<Object> result = new ArrayList<>();
                list.forEach(it -> result.add(of(it, aliases)));
                yield result;
            }
            default -> value;
        };
    }

    /** What each key stands for, where equal definitions are told apart by their order. */
    private static Map<String, String> aliases(List<?> definitions) {
        Map<String, String> aliases = new HashMap<>();
        Map<String, Integer> seen = new HashMap<>();
        for (Object it : definitions) {
            if (it instanceof Map<?, ?> map && map.get("_key") instanceof String key) {
                String form = Json.write(of(map, Map.of()));
                aliases.put(key, "@" + seen.merge(form, 1, Integer::sum) + form);
            }
        }
        return aliases;
    }
}
