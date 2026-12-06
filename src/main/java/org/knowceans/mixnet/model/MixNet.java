/*
 * (C) 2026, lda-simple revival of the Gibbs meta-sampler (Heinrich 2009/2012). GPL v3.
 */
package org.knowceans.mixnet.model;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.knowceans.mixnet.ir.Expr;
import org.knowceans.mixnet.spec.Script;

/**
 * Resolved mixture network (network of mixed membership, NoMM, in Heinrich
 * 2012): the semantic model the inference engine works on (Heinrich 2012, Ch. 4, Fig. 6.4). Immutable; all
 * cross references are by variable name.
 *
 * <p>
 * A {@link Node} is one <em>instance</em> of a mixture node: one network line
 * with its inputs and one output. Instances of the same parameter share their
 * count statistics. This one rule covers autonomous branches (E2: a node with
 * several outputs drawn separately), coupled nodes (C5: {@code phi == phi2})
 * and merged inputs in the C3A approximation (two instances emitting the same
 * edge; Heinrich 2012, Eq. (10.14)). An edge with several parent instances
 * gets the product of their factors in the full conditional.
 */
public record MixNet(
    String name,
    String description,
    Options options,
    List<Sequence> sequences,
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
        TOPIC,
        /** observed parameters without prior (N2), read from data, e.g. the authors of a document */
        OBSERVED
    }

    public enum HyperShape {
        /** symmetric scalar, e.g. beta : 1 */
        SCALAR,
        /** one vector shared by all components, e.g. alpha : K */
        VECTOR,
        /** one vector per component group j = f(parents), e.g. alphax : X, Y with alphax[x] */
        GROUPED
    }

    /**
     * an edge: discrete variable transmitted between nodes. seq: the sequence
     * whose tokens carry it (null for the root); parents: producing node
     * instances (params); filter: the sparse observed node whose list gives its
     * candidate values, or null
     */
    public record Edge(String var, String label, Expr range, EdgeKind kind, String seq, List<String> parents,
        List<String> children, String filter, String structure) {
        public boolean hidden() { return kind == EdgeKind.HIDDEN; }
    }

    /**
     * a token sequence, e.g. words = w : m, n : M, w[m].length : W. var is its
     * visible edge; data the file suffix of its values for all but the first
     * sequence, which is read as a corpus
     */
    public record Sequence(String label, String var, List<String> indices, List<Expr> ranges, String total,
        String data) {
        public String root() { return indices.get(0); }
    }

    /** Dirichlet hyperparameter of a node */
    public record Hyper(String var, HyperShape shape, Expr groups, List<String> groupIndex, boolean fixed) {
        public boolean grouped() { return shape == HyperShape.GROUPED; }
    }

    /**
     * a node instance. deps: edges the component index depends on; index:
     * explicit component index edges (null if a selector function is used);
     * selector: custom selector variable and code; counts/sums: names of the
     * shared statistics (null for observed nodes); primary: the first instance
     * of its statistics, which declares and estimates them; hyper: null for
     * observed nodes; data: the file suffix of an observed node's values
     */
    public record Node(String label, String param, List<Expr> componentDims, Expr range, List<String> deps,
        String output, List<String> index, String selector, String selectorCode, Hyper hyper, NodeKind kind,
        String counts, String sums, String sel, String jsel, String structure, String seq, boolean primary,
        String data) {

        public boolean dependsOn(String edge) { return deps.contains(edge); }

        public boolean involves(String edge) { return deps.contains(edge) || output.equals(edge); }

        public boolean custom() { return selector != null; }

        public boolean observed() { return kind == NodeKind.OBSERVED; }

        /** total number of components (product of component dimensions) */
        public Expr components() {
            return componentDims.stream().reduce(org.knowceans.mixnet.ir.Build::mul)
                .orElse(org.knowceans.mixnet.ir.Build.lit(1));
        }
    }

    /** a dependency group H^d of hidden edges sampled jointly (block Gibbs), all in one sequence */
    public record Group(List<String> edges, String seq) {
        public String id() { return String.join("", edges); }
    }

    /** code generation options (script preferences with defaults, App. C.2.2) */
    public record Options(String language, boolean verbose, boolean formatCode, boolean fastSerial,
        boolean fastParallel, int syncMode, boolean indepSamplers, boolean directAssign, boolean makeLatex,
        boolean nameSuffix, boolean syncSuffix, String pkg, boolean checkState, boolean correctSamples,
        boolean runModel, int topics, double alpha, String corpus, int iter, int iterq, int hyperBurnIn,
        Long seed, double hyperDamping) {}

    public Edge edge(String var) {
        return edges.stream().filter(e -> e.var().equals(var)).findFirst()
            .orElseThrow(() -> new IllegalArgumentException("unknown edge " + var));
    }

    public Sequence sequence(String var) {
        return sequences.stream().filter(s -> s.var().equals(var)).findFirst()
            .orElseThrow(() -> new IllegalArgumentException("unknown sequence " + var));
    }

    /** the first sequence, read from the corpus; its likelihood is the perplexity */
    public Sequence sequence() { return sequences.get(0); }

    public List<Edge> hidden() { return edges.stream().filter(Edge::hidden).toList(); }

    public List<Edge> hidden(String seq) { return edges.stream().filter(e -> e.hidden() && e.seq().equals(seq)).toList(); }

    public Edge visible() { return visible(sequence().var()); }

    public Edge visible(String seq) { return edge(sequence(seq).var()); }

    public Edge root() { return edges.stream().filter(e -> e.kind() == EdgeKind.ROOT).findFirst().orElseThrow(); }

    /** node instances whose output lies in the sequence */
    public List<Node> nodes(String seq) { return nodes.stream().filter(n -> n.seq().equals(seq)).toList(); }

    /** one instance per statistics (the primary ones), for declarations and estimation */
    public List<Node> primaries() { return nodes.stream().filter(Node::primary).toList(); }

    public List<Node> observed() { return nodes.stream().filter(n -> n.observed() && n.primary()).toList(); }

    /** node instances whose factor in the full conditional of group g varies with the group's values */
    public List<Node> touched(Group g) {
        return nodes.stream().filter(n -> g.edges().stream().anyMatch(n::involves)).toList();
    }

    /** the group an edge is sampled in */
    public Group group(String edge) {
        return groups.stream().filter(g -> g.edges().contains(edge)).findFirst().orElseThrow();
    }

    /**
     * ancestor closure of a node instance: the instance and, recursively, the
     * parents of its hidden inputs; the hidden edges to marginalise for its
     * predictive distribution
     */
    public List<Node> ancestors(Node n) {
        Set<Node> out = new LinkedHashSet<>();
        List<Node> todo = new ArrayList<>(List.of(n));
        while (!todo.isEmpty()) {
            Node x = todo.remove(0);
            if (!out.add(x)) continue;
            for (String d : x.deps())
                if (edge(d).hidden()) nodes.stream().filter(p -> p.output().equals(d)).forEach(todo::add);
        }
        // keep declaration order
        return nodes.stream().filter(out::contains).toList();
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
