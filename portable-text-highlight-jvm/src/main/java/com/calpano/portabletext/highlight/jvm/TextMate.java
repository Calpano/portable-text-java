package com.calpano.portabletext.highlight.jvm;

import com.calpano.portabletext.highlight.Highlighter;
import com.calpano.portabletext.highlight.Scopes;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import org.eclipse.tm4e.core.grammar.IGrammar;
import org.eclipse.tm4e.core.grammar.IStateStack;
import org.eclipse.tm4e.core.grammar.IToken;
import org.eclipse.tm4e.core.registry.IGrammarSource;
import org.eclipse.tm4e.core.registry.IRegistryOptions;
import org.eclipse.tm4e.core.registry.Registry;

/**
 * Highlights source code with TextMate grammars, which the core of Eclipse TM4E reads.
 *
 * <p>The kinds of tokens and the styles are those of Rouge, for which it can stand in.
 */
public final class TextMate implements Highlighter {

    /** A line that takes longer, through a grammar's fault, keeps what was found by then. */
    private static final Duration PATIENCE = Duration.ofSeconds(1);

    /** TM4E warns about what it finds odd in a grammar, which says nothing about the document. */
    private static final Logger LOGGER = Logger.getLogger("org.eclipse.tm4e.core");

    static {
        if (LOGGER.getLevel() == null) {
            LOGGER.setLevel(Level.OFF);
        }
    }

    private static final Pattern STYLE = Pattern.compile("[a-z0-9_.]+");

    /** The fields of a grammar that are patterns. */
    private static final Set<String> PATTERNS = Set.of("match", "begin", "end", "while");

    /** Where a pattern starts so and joni does not take it, TM4E writes it another way; so the start has to stay. */
    private static final List<String> REWRITTEN = List.of("(?<!\\.\\s*)", "(?<=^\\s*)", "(?<=\\s*\\.)", "(?<=\\S\\s+)");

    private record Language(String file, String scope) {}

    private final Map<String, Language> byName = new HashMap<>();
    private final Map<String, Language> byScope = new HashMap<>();
    private final Map<String, String> styles = new HashMap<>();
    private Registry registry;

    public TextMate() {
        for (String line : read("languages.tsv").split("\n")) {
            String[] fields = line.split("\t");
            Language language = new Language("grammars/" + fields[0] + ".json", fields[1]);
            byScope.put(fields[1], language);
            for (String name : fields[2].split(" ")) {
                byName.put(name, language);
            }
        }
    }

    @Override
    public synchronized List<List<Token>> tokens(String source, String language) {
        String[] lines = source.split("\n", -1);
        IGrammar grammar = grammar(language);
        List<List<Token>> result = new ArrayList<>();
        IStateStack state = null;
        for (String line : lines) {
            List<Token> tokens = null;
            if (grammar != null) {
                try {
                    var found = grammar.tokenizeLine(countable(line), state, PATIENCE);
                    state = found.getRuleStack();
                    tokens = tokens(line, found.getTokens());
                } catch (RuntimeException | StackOverflowError e) {
                    // A pattern that joni does not take. What has been found stays, the rest is plain.
                    grammar = null;
                }
            }
            result.add(tokens != null ? tokens : line.isEmpty() ? List.of() : List.of(new Token(null, line)));
        }
        return result;
    }

    /**
     * The line as TM4E counts it right. Of a character outside the basic plane, which is two in Java, it says places
     * as if it were one, but cuts text as if it were two. So one of the same category stands for it, which no grammar
     * names by itself.
     */
    private static String countable(String line) {
        if (line.codePointCount(0, line.length()) == line.length()) {
            return line;
        }
        StringBuilder out = new StringBuilder();
        line.codePoints().forEach(c -> out.append(Character.isBmpCodePoint(c) ? (char) c : switch (Character.getType(c)) {
            case Character.UPPERCASE_LETTER -> '\ua640';
            case Character.LOWERCASE_LETTER -> '\ua641';
            case Character.DECIMAL_DIGIT_NUMBER -> '\ua620';
            case Character.MODIFIER_SYMBOL -> '\ua700';
            default -> Character.isLetter(c) ? '\ua000' : '\ua490';
        }));
        return out.toString();
    }

    private static List<Token> tokens(String line, IToken[] found) {
        List<Token> tokens = new ArrayList<>();
        int at = 0;
        int counted = 0;
        int length = line.codePointCount(0, line.length());
        for (IToken token : found) {
            int count = Math.min(token.getEndIndex(), length);
            int end = count > counted ? line.offsetByCodePoints(at, count - counted) : at;
            if (end > at) {
                add(tokens, Scopes.kind(token.getScopes()), line.substring(at, end));
                at = end;
                counted = count;
            }
        }
        if (at < line.length()) {
            add(tokens, null, line.substring(at));
        }
        return tokens;
    }

    private static void add(List<Token> tokens, String kind, String text) {
        Token last = tokens.isEmpty() ? null : tokens.getLast();
        if (last != null && Objects.equals(last.kind(), kind)) {
            tokens.set(tokens.size() - 1, new Token(kind, last.text() + text));
        } else if (kind != null && text.isBlank()) {
            add(tokens, null, text);
        } else {
            tokens.add(new Token(kind, text));
        }
    }

    /**
     * The grammar with {@code \w}, {@code \d} and the like as letters and digits of all scripts, as they are in Visual
     * Studio Code; for joni they are ASCII only, unless a pattern says otherwise.
     */
    private static String unicode(String grammar) {
        JsonElement json = JsonParser.parseString(grammar);
        unicode(json);
        return json.toString();
    }

    private static void unicode(JsonElement node) {
        if (node.isJsonArray()) {
            node.getAsJsonArray().forEach(TextMate::unicode);
        } else if (node.isJsonObject()) {
            for (var field : node.getAsJsonObject().entrySet()) {
                JsonElement value = field.getValue();
                if (!value.isJsonPrimitive()) {
                    unicode(value);
                } else if (PATTERNS.contains(field.getKey()) && REWRITTEN.stream().noneMatch(value.getAsString()::startsWith)) {
                    field.setValue(new JsonPrimitive("(?u)" + value.getAsString()));
                }
            }
        }
    }

    private IGrammar grammar(String language) {
        if (language == null) {
            return null;
        }
        // Rouge takes options after a question mark.
        String name = language.split("\\?", 2)[0].toLowerCase(Locale.ROOT);
        Language known = byName.get(name);
        if (known == null) {
            return null;
        }
        if (registry == null) {
            registry = new Registry(new IRegistryOptions() {
                @Override
                public IGrammarSource getGrammarSource(String scope) {
                    Language wanted = byScope.get(scope);
                    return wanted == null ? null
                            : IGrammarSource.fromString(IGrammarSource.ContentType.JSON, unicode(read(wanted.file())));
                }
            });
        }
        return registry.loadGrammar(known.scope());
    }

    @Override
    public synchronized String stylesheet(String style) {
        if (!STYLE.matcher(style).matches()) {
            return null;
        }
        return styles.computeIfAbsent(style, name -> read("styles/" + name + ".css"));
    }

    private static String read(String resource) {
        try (InputStream in = TextMate.class.getResourceAsStream(resource)) {
            return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
