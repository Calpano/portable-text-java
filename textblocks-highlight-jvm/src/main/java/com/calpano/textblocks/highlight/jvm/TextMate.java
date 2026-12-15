package com.calpano.textblocks.highlight.jvm;

import com.calpano.textblocks.highlight.Highlighter;
import com.calpano.textblocks.highlight.Scopes;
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
     * The line as TM4E counts it right: a character outside the basic plane, which is two in Java, makes it say
     * wrong places from there on. What stands for it is a letter or a sign, as it is, twice.
     */
    private static String countable(String line) {
        StringBuilder out = null;
        for (int i = 0; i + 1 < line.length(); i++) {
            if (Character.isSurrogatePair(line.charAt(i), line.charAt(i + 1))) {
                out = out == null ? new StringBuilder(line) : out;
                char stand = Character.isLetter(line.codePointAt(i)) ? '\u4e00' : '\u2603';
                out.setCharAt(i, stand);
                out.setCharAt(i + 1, stand);
            }
        }
        return out == null ? line : out.toString();
    }

    private static List<Token> tokens(String line, IToken[] found) {
        List<Token> tokens = new ArrayList<>();
        int at = 0;
        for (IToken token : found) {
            int end = Math.min(token.getEndIndex(), line.length());
            if (end > at) {
                add(tokens, Scopes.kind(token.getScopes()), line.substring(at, end));
                at = end;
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
                    return wanted == null ? null : IGrammarSource.fromResource(TextMate.class, wanted.file());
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
