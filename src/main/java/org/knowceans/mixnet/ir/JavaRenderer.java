/*
 * (C) 2026, lda-simple revival of the Gibbs meta-sampler (Heinrich 2009/2012). GPL v3.
 */
package org.knowceans.mixnet.ir;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Renders the AST as formatted Java source. Pure function of the tree: the
 * "code renderer" of the meta-sampler design (Heinrich 2012, App. C.2).
 */
public final class JavaRenderer {

    private static final String IND = "    ";
    private static final int WIDTH = 100;

    private JavaRenderer() {}

    public static String render(Decl.Unit u) {
        StringBuilder b = new StringBuilder();
        if (u.header() != null) b.append(u.header()).append("\n");
        b.append("package ").append(u.pkg()).append(";\n\n");
        for (String i : u.imports()) b.append("import ").append(i).append(";\n");
        if (!u.imports().isEmpty()) b.append("\n");
        if (u.doc() != null) b.append(javadoc(u.doc(), ""));
        b.append("public class ").append(u.name());
        if (u.superclass() != null) b.append(" extends ").append(u.superclass());
        if (!u.interfaces().isEmpty()) b.append(" implements ").append(String.join(", ", u.interfaces()));
        b.append(" {\n");
        for (Decl d : u.members()) b.append(member(d, IND));
        b.append("} // ").append(u.name()).append("\n");
        return b.toString();
    }

    static String member(Decl d, String ind) {
        return switch (d) {
            case Decl.Field f -> (f.comment() == null ? "" : ind + "// " + f.comment() + "\n") + ind
                + (f.modifiers().isEmpty() ? "" : f.modifiers() + " ") + f.type() + " " + f.name()
                + (f.init() == null ? "" : " = " + expr(f.init())) + ";\n";
            case Decl.Method m -> method(m, ind);
            case Decl.RawMember r -> indentLines(r.code(), ind) + "\n";
            case Decl.Section s -> "\n" + ind + "// " + "/".repeat(14) + " " + s.title() + " " + "/".repeat(14)
                + "\n\n";
        };
    }

    static String method(Decl.Method m, String ind) {
        StringBuilder b = new StringBuilder();
        if (m.doc() != null) b.append(javadoc(m.doc(), ind));
        for (String a : m.annotations()) b.append(ind).append(a).append("\n");
        b.append(ind).append(m.modifiers().isEmpty() ? "" : m.modifiers() + " ");
        if (m.returnType() != null) b.append(m.returnType()).append(" ");
        b.append(m.name()).append("(")
            .append(m.params().stream().map(p -> p.type() + " " + p.name()).collect(Collectors.joining(", ")))
            .append(") {\n");
        b.append(stmts(m.body(), ind + IND));
        b.append(ind).append("} // ").append(m.name()).append("\n\n");
        return b.toString();
    }

    static String javadoc(String doc, String ind) {
        StringBuilder b = new StringBuilder(ind + "/**\n");
        for (String line : doc.split("\n", -1)) b.append(ind).append(" *").append(line.isEmpty() ? "" : " " + line)
            .append("\n");
        return b.append(ind).append(" */\n").toString();
    }

    static String stmts(List<Stmt> ss, String ind) {
        return ss.stream().map(s -> stmt(s, ind)).collect(Collectors.joining());
    }

    static String stmt(Stmt s, String ind) {
        return switch (s) {
            case Stmt.Local l -> ind + l.type() + " " + l.name() + (l.init() == null ? "" : " = "
                + expr(l.init()).replaceAll("\n(?=.)", "\n" + ind)) + ";\n";
            case Stmt.Assign a -> wrap(ind, expr(a.target()) + " " + a.op() + " " + expr(a.value()) + ";");
            case Stmt.Step st -> ind + expr(st.target()) + (st.delta() > 0 ? "++" : "--") + ";\n";
            case Stmt.Eval e -> wrap(ind, expr(e.expr()) + ";");
            case Stmt.If i -> ifStmt(i, ind);
            case Stmt.For f -> (f.comment() == null ? "" : ind + "// " + f.comment() + "\n")
                + (f.label() == null ? "" : ind + f.label() + ":\n") + ind + "for (" + (f.declare() ? "int " : "") + f.var() + " = "
                + expr(f.from()) + "; " + f.var() + " < " + expr(f.to()) + "; " + f.var() + "++) {\n"
                + stmts(f.body(), ind + IND) + ind + "} // for " + f.var() + "\n";
            case Stmt.Sync y -> ind + "synchronized (" + expr(y.lock()) + ") {\n" + stmts(y.body(), ind + IND) + ind
                + "} // sync\n";
            case Stmt.Return r -> ind + "return" + (r.value() == null ? "" : " " + expr(r.value())) + ";\n";
            case Stmt.Break br -> ind + "break" + (br.label() == null ? "" : " " + br.label()) + ";\n";
            case Stmt.Comment c -> c.block() ? blockComment(c.text(), ind) : ind + "// " + c.text() + "\n";
            case Stmt.Raw r -> indentLines(r.code(), ind) + "\n";
            case Stmt.Blank bl -> "\n";
            case Stmt.Seq q -> stmts(q.body(), ind);
        };
    }

