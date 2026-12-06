/*
 * (C) 2026, lda-simple revival of the Gibbs meta-sampler (Heinrich 2009/2012). GPL v3.
 */
package org.knowceans.mixnet.gen;

import static org.knowceans.mixnet.ir.Build.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.knowceans.mixnet.ir.Expr;
import org.knowceans.mixnet.ir.JavaRenderer;
import org.knowceans.mixnet.ir.Stmt;
import org.knowceans.mixnet.model.MixNet;
import org.knowceans.mixnet.model.MixNet.Edge;
import org.knowceans.mixnet.model.MixNet.EdgeKind;
import org.knowceans.mixnet.model.MixNet.Group;
import org.knowceans.mixnet.model.MixNet.HyperShape;
import org.knowceans.mixnet.model.MixNet.Node;
import org.knowceans.mixnet.model.MixNet.NodeKind;

/**
 * Facet functions (Heinrich 2012, App. C.2.1): queried on mixture-network items, they
 * return code fragments for the current context. Unlike the original string
 * facets, they return AST fragments and are pure functions of (item, ctx).
 */
public final class Facets {

    /** a full-conditional factor (n + a) / (sum n + sum a); den null if constant */
    public record Factor(Node node, Expr num, Expr den) {}

    final MixNet net;
    final Map<String, SelectorCode> selectors = new LinkedHashMap<>();

    public Facets(MixNet net) {
        this.net = net;
        for (Node n : net.nodes())
            if (n.custom()) selectors.put(n.param(), SelectorCode.parse(n.selectorCode(), v -> rangeName(v)));
    }

    String rangeName(String edge) {
        return JavaRenderer.expr(net.edge(edge).range());
    }

    // ---- names --------------------------------------------------------------

    /** query variant of a data-dependent name: x -> xq, M -> Mq */
    public static String q(String name, Ctx c) {
        return c.query() ? name + "q" : name;
    }

    /** indices of the sequence an edge lies in (the first sequence for the root) */
    public List<String> indices(String edge) {
        String q = net.edge(edge).seq();
        return (q == null ? net.sequence() : net.sequence(q)).indices();
    }

    /** loop variable for candidate values of a hidden edge */
    public static String cand(String edge) {
        return "h" + edge;
    }

    public String countsName(Node n, Ctx c) {
        return n.kind() == NodeKind.SEQUENCE ? q(n.counts(), c) : n.counts();
    }

    public String sumsName(Node n, Ctx c) {
        return n.kind() == NodeKind.SEQUENCE ? q(n.sums(), c) : n.sums();
    }

    /** estimated parameter array of a node: topic nodes phi, query sequence nodes thetaq, observed eta / etaq */
    public String paramName(Node n, Ctx c) {
        return n.kind() == NodeKind.TOPIC ? n.param() : q(n.param(), c);
    }

    /** the primary instance of a parameter */
    public Node node(String param) {
        return net.nodes().stream().filter(n -> n.param().equals(param)).findFirst().orElseThrow();
    }

    /** candidate list of a filtered edge: the values of its observed parent, e.g. eta[m] */
    public Expr list(Edge e, Ctx c) {
        Node o = node(e.filter());
        return idx(name(paramName(o, c)), k(o, c));
    }

    /** loop counter over the candidate list of a filtered edge */
    public static String counter(String edge) {
        return "i" + edge;
    }

    public boolean idle(Node n) {
        return n.custom() && selectors.get(n.param()).uses("IDLE");
    }

    // ---- sizes --------------------------------------------------------------

    /** root (sequence) range names are data-dependent: M -> Mq for queries */
    public Expr dataRange(Expr e, Ctx c) {
        if (!c.query()) return e;
        Edge root = net.root();
        return Expr.map(e, x -> x instanceof Expr.Name n && n.equals(root.range()) ? name(n.id() + "q") : x);
    }

    public Expr range(Edge e, Ctx c) {
        return e.kind() == EdgeKind.ROOT ? dataRange(e.range(), c) : e.range();
    }

    public Expr components(Node n, Ctx c) {
        return dataRange(n.components(), c);
    }

    // ---- values -------------------------------------------------------------

