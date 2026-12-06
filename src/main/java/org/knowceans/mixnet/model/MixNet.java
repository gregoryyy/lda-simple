/*
 * (C) 2026, lda-simple revival of the Gibbs meta-sampler (Heinrich 2009/2012). GPL v3.
 */
package org.knowceans.mixnet.model;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.knowceans.mixnet.ir.Expr;
import org.knowceans.mixnet.spec.Script;

/**
 * Resolved network of mixed membership (NoMM): the semantic model the
 * inference engine works on (Heinrich 2012, Ch. 4, Fig. 6.4). Immutable; all
 * cross references are by variable name.
 */
public record MixNet(
    String name,
    String description,
    Options options,
    Sequence sequence,
    List<Edge> edges,
    List<Node> nodes,
    List<Group> groups,
    Map<String, Long> constants,
    Map<String, String> code,
    Script script) {

    public enum EdgeKind { ROOT, HIDDEN, VISIBLE }

    public enum NodeKind {
        /** components specific to sequence (document) items: counts re-estimated for query data */
        SEQUENCE,
        /** components shared across documents: parameters fixed for query data */
        TOPIC
    }

    public enum HyperShape {
        /** symmetric scalar, e.g. beta : 1 */
        SCALAR,
        /** one vector shared by all components, e.g. alpha : K */
        VECTOR,
        /** one vector per component group j = f(parents), e.g. alphax : X, Y with alphax[x] */
        GROUPED
    }

    /** an edge: discrete variable transmitted between nodes */
    public record Edge(String var, String label, Expr range, EdgeKind kind, String parent, List<String> children,
        String structure) {
        public boolean hidden() { return kind == EdgeKind.HIDDEN; }
    }

    /** the token sequence, e.g. words = w : m, n : M, w[m].length : W */
    public record Sequence(String label, String var, List<String> indices, List<Expr> ranges, String total) {}

    /** Dirichlet hyperparameter of a node */
    public record Hyper(String var, HyperShape shape, Expr groups, List<String> groupIndex, boolean fixed) {
        public boolean grouped() { return shape == HyperShape.GROUPED; }
    }

    /**
     * a Dirichlet–multinomial mixture node (N1). deps: edges the component
     * index depends on; index: explicit component index edges (null if a
     * selector function is used); selector: custom selector variable and code.
     */
    public record Node(String label, String param, List<Expr> componentDims, Expr range, List<String> deps,
        String output, List<String> index, String selector, String selectorCode, Hyper hyper, NodeKind kind,
        String counts, String sums, String sel, String jsel, String structure) {

        public boolean dependsOn(String edge) { return deps.contains(edge); }

        public boolean custom() { return selector != null; }

        /** total number of components (product of component dimensions) */
        public Expr components() {
            return componentDims.stream().reduce(org.knowceans.mixnet.ir.Build::mul)
                .orElse(org.knowceans.mixnet.ir.Build.lit(1));
        }
    }

    /** a dependency group H^d of hidden edges sampled jointly (block Gibbs) */
    public record Group(List<String> edges) {
        public String id() { return String.join("", edges); }
    }

    /** code generation options (script preferences with defaults, App. C.2.2) */
    public record Options(String language, boolean verbose, boolean formatCode, boolean fastSerial,
        boolean fastParallel, int syncMode, boolean indepSamplers, boolean directAssign, boolean makeLatex,
        boolean nameSuffix, boolean syncSuffix, String pkg, boolean checkState, boolean correctSamples,
        boolean runModel, int topics, double alpha, String corpus, int iter, int iterq, int hyperBurnIn,
        Long seed) {}

    public Edge edge(String var) {
        return edges.stream().filter(e -> e.var().equals(var)).findFirst()
            .orElseThrow(() -> new IllegalArgumentException("unknown edge " + var));
    }

    public Optional<Node> producer(String edge) {
        return nodes.stream().filter(n -> n.output().equals(edge)).findFirst();
    }

    public List<Edge> hidden() { return edges.stream().filter(Edge::hidden).toList(); }

    public Edge visible() { return edges.stream().filter(e -> e.kind() == EdgeKind.VISIBLE).findFirst().orElseThrow(); }

    public Edge root() { return edges.stream().filter(e -> e.kind() == EdgeKind.ROOT).findFirst().orElseThrow(); }

    /** nodes whose factor in the full conditional of group g varies with the group's values */
    public List<Node> touched(Group g) {
        return nodes.stream().filter(n -> g.edges().contains(n.output()) || g.edges().stream().anyMatch(n::dependsOn))
            .toList();
    }

    /** generated class name, e.g. Hpam2ipGibbsSampler */
    public String className() {
        StringBuilder s = new StringBuilder();
        String base = name.isEmpty() ? "Model" : Character.toUpperCase(name.charAt(0)) + name.substring(1).toLowerCase();
        s.append(base.replaceAll("[^A-Za-z0-9]", ""));
        if (options.nameSuffix()) {
            if (options.indepSamplers()) s.append('i');
            if (options.fastParallel()) s.append('p');
            if (options.fastSerial()) s.append('s');
        }
        if (options.syncSuffix() && options.fastParallel()) s.append("abc".charAt(options.syncMode()));
        return s.append("GibbsSampler").toString();
    }
}
