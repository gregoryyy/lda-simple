/*
 * (C) 2026, lda-simple revival of the Gibbs meta-sampler (Heinrich 2009/2012). GPL v3.
 */
package org.knowceans.mixnet.ir;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Small combinator DSL to build AST fragments concisely, e.g.
 * {@code add(idx(name("nmk"), name("m"), name("hk")), name("alpha"))}.
 * Arithmetic helpers fold neutral elements, so generated code stays clean.
 */
public final class Build {
    private Build() {}

    public static Expr name(String id) { return new Expr.Name(id); }

    public static Expr lit(long v) { return new Expr.Lit(Long.toString(v)); }

    public static Expr lit(String text) { return new Expr.Lit(text); }

    public static Expr str(String s) { return new Expr.Str(s); }

    public static Expr raw(String code) { return new Expr.Raw(code); }

    public static Expr bin(String op, Expr l, Expr r) { return new Expr.Bin(op, l, r); }

    public static Expr add(Expr l, Expr r) {
        if (isZero(l)) return r;
        if (isZero(r)) return l;
        return bin("+", l, r);
    }

    public static Expr sub(Expr l, Expr r) { return isZero(r) ? l : bin("-", l, r); }

    public static Expr mul(Expr l, Expr r) {
        if (isOne(l)) return r;
        if (isOne(r)) return l;
        return bin("*", l, r);
    }

    public static Expr div(Expr l, Expr r) { return isOne(r) ? l : bin("/", l, r); }

    /** product of a list, empty -> 1 */
    public static Expr product(List<Expr> es) {
        return es.stream().reduce(Build::mul).orElse(lit(1));
    }

    public static Expr lt(Expr l, Expr r) { return bin("<", l, r); }

    public static Expr eq(Expr l, Expr r) { return bin("==", l, r); }

    public static Expr idx(Expr a, Expr... is) { return idx(a, Arrays.asList(is)); }

    public static Expr idx(Expr a, List<Expr> is) {
        if (is.isEmpty()) return a;
        // flatten nested index chains a[i][j]
        if (a instanceof Expr.Index inner) {
            List<Expr> all = new ArrayList<>(inner.indices());
            all.addAll(is);
            return new Expr.Index(inner.array(), all);
        }
        return new Expr.Index(a, List.copyOf(is));
    }

    public static Expr field(Expr t, String n) { return new Expr.Field(t, n); }

    public static Expr call(Expr target, String m, Expr... args) { return new Expr.Call(target, m, List.of(args)); }

    public static Expr call(String m, Expr... args) { return new Expr.Call(null, m, List.of(args)); }

    public static Expr newArray(String type, Expr... dims) { return new Expr.NewArray(type, Arrays.asList(dims)); }

    public static Expr cond(Expr c, Expr a, Expr b) { return new Expr.Cond(c, a, b); }

    // statements

    public static Stmt local(String type, String name, Expr init) { return new Stmt.Local(type, name, init); }

    public static Stmt assign(Expr t, Expr v) { return new Stmt.Assign(t, "=", v); }

    public static Stmt assign(Expr t, String op, Expr v) { return new Stmt.Assign(t, op, v); }

    public static Stmt inc(Expr t) { return new Stmt.Step(t, 1); }

    public static Stmt dec(Expr t) { return new Stmt.Step(t, -1); }

    public static Stmt step(Expr t, int d) { return new Stmt.Step(t, d); }

    public static Stmt eval(Expr e) { return new Stmt.Eval(e); }

    public static Stmt comment(String s) { return new Stmt.Comment(s, false); }

    public static Stmt blockComment(String s) { return new Stmt.Comment(s, true); }

    public static Stmt ret(Expr e) { return new Stmt.Return(e); }

    public static Stmt seq(List<Stmt> body) { return new Stmt.Seq(List.copyOf(body)); }

    public static Stmt seq(Stmt... body) { return new Stmt.Seq(List.of(body)); }

    public static Stmt iff(Expr c, List<Stmt> then) { return new Stmt.If(c, then, List.of()); }

    public static Stmt iff(Expr c, List<Stmt> then, List<Stmt> otherwise) { return new Stmt.If(c, then, otherwise); }

    /** {@code for (int v = 0; v < to; v++)} */
    public static Stmt loop(String v, Expr to, List<Stmt> body) { return new Stmt.For(v, lit(0), to, body, null, null); }

    public static Stmt loop(String v, Expr to, String comment, List<Stmt> body) {
        return new Stmt.For(v, lit(0), to, body, null, comment);
    }

    static boolean isZero(Expr e) { return e instanceof Expr.Lit l && l.text().equals("0"); }

    static boolean isOne(Expr e) { return e instanceof Expr.Lit l && l.text().equals("1"); }
}
