/*
 * (C) 2026, lda-simple revival of the Gibbs meta-sampler (Heinrich 2009/2012). GPL v3.
 */
package org.knowceans.mixnet.gen;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.knowceans.mixnet.ir.JavaRenderer;
import org.knowceans.mixnet.spec.Script;
import org.knowceans.mixnet.spec.Script.EdgeDecl;
import org.knowceans.mixnet.spec.Script.NetLine;
import org.knowceans.mixnet.spec.Script.NodeDecl;

/**
 * Mixture-network diagrams of a model script, in the graphical notation of
 * Heinrich (2012), Sec. 4.3: terminals (circles) for the observed roots and
 * leaves, one box per mixture node with its parameter, component index and
 * hyperparameter, and one arrow per edge, labelled with its variable and
 * range. Observed-parameter nodes (N2) are drawn as hexagons, aggregation
 * nodes (N5) as trapezoids, and nodes sharing parameters (C5) are joined by
 * a dotted line.
 * <p>
 * Works on the script syntax only, so it also draws the structures that the
 * sampler generator rejects (sub-sequences, several roots, regression).
 * Output formats are Mermaid (renders in Markdown on GitHub) and Graphviz
 * DOT (for LaTeX). Run with {@code MixNetKernelGenerator --diagram mermaid}.
 */
public final class Diagram {

    private Diagram() {}

    /** a vertex: terminal or mixture node */
    record Vertex(String id, String label, Shape shape) {}

    enum Shape { TERMINAL, NODE, OBSERVED, AGGREGATE }

    /** an arrow carrying edge {@code label}; dotted for parameter sharing */
    record Arrow(String from, String to, String label, boolean dotted) {}

    /** the diagram as vertices and arrows, independent of the output format */
    record Graph(String name, List<Vertex> vertices, List<Arrow> arrows) {}

    static final Map<String, String> GREEK = Map.ofEntries(Map.entry("alpha", "α"), Map.entry("beta", "β"),
        Map.entry("gamma", "γ"), Map.entry("delta", "δ"), Map.entry("eta", "η"), Map.entry("theta", "θ"),
        Map.entry("zeta", "ζ"), Map.entry("phi", "φ"), Map.entry("psi", "ψ"), Map.entry("lambda", "λ"),
        Map.entry("mu", "μ"), Map.entry("pi", "π"), Map.entry("sigma", "σ"), Map.entry("tau", "τ"),
        Map.entry("omega", "ω"), Map.entry("xi", "ξ"), Map.entry("kappa", "κ"), Map.entry("rho", "ρ"));

    /** theta -> θ, thetax -> θx, phi2 -> φ2 (longest Greek prefix) */
    static String greek(String name) {
        String best = null;
        for (String g : GREEK.keySet())
            if (name.startsWith(g) && (best == null || g.length() > best.length())) best = g;
        return best == null ? name : GREEK.get(best) + name.substring(best.length());
    }

    public static Graph graph(Script s) {
        Map<String, EdgeDecl> edges = new LinkedHashMap<>();
        s.edges().forEach(e -> edges.putIfAbsent(e.var(), e));
        Map<String, NodeDecl> decls = new LinkedHashMap<>();
        s.nodes().forEach(d -> decls.put(d.param(), d));
        // producers and consumers of every edge
        Map<String, Set<String>> producers = new LinkedHashMap<>();
        Set<String> consumed = new LinkedHashSet<>();
        for (NetLine l : s.network()) {
            l.outputs().forEach(o -> producers.computeIfAbsent(o, k -> new LinkedHashSet<>()).add(l.param()));
            consumed.addAll(l.inputs());
        }
        List<Vertex> vs = new ArrayList<>();
        List<Arrow> as = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        // root terminals: inputs that no node produces
        for (NetLine l : s.network())
            for (String in : l.inputs())
                if (!producers.containsKey(in) && seen.add("t_" + in))
                    vs.add(new Vertex("t_" + in, in, Shape.TERMINAL));
        // one vertex per parameter, labelled after its first network line
        for (NetLine l : s.network()) {
            if (!seen.add(l.param())) continue;
            NodeDecl d = decls.get(l.param());
            List<String> flags = d == null ? List.of() : d.flags();
            Shape shape = flags.contains("aggregate") || flags.contains("regression") ? Shape.AGGREGATE
                : l.hyper() == null && (d == null || d.hyper() == null) ? Shape.OBSERVED : Shape.NODE;
            vs.add(new Vertex(l.param(), nodeLabel(s, l, d), shape));
        }
        // leaf terminals: outputs that no node consumes
        for (NetLine l : s.network())
            for (String o : l.outputs())
                if (!consumed.contains(o) && seen.add("t_" + o)) vs.add(new Vertex("t_" + o, o, Shape.TERMINAL));
        // arrows: from the producers (or the root terminal) of each input to the node,
        // from the node to the leaf terminal of each unconsumed output
        Set<String> drawn = new LinkedHashSet<>();
        for (NetLine l : s.network()) {
            for (String in : l.inputs())
                for (String from : producers.getOrDefault(in, Set.of("t_" + in)))
                    if (drawn.add(from + ">" + l.param() + ">" + in))
                        as.add(new Arrow(from, l.param(), edgeLabel(in, edges.get(in)), false));
            for (String o : l.outputs())
                if (!consumed.contains(o) && drawn.add(l.param() + ">t_" + o + ">" + o))
                    as.add(new Arrow(l.param(), "t_" + o, edgeLabel(o, edges.get(o)), false));
        }
        // C5: coupled parameters, e.g. "phi == phi2"
        for (String c : s.couplings()) {
            String[] p = c.split("==");
            if (p.length == 2) as.add(new Arrow(p[0].strip(), p[1].strip(), "shared", true));
        }
        return new Graph(s.name(), vs, as);
    }

