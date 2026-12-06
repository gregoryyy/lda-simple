/*
 * (C) 2026, lda-simple revival of the Gibbs meta-sampler (Heinrich 2009/2012). GPL v3.
 */
package org.knowceans.mixnet.spec;

import java.util.ArrayList;
import java.util.List;

import org.knowceans.mixnet.ir.Build;
import org.knowceans.mixnet.ir.Expr;

/**
 * Recursive-descent parser for the arithmetic used in dimensions and ranges:
 * {@code 1 + X + Y}, {@code X * Y}, {@code w[m].length}, numbers, names.
 */
public final class ExprParser {

    private final String s;
    private int pos;

    private ExprParser(String s) {
        this.s = s;
    }

    public static Expr parse(String text) {
        ExprParser p = new ExprParser(text.trim());
        Expr e = p.sum();
        p.ws();
        if (p.pos != p.s.length()) throw new IllegalArgumentException("unexpected '" + p.s.substring(p.pos)
            + "' in expression '" + text + "'");
        return e;
    }

    private Expr sum() {
        Expr e = product();
        while (true) {
            ws();
            if (peek('+')) { pos++; e = Build.bin("+", e, product()); }
            else if (peek('-')) { pos++; e = Build.bin("-", e, product()); }
            else return e;
        }
    }

    private Expr product() {
        Expr e = postfix();
        while (true) {
            ws();
            if (peek('*')) { pos++; e = Build.bin("*", e, postfix()); }
            else if (peek('/')) { pos++; e = Build.bin("/", e, postfix()); }
            else return e;
        }
    }

    private Expr postfix() {
        Expr e = primary();
        while (true) {
            ws();
            if (peek('[')) {
                pos++;
                List<Expr> idx = new ArrayList<>();
                idx.add(sum());
                ws();
                while (peek(',')) { pos++; idx.add(sum()); ws(); }
                expect(']');
                e = Build.idx(e, idx);
            } else if (peek('.')) {
                pos++;
                e = Build.field(e, ident());
            } else return e;
        }
    }

    private Expr primary() {
        ws();
        if (peek('(')) {
            pos++;
            Expr e = sum();
            ws();
            expect(')');
            return e;
        }
        if (pos < s.length() && Character.isDigit(s.charAt(pos))) {
            int st = pos;
            while (pos < s.length() && (Character.isDigit(s.charAt(pos)) || s.charAt(pos) == '.')) pos++;
            return Build.lit(s.substring(st, pos));
        }
        return Build.name(ident());
    }

    private String ident() {
        ws();
        int st = pos;
        while (pos < s.length() && (Character.isLetterOrDigit(s.charAt(pos)) || s.charAt(pos) == '_')) pos++;
        if (st == pos) throw new IllegalArgumentException("name expected at '" + s.substring(st) + "' in '" + s + "'");
        return s.substring(st, pos);
    }

    private boolean peek(char c) { return pos < s.length() && s.charAt(pos) == c; }

    private void expect(char c) {
        if (!peek(c)) throw new IllegalArgumentException("'" + c + "' expected in '" + s + "'");
        pos++;
    }

    private void ws() { while (pos < s.length() && Character.isWhitespace(s.charAt(pos))) pos++; }
}