    /** current value of an edge: bound (loop / local) value or the token in the data */
    public Expr value(String edge, Ctx c) {
        Expr b = c.bound().get(edge);
        if (b != null) return b;
        Edge e = net.edge(edge);
        if (e.kind() == EdgeKind.ROOT) return name(e.var());
        return token(e.var(), c);
    }

    /** token access x[m][n] / xq[m][n], with the indices of the edge's sequence */
    public Expr token(String array, Ctx c) {
        return idx(name(q(array, c)), indices(array).stream().map(i -> (Expr) name(i)).toList());
    }

    // ---- component selection g(.) and group selection f(.) -------------------

    /** statements that compute the selector variables of node n (may be empty) */
    public List<Stmt> select(Node n, Ctx c) {
        List<Stmt> out = new ArrayList<>();
        if (n.custom()) {
            Map<String, String> subst = new LinkedHashMap<>();
            for (String d : n.deps()) subst.put(d, JavaRenderer.expr(value(d, c)));
            subst.put(n.selector(), n.sel());
            subst.put("IDLE", "-1");
            out.add(new Stmt.Raw(selectors.get(n.param()).render(subst)));
        } else if (n.sel() != null) {
            out.add(assign(name(n.sel()), flatten(n.index(), n.componentDims(), c)));
        }
        if (n.jsel() != null) {
            List<Expr> dims = n.hyper().groupIndex().stream().map(g -> range(net.edge(g), c)).toList();
            out.add(assign(name(n.jsel()), flatten(n.hyper().groupIndex(), dims, c)));
        }
        return out;
    }

    /** row-major flattening ((v1 * D2 + v2) * D3 + v3) of an index tuple */
    Expr flatten(List<String> vars, List<Expr> dims, Ctx c) {
        Expr acc = value(vars.get(0), c);
        for (int i = 1; i < vars.size(); i++) acc = add(mul(acc, dims.get(i)), value(vars.get(i), c));
        return acc;
    }

    /** component index k = g(parents) as expression, valid after select() */
    public Expr k(Node n, Ctx c) {
        return n.sel() != null ? name(n.sel()) : value(n.index().get(0), c);
    }

    /** hyperparameter group j = f(parents), valid after select() */
    public Expr j(Node n, Ctx c) {
        return n.jsel() != null ? name(n.jsel()) : value(n.hyper().groupIndex().get(0), c);
    }

    public Expr hyper(Node n, Expr t, Ctx c) {
        return switch (n.hyper().shape()) {
            case SCALAR -> name(n.hyper().var());
            case VECTOR -> idx(name(n.hyper().var()), t);
            case GROUPED -> idx(name(n.hyper().var()), j(n, c), t);
        };
    }

    public Expr hyperSum(Node n, Ctx c) {
        String s = n.hyper().var() + "sum";
        return n.hyper().shape() == HyperShape.GROUPED ? idx(name(s), j(n, c)) : name(s);
    }

    // ---- full conditional (6.5) and query conditional (6.10) ----------------

    /**
     * factor of node n in the full conditional of group g. The denominator is
     * dropped if the component index does not depend on the group (C1A).
     */
    public Factor factor(Node n, Group g, Ctx c) {
        if (n.observed()) return null; // uniform over the candidate list: constant
        Expr k = k(n, c), t = value(n.output(), c);
        if (c.query() && n.kind() == NodeKind.TOPIC) {
            return new Factor(n, idleGuard(n, idx(name(n.param()), k, t)), null);
        }
        Expr num = add(idx(name(countsName(n, c)), k, t), hyper(n, t, c));
        boolean varies = g.edges().stream().anyMatch(n::dependsOn);
        Expr den = varies ? add(idx(name(sumsName(n, c)), k), hyperSum(n, c)) : null;
        return new Factor(n, idleGuard(n, num), den == null ? null : idleGuard(n, den));
    }

    Expr idleGuard(Node n, Expr e) {
        return idle(n) ? cond(lt(name(n.sel()), lit(0)), lit(1), e) : e;
    }

    /**
     * weight = product of factors, built as a left-associative chain a * b / c *
     * d / e, the evaluation order of hand-written samplers
     */
    public static Expr weight(List<Factor> fs) {
        Expr acc = null;
        for (Factor f : fs) {
            if (f == null) continue;
            acc = acc == null ? f.num() : mul(acc, f.num());
            if (f.den() != null) acc = div(acc, f.den());
        }
        return acc == null ? lit(1) : acc;
    }

