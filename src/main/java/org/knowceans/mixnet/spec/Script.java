/*
 * (C) 2026, lda-simple revival of the Gibbs meta-sampler (Heinrich 2009/2012). GPL v3.
 */
package org.knowceans.mixnet.spec;

import java.util.List;
import java.util.Map;

import org.knowceans.mixnet.ir.Expr;

/**
 * Syntax tree of a mixture-network script (.mxn), one record per production of the BNF
 * in Heinrich (2012), Fig. C.2. Purely syntactic: names are not resolved yet.
 */
public record Script(
    String name,
    String description,
    Map<String, String> preferences,
    List<NodeDecl> nodes,
    List<String> couplings,
    List<SeqDecl> sequences,
    List<EdgeDecl> edges,
    List<NetLine> network,
    Map<String, Selector> selectors,
    Map<String, String> code,
    List<String> imports,
    String source) {

    /** {@code label = theta : M, K | alpha : K : fixed} */
    public record NodeDecl(String label, String param, List<Dim> dims, String hyper, List<Dim> hyperDims,
        List<String> flags, int line) {}

    /** a dimension; {@code L = 3} declares a constant */
    public record Dim(Expr expr, String constant, Long value) {
        public static Dim of(Expr e) { return new Dim(e, null, null); }
    }

    /**
     * {@code words = w : m, n : M, w[m].length : W}; nesting is the
     * sub-sequence relation of Fig. C.2 ({@code n in s} or {@code n ni s}),
     * null for a flat sequence
     */
    public record SeqDecl(String label, String var, List<String> indices, List<Expr> ranges, String total,
        String nesting, int line) {}

    /** an edge declared in the section of sequence {@code seq}: {@code suptopic = x : X} */
    public record EdgeDecl(String seq, String label, String var, Expr range, int line) {}

    /**
     * {@code m,x >> thetax[m,x] | alphax[x] >> y}; index == null means
     * default (the inputs), hyperIndex == null means no grouping
     */
    public record NetLine(List<String> inputs, String param, List<String> index, String hyper,
        List<String> hyperIndex, List<String> outputs, int line) {}

    /** {@code k : { ... }.} with the code between the braces */
    public record Selector(String var, String code, int line) {}

    /** a copy with some preferences overridden (used by tests and evaluations) */
    public Script withPreferences(Map<String, String> overrides) {
        Map<String, String> p = new java.util.LinkedHashMap<>(preferences);
        p.putAll(overrides);
        return new Script(name, description, Map.copyOf(p), nodes, couplings, sequences, edges, network, selectors,
            code, imports, source);
    }

    public String pref(String key, String dflt) {
        return preferences.getOrDefault(key, dflt);
    }
}
