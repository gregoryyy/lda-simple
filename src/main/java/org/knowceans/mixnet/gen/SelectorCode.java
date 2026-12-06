/*
 * (C) 2026, lda-simple revival of the Gibbs meta-sampler (Heinrich 2009/2012). GPL v3.
 */
package org.knowceans.mixnet.gen;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * User-defined component selector code ({@code k : { ... }.}), kept as a
 * token list rather than a string: identifiers are rewritten by token, never
 * inside literals or comments. Supports the special forms of App. C.2.2:
 * {@code IDLE} (node skipped for this token) and {@code [x,y]} as shorthand
 * for {@code (x * Y + y)}.
 */
public final class SelectorCode {

    public sealed interface Token {
        String text();
    }

    public record Ident(String text) implements Token {}

    public record Other(String text) implements Token {}

    private static final Pattern TOKEN = Pattern.compile(
        "(?s)(//[^\\n]*|/\\*.*?\\*/|\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*')|([A-Za-z_]\\w*)|(\\s+|.)");
    private static final Pattern LITERAL = Pattern.compile(
        "(?s)//[^\\n]*|/\\*.*?\\*/|\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'");
    private static final Pattern SHORTHAND = Pattern.compile("\\[\\s*(\\w+(?:\\s*,\\s*\\w+)+)\\s*\\]");

    private final List<Token> tokens;

    private SelectorCode(List<Token> tokens) {
        this.tokens = tokens;
    }

    /**
     * tokenise, expanding the [x,y] shorthand with the edge ranges (only where
     * the bracket does not follow an identifier or bracket, i.e. is no array
     * access)
     */
    public static SelectorCode parse(String code, Function<String, String> range) {
        // expand the shorthand in code only, never in comments or literals
        StringBuilder expanded = new StringBuilder();
        Matcher lit = LITERAL.matcher(code);
        int last = 0;
        while (lit.find()) {
            expanded.append(shorthand(code.substring(last, lit.start()), range)).append(lit.group());
            last = lit.end();
        }
        expanded.append(shorthand(code.substring(last), range));
        List<Token> ts = new ArrayList<>();
        Matcher t = TOKEN.matcher(expanded);
        while (t.find()) ts.add(t.group(2) != null ? new Ident(t.group(2)) : new Other(t.group()));
        return new SelectorCode(List.copyOf(ts));
    }

    static String shorthand(String code, Function<String, String> range) {
        StringBuilder expanded = new StringBuilder();
        Matcher m = SHORTHAND.matcher(code);
        int last = 0;
        while (m.find()) {
            String before = code.substring(0, m.start()).stripTrailing();
            boolean access = !before.isEmpty() && (Character.isLetterOrDigit(before.charAt(before.length() - 1))
                || before.endsWith("]") || before.endsWith(")"));
            expanded.append(code, last, m.start());
            if (access) expanded.append(m.group());
            else {
                String[] vs = m.group(1).split("\\s*,\\s*");
                String acc = vs[0];
                for (int i = 1; i < vs.length; i++) acc = "(" + acc + ") * " + range.apply(vs[i]) + " + " + vs[i];
                expanded.append("(").append(acc).append(")");
            }
            last = m.end();
        }
        return expanded.append(code.substring(last)).toString();
    }

    /** rewrite identifiers by the substitution map, leaving others untouched */
    public String render(Map<String, String> subst) {
        StringBuilder b = new StringBuilder();
        for (Token t : tokens) b.append(t instanceof Ident i ? subst.getOrDefault(i.text(), i.text()) : t.text());
        return b.toString().strip();
    }

    public boolean uses(String ident) {
        return tokens.stream().anyMatch(t -> t instanceof Ident i && i.text().equals(ident));
    }
}