    static String ifStmt(Stmt.If i, String ind) {
        StringBuilder b = new StringBuilder(ind + "if (" + expr(i.cond()) + ") {\n");
        b.append(stmts(i.then(), ind + IND));
        if (i.otherwise().isEmpty()) return b.append(ind).append("}\n").toString();
        if (i.otherwise().size() == 1 && i.otherwise().get(0) instanceof Stmt.If ei) {
            return b.append(ind).append("} else ").append(ifStmt(ei, ind).stripLeading()).toString();
        }
        return b.append(ind).append("} else {\n").append(stmts(i.otherwise(), ind + IND)).append(ind).append("}\n")
            .toString();
    }

    static String blockComment(String text, String ind) {
        StringBuilder b = new StringBuilder(ind + "/*\n");
        for (String line : text.split("\n")) b.append(ind).append(" * ").append(line).append("\n");
        return b.append(ind).append(" */\n").toString();
    }

    static String indentLines(String code, String ind) {
        // re-indent relative to the minimal indentation of the snippet
        String[] lines = code.replace("\t", IND).split("\n");
        int min = Integer.MAX_VALUE;
        for (String l : lines) if (!l.isBlank()) min = Math.min(min, l.length() - l.stripLeading().length());
        final int cut = min == Integer.MAX_VALUE ? 0 : min;
        return java.util.Arrays.stream(lines).map(l -> l.isBlank() ? "" : ind + l.substring(Math.min(cut, l.length())))
            .collect(Collectors.joining("\n"));
    }

    /** wrap long arithmetic lines at top-level operators */
    static String wrap(String ind, String line) {
        if (ind.length() + line.length() <= WIDTH) return ind + line + "\n";
        StringBuilder b = new StringBuilder(ind);
        int col = ind.length(), depth = 0;
        String cont = ind + IND + IND;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '(' || c == '[') depth++;
            if (c == ')' || c == ']') depth--;
            boolean breakable = depth <= 1 && c == ' ' && i + 2 < line.length()
                && "*/+".indexOf(line.charAt(i + 1)) >= 0 && line.charAt(i + 2) == ' ';
            if (breakable && col > WIDTH - 30) {
                b.append("\n").append(cont);
                col = cont.length();
                continue;
            }
            b.append(c);
            col++;
        }
        return b.append("\n").toString();
    }

    public static String expr(Expr e) {
        return switch (e) {
            case Expr.Name n -> n.id();
            case Expr.Lit l -> l.text();
            case Expr.Str s -> "\"" + s.text().replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
                .replace("\t", "\\t") + "\"";
            case Expr.Bin b -> operand(b.left(), b.op(), false) + " " + b.op() + " " + operand(b.right(), b.op(), true);
            case Expr.Unary u -> u.op() + atom(u.operand());
            case Expr.Index i -> atom(i.array())
                + i.indices().stream().map(x -> "[" + expr(x) + "]").collect(Collectors.joining());
            case Expr.Field f -> atom(f.target()) + "." + f.name();
            case Expr.Call c -> (c.target() == null ? "" : atom(c.target()) + ".") + c.method() + "("
                + c.args().stream().map(JavaRenderer::expr).collect(Collectors.joining(", ")) + ")";
            case Expr.NewArray n -> "new " + n.type()
                + n.dims().stream().map(d -> "[" + (d == null ? "" : expr(d)) + "]").collect(Collectors.joining());
            case Expr.New n -> "new " + n.type() + "("
                + n.args().stream().map(JavaRenderer::expr).collect(Collectors.joining(", ")) + ")";
            case Expr.AnonClass a -> "new " + a.type() + "("
                + a.args().stream().map(JavaRenderer::expr).collect(Collectors.joining(", ")) + ") {\n"
                + a.methods().stream().map(m -> method(m, IND)).collect(Collectors.joining()) + "}";
            case Expr.Cond c -> "(" + expr(c.cond()) + " ? " + expr(c.then()) + " : " + expr(c.otherwise()) + ")";
            case Expr.Cast c -> "(" + c.type() + ") " + atom(c.operand());
            case Expr.Raw r -> r.code();
        };
    }

    static String atom(Expr e) {
        return switch (e) {
            case Expr.Bin b -> "(" + expr(b) + ")";
            case Expr.Unary u -> "(" + expr(u) + ")";
            case Expr.Cast c -> "(" + expr(c) + ")";
            default -> expr(e);
        };
    }

    /**
     * parenthesise a binary operand if its operator binds weaker, or equally on
     * the right of a non-commutative operator. Left-to-right evaluation order
     * of the source (relevant for floating-point results) is preserved.
     */
    static String operand(Expr e, String parentOp, boolean right) {
        if (e instanceof Expr.Bin b) {
            int pc = Expr.precedence(b.op()), pp = Expr.precedence(parentOp);
            if (pc < pp || (right && pc == pp)) return "(" + expr(e) + ")";
        }
        if (e instanceof Expr.Cond) return expr(e);
        return expr(e);
    }
}