    // ---- count statistics ---------------------------------------------------

    /**
     * increment / decrement the counts of node n for the current values (incNode
     * facet). Topic nodes are not updated for query data; in parallel kernels
     * their shared rows are synchronised (syncMode 0).
     */
    public List<Stmt> update(Node n, int delta, Ctx c, boolean withSelect) {
        if (n.observed() || c.query() && n.kind() == NodeKind.TOPIC) return List.of();
        Expr k = k(n, c);
        List<Stmt> body = List.of(step(idx(name(countsName(n, c)), k, value(n.output(), c)), delta),
            step(idx(name(sumsName(n, c)), k), delta));
        if (c.parallel() && n.kind() == NodeKind.TOPIC && net.options().syncMode() != 2)
            body = List.of(new Stmt.Sync(idx(name(countsName(n, c)), k), body));
        if (idle(n)) body = List.of(iff(bin(">=", name(n.sel()), lit(0)), body));
        List<Stmt> out = new ArrayList<>(withSelect ? select(n, c) : List.of());
        out.addAll(body);
        return out;
    }

    // ---- loops over edge values ----------------------------------------------

    /**
     * nested loops over all values of the given edges, binding each to its loop
     * variable (root: m, hidden: hx); body is a function of the inner context
     */
    public List<Stmt> forAll(List<String> edges, Ctx c, Function<Ctx, List<Stmt>> body) {
        return forAll(edges, c, false, body);
    }

    /**
     * as {@link #forAll(List, Ctx, Function)}; with filtered, an edge with an
     * observed parent runs over its candidate list only, e.g. the authors
     * eta[m][ix] of the document
     */
    public List<Stmt> forAll(List<String> edges, Ctx c, boolean filtered, Function<Ctx, List<Stmt>> body) {
        if (edges.isEmpty()) return body.apply(c);
        Edge e = net.edge(edges.get(0));
        if (filtered && e.filter() != null) {
            String i = counter(e.var());
            Expr list = list(e, c);
            Ctx inner = c.bind(e.var(), idx(list, name(i)));
            List<Stmt> rest = forAll(edges.subList(1, edges.size()), inner, true, body);
            return List.of(new Stmt.For(i, lit(0), field(list, "length"), rest, null, null));
        }
        String v = e.kind() == EdgeKind.ROOT ? e.var() : cand(e.var());
        Ctx inner = c.bind(e.var(), name(v));
        List<Stmt> rest = forAll(edges.subList(1, edges.size()), inner, filtered, body);
        return List.of(new Stmt.For(v, lit(0), range(e, c), rest, null, null));
    }

    /**
     * parameter of node n at the current values, for likelihoods (6.11): the
     * estimate, or for an observed node the uniform weight 1 / |list|
     */
    public Expr param(Node n, Ctx c) {
        if (n.observed()) return div(lit("1.0"), field(idx(name(paramName(n, c)), k(n, c)), "length"));
        return idleGuard(n, idx(name(paramName(n, c)), k(n, c), value(n.output(), c)));
    }

    /** parameter estimate (6.9) for all components of n, as loops (getThetaEstimator facet) */
    public List<Stmt> estimate(Node n, String target, Ctx c) {
        String t = tvar();
        return forAll(n.deps(), c, inner -> {
            Ctx ct = inner.bind(n.output(), name(t));
            List<Stmt> s = new ArrayList<>(select(n, ct));
            Expr k = k(n, ct);
            Stmt est = assign(idx(name(target), k, name(t)),
                div(add(idx(name(countsName(n, ct)), k, name(t)), hyper(n, name(t), ct)),
                    add(idx(name(sumsName(n, ct)), k), hyperSum(n, ct))));
            Stmt loop = loop(t, n.range(), List.of(est));
            s.add(idle(n) ? iff(bin(">=", name(n.sel()), lit(0)), List.of(loop)) : loop);
            return s;
        });
    }

    /** name of the loop variable over edge ranges, avoiding edge names */
    public String tvar() {
        for (String cand : List.of("t", "tt", "t_"))
            if (net.edges().stream().noneMatch(e -> e.var().equals(cand))) return cand;
        return "t__";
    }
}
