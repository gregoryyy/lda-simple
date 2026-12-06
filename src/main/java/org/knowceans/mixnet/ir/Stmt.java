/*
 * (C) 2026, lda-simple revival of the Gibbs meta-sampler (Heinrich 2009/2012). GPL v3.
 */
package org.knowceans.mixnet.ir;

import java.util.List;

/** Statements of the target-code AST. */
public sealed interface Stmt {

    /** local variable declaration, init may be null */
    record Local(String type, String name, Expr init) implements Stmt {}

    /** assignment target op value, op in {=, +=, -=, *=, /=} */
    record Assign(Expr target, String op, Expr value) implements Stmt {}

    /** increment (delta 1) or decrement (delta -1) */
    record Step(Expr target, int delta) implements Stmt {}

    /** expression statement (method call) */
    record Eval(Expr expr) implements Stmt {}

    /** if / else, otherwise may be empty */
    record If(Expr cond, List<Stmt> then, List<Stmt> otherwise) implements Stmt {}

    /**
     * counting loop {@code for (int var = from; var < to; var++)}, optional label and
     * comment; declare = false reuses an existing variable, which keeps its
     * value after a break (used to read out the sampled value)
     */
    record For(String var, Expr from, Expr to, List<Stmt> body, String label, String comment, boolean declare)
        implements Stmt {
        public For(String var, Expr from, Expr to, List<Stmt> body, String label, String comment) {
            this(var, from, to, body, label, comment, true);
        }
    }

    /** synchronized (lock) { body } */
    record Sync(Expr lock, List<Stmt> body) implements Stmt {}

    /** return, value may be null */
    record Return(Expr value) implements Stmt {}

    /** break, label may be null */
    record Break(String label) implements Stmt {}

    /** line or block comment (block comments may span lines) */
    record Comment(String text, boolean block) implements Stmt {}

    /** verbatim code lines (selector blocks, code@ injections) */
    record Raw(String code) implements Stmt {}

    /** empty line */
    record Blank() implements Stmt {}

    /** nested statement list without braces (flattened by the renderer) */
    record Seq(List<Stmt> body) implements Stmt {}
}