    /** θ[m] | α, θx[m,x] | αx[x], φ[k] | β (k selected by code), η[m] */
    static String nodeLabel(Script s, NetLine l, NodeDecl d) {
        List<String> idx = l.index() != null ? l.index() : l.inputs();
        StringBuilder b = new StringBuilder(greek(l.param())).append('[').append(String.join(",", idx)).append(']');
        String hyper = l.hyper() != null ? l.hyper() : d == null ? null : d.hyper();
        if (hyper != null) {
            b.append(" | ").append(greek(hyper));
            if (l.hyperIndex() != null) b.append('[').append(String.join(",", l.hyperIndex())).append(']');
        }
        if (d != null && d.flags().contains("gaussian")) b.append(" (Gaussian)");
        for (String k : idx)
            if (s.selectors().containsKey(k)) b.append(" (").append(k).append(" = g(").append(String.join(",",
                l.inputs())).append("))");
        return b.toString();
    }

    /** z [K] */
    static String edgeLabel(String var, EdgeDecl e) {
        return e == null ? var : var + " [" + JavaRenderer.expr(e.range()) + "]";
    }

    /** Mermaid flowchart, left to right */
    public static String mermaid(Script s) {
        Graph g = graph(s);
        StringBuilder b = new StringBuilder("flowchart LR\n");
        for (Vertex v : g.vertices()) {
            String q = "\"" + v.label().replace("\"", "'") + "\"";
            b.append("  ").append(id(v.id())).append(switch (v.shape()) {
                case TERMINAL -> "((" + q + "))";
                case NODE -> "(" + q + ")";
                case OBSERVED -> "{{" + q + "}}";
                case AGGREGATE -> "[/" + q + "\\]";
            }).append('\n');
        }
        for (Arrow a : g.arrows())
            b.append("  ").append(id(a.from())).append(a.dotted() ? " -. " + a.label() + " .- " : " -- \""
                + a.label() + "\" --> ").append(id(a.to())).append('\n');
        return b.toString();
    }

    /** Graphviz DOT, left to right */
    public static String dot(Script s) {
        Graph g = graph(s);
        StringBuilder b = new StringBuilder("digraph \"" + g.name() + "\" {\n  rankdir=LR;\n"
            + "  node [fontname=\"Helvetica\"]; edge [fontname=\"Helvetica\", fontsize=10];\n");
        for (Vertex v : g.vertices())
            b.append("  ").append(id(v.id())).append(" [label=\"").append(v.label().replace("\"", "'"))
                .append("\", shape=").append(switch (v.shape()) {
                    case TERMINAL -> "circle";
                    case NODE -> "box, style=rounded";
                    case OBSERVED -> "hexagon";
                    case AGGREGATE -> "trapezium";
                }).append("];\n");
        for (Arrow a : g.arrows())
            b.append("  ").append(id(a.from())).append(" -> ").append(id(a.to())).append(a.dotted()
                ? " [style=dotted, dir=none, label=\"" + a.label() + "\"]" : " [label=\"" + a.label() + "\"]")
                .append(";\n");
        return b.append("}\n").toString();
    }

    /** identifiers safe for both formats */
    static String id(String s) {
        return s.chars().mapToObj(c -> Character.isLetterOrDigit(c) ? String.valueOf((char) c) : "_")
            .collect(Collectors.joining());
    }
}
