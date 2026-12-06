/*
 * (C) 2026, lda-simple revival of the Gibbs meta-sampler (Heinrich 2009/2012). GPL v3.
 */
package org.knowceans.mixnet.ir;

import java.util.List;

/**
 * Expressions of the target-code abstract syntax tree. The tree is immutable
 * (records) and closed (sealed), so all transformations are total functions
 * written with pattern matching ({@link JavaRenderer}, {@link #map}).
 */
public sealed interface Expr {

    /** identifier: variable, field or type name */
    record Name(String id) implements Expr {}

    /** literal number or keyword literal (true, null) */
    record Lit(String text) implements Expr {}

    /** string literal (unescaped content) */
    record Str(String text) implements Expr {}

    /** binary operation */
    record Bin(String op, Expr left, Expr right) implements Expr {}

    /** unary prefix operation */
    record Unary(String op, Expr operand) implements Expr {}

    /** array access a[i][j]... */
    record Index(Expr array, List<Expr> indices) implements Expr {}

    /** field access target.name */
    record Field(Expr target, String name) implements Expr {}

    /** method call, target may be null for unqualified calls */
    record Call(Expr target, String method, List<Expr> args) implements Expr {}

    /** array allocation new type[d1][d2][]..., null dims are left empty */
    record NewArray(String type, List<Expr> dims) implements Expr {}

    /** object allocation new Type(args) */
    record New(String type, List<Expr> args) implements Expr {}

    /** anonymous subclass new Type(args) { methods } */
    record AnonClass(String type, List<Expr> args, List<Decl.Method> methods) implements Expr {}

    /** conditional c ? a : b */
    record Cond(Expr cond, Expr then, Expr otherwise) implements Expr {}

    /** cast (type) e */
    record Cast(String type, Expr operand) implements Expr {}

    /** verbatim code (user-defined selector code, injected snippets) */
    record Raw(String code) implements Expr {}

    /** operator precedence used by the renderer to place parentheses */
    static int precedence(String op) {
        return switch (op) {
            case "||" -> 3;
            case "&&" -> 4;
            case "==", "!=" -> 8;
            case "<", "<=", ">", ">=" -> 9;
            case "+", "-" -> 11;
            case "*", "/", "%" -> 12;
            default -> throw new IllegalArgumentException("operator " + op);
        };
    }

    /**
     * bottom-up structural map: applies f to every sub-expression after its
     * children have been rewritten (a catamorphism over the tree).
     */
    static Expr map(Expr e, java.util.function.UnaryOperator<Expr> f) {
        Expr r = switch (e) {
            case Bin b -> new Bin(b.op(), map(b.left(), f), map(b.right(), f));
            case Unary u -> new Unary(u.op(), map(u.operand(), f));
            case Index i -> new Index(map(i.array(), f), i.indices().stream().map(x -> map(x, f)).toList());
            case Field fl -> new Field(map(fl.target(), f), fl.name());
            case Call c -> new Call(c.target() == null ? null : map(c.target(), f), c.method(),
                c.args().stream().map(x -> map(x, f)).toList());
            case NewArray n -> new NewArray(n.type(),
                n.dims().stream().map(x -> x == null ? null : map(x, f)).toList());
            case New n -> new New(n.type(), n.args().stream().map(x -> map(x, f)).toList());
            case Cond c -> new Cond(map(c.cond(), f), map(c.then(), f), map(c.otherwise(), f));
            case Cast c -> new Cast(c.type(), map(c.operand(), f));
            case Name n -> n;
            case Lit l -> l;
            case Str s -> s;
            case Raw r2 -> r2;
            case AnonClass a -> a;
        };
        return f.apply(r);
    }

    /** whether the expression mentions the identifier */
    static boolean mentions(Expr e, String id) {
        boolean[] found = {false};
        map(e, x -> {
            if (x instanceof Name n && n.id().equals(id)) found[0] = true;
            if (x instanceof Raw r && r.code().matches("(?s).*\\b" + java.util.regex.Pattern.quote(id) + "\\b.*"))
                found[0] = true;
            return x;
        });
        return found[0];
    }
}
