/*
 * (C) 2026, lda-simple revival of the Gibbs meta-sampler (Heinrich 2009/2012). GPL v3.
 */
package org.knowceans.mixnet.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.knowceans.mixnet.ir.Build;
import org.knowceans.mixnet.ir.Expr;
import org.knowceans.mixnet.model.MixNet.Edge;
import org.knowceans.mixnet.model.MixNet.EdgeKind;
import org.knowceans.mixnet.model.MixNet.Group;
import org.knowceans.mixnet.model.MixNet.Hyper;
import org.knowceans.mixnet.model.MixNet.HyperShape;
import org.knowceans.mixnet.model.MixNet.Node;
import org.knowceans.mixnet.model.MixNet.NodeKind;
import org.knowceans.mixnet.model.MixNet.Options;
import org.knowceans.mixnet.model.MixNet.Sequence;
import org.knowceans.mixnet.spec.Script;
import org.knowceans.mixnet.spec.Script.Dim;
import org.knowceans.mixnet.spec.Script.NetLine;
import org.knowceans.mixnet.spec.Script.NodeDecl;

/**
 * Resolves a {@link Script} into a {@link MixNet}: name resolution, structure
 * classification after the mixture-network typology (Heinrich 2012, Ch. 5), structural
 * checks and dependency groups of hidden edges (Sec. 4.5.1, 6.2). This is the
 * "classifier" part of the meta-sampler.
 */
public final class Analyzer {

    private Analyzer() {}

    public static MixNet analyse(Script s) {
        String src = s.source();
        if (s.name() == null) throw err(src, "missing 'mixnet = name'");
        Options opt = options(s);
        if (!opt.language().equalsIgnoreCase("java"))
            throw err(src, "language = " + opt.language() + " is not supported (only Java), see docs/TODO.md");
        unsupported(s);

        // constants declared in dimensions, e.g. L = 3
        Map<String, Long> constants = new LinkedHashMap<>();
        for (NodeDecl n : s.nodes())
            for (Dim d : n.dims()) if (d.constant() != null) constants.put(d.constant(), d.value());

        // sequences: all share the root index (the document)
        List<Sequence> seqs = new ArrayList<>();
        for (Script.SeqDecl sd : s.sequences()) {
            if (sd.indices().size() != 2)
                throw err(src + ":" + sd.line(), "sequence " + sd.var() + " needs two indices 'root, token'");
            if (!seqs.isEmpty() && !sd.indices().get(0).equals(seqs.get(0).root()))
                throw new UnsupportedStructureException(src + ":" + sd.line(), "C2B over roots", "sequence "
                    + sd.var() + " has root " + sd.indices().get(0) + ", not " + seqs.get(0).root()
                    + ": independent sequences");
            seqs.add(new Sequence(sd.label(), sd.var(), sd.indices(), sd.ranges(), sd.total(),
                seqs.isEmpty() ? null : s.pref("data." + sd.var(), sd.var())));
        }
        Sequence first = seqs.get(0);

        // coupled nodes (C5): param -> primary param
        Map<String, String> coupled = new LinkedHashMap<>();
        for (String c : s.couplings()) {
            String[] ps = c.replaceFirst("^[\\w\\-.]+\\s*=\\s*(?=\\w+\\s*==)", "").split("\\s*==\\s*");
            for (int i = 1; i < ps.length; i++) coupled.put(ps[i].strip(), ps[0].strip());
        }
        Map<String, NodeDecl> decls = new LinkedHashMap<>();
        for (NodeDecl d : s.nodes())
            if (decls.put(d.param(), d) != null) throw err(src + ":" + d.line(), "node " + d.param() + " declared twice");
        for (var c : coupled.entrySet()) {
            NodeDecl a = decls.get(c.getValue()), b = decls.get(c.getKey());
            if (a == null || b == null) throw err(src, "coupling of undeclared node " + c);
            if (!a.dims().stream().map(Dim::expr).toList().equals(b.dims().stream().map(Dim::expr).toList()))
                throw err(src + ":" + b.line(), "coupled nodes " + c.getValue() + " and " + c.getKey()
                    + " need equal dimensions");
        }
        for (NetLine l : s.network()) {
            if (!decls.containsKey(l.param())) throw err(src + ":" + l.line(), "network uses undeclared node " + l.param());
            if (l.outputs().isEmpty()) throw err(src + ":" + l.line(), "node " + l.param() + " without output");
        }

        // edges, with their sequence: the root is shared, the others belong to their section
        Map<String, String> edgeSeq = new LinkedHashMap<>();
        List<Script.EdgeDecl> edecls = new ArrayList<>();
        for (Script.EdgeDecl e : s.edges()) {
            if (seqs.stream().noneMatch(q -> q.var().equals(e.seq())))
                throw err(src + ":" + e.line(), "edge in unknown sequence " + e.seq());
            if (edgeSeq.put(e.var(), e.seq()) != null) throw err(src + ":" + e.line(), "edge " + e.var()
                + " declared twice");
            edecls.add(e);
        }
        for (Sequence q : seqs)
            if (!edgeSeq.containsKey(q.var()))
                throw err(src, "no visible edge named like the sequence variable '" + q.var() + "'");
        List<String> roots = edecls.stream().map(Script.EdgeDecl::var).filter(v -> seqs.stream()
            .anyMatch(q -> q.indices().get(0).equals(v) || q.indices().subList(1, q.indices().size()).contains(v)))
            .toList();
        if (roots.isEmpty()) throw err(src, "no root edge (sequence index like 'm')");
        if (roots.size() > 1)
            throw new UnsupportedStructureException(src, "C2B over roots", "several root edges (" + String.join(", ",
                roots) + "): independent sequences");
        String rootVar = roots.get(0);

        // node instances: one per network line and output, in declaration order (C5 instances map to their primary)
        List<Node> nodes = new ArrayList<>();
        Set<String> names = new LinkedHashSet<>();
        Map<String, Node> primaryOf = new LinkedHashMap<>();
        for (NodeDecl decl : s.nodes()) {
            List<NetLine> uses = s.network().stream().filter(l -> l.param().equals(decl.param())).toList();
            if (uses.isEmpty()) throw err(src + ":" + decl.line(), "node " + decl.param() + " not used in network");
            String pp = coupled.getOrDefault(decl.param(), decl.param());
            NodeDecl d = decls.get(pp);
            for (NetLine l : uses) for (String out : l.outputs()) {
                Node n = instance(src, s, d, decl, l, out, rootVar, edgeSeq, primaryOf.get(pp), names,
                    coupled.containsKey(decl.param()));
                if (!primaryOf.containsKey(pp)) primaryOf.put(pp, n);
                nodes.add(n);
            }
        }

        // edges: parents, children, filters
        List<Edge> edges = new ArrayList<>();
        for (Script.EdgeDecl e : edecls) {
            boolean root = e.var().equals(rootVar);
            EdgeKind kind = root ? EdgeKind.ROOT : seqs.stream().anyMatch(q -> q.var().equals(e.var()))
                ? EdgeKind.VISIBLE : EdgeKind.HIDDEN;
            List<Node> ps = nodes.stream().filter(n -> n.output().equals(e.var())).toList();
            List<String> children = nodes.stream().filter(n -> n.dependsOn(e.var())).map(Node::param).distinct()
                .toList();
            if (!root && ps.isEmpty()) throw err(src + ":" + e.line(), "edge " + e.var() + " is generated by no node");
            List<Node> obs = ps.stream().filter(Node::observed).toList();
            if (obs.size() > 1) throw err(src + ":" + e.line(), "edge " + e.var() + " filtered by several observed nodes");
            if (kind == EdgeKind.VISIBLE && !obs.isEmpty())
                throw err(src + ":" + e.line(), "visible edge " + e.var() + " generated by an observed node");
            List<String> dps = ps.stream().filter(n -> !n.observed()).map(Node::param).distinct().toList();
            if (dps.size() > 1)
                throw new UnsupportedStructureException(src + ":" + e.line(), "C3", "edge " + e.var()
                    + " generated by the distinct nodes " + dps + ": merged inputs are supported as several "
                    + "instances of one node (C3A), e.g. 'zx >> phi >> w' and 'zu >> phi >> w'");
            String filter = obs.isEmpty() ? null : obs.get(0).param();
            long dirichlet = ps.size() - obs.size();
            String structure = kind + "|" + (children.size() > 1 ? "E3COUPLED" : children.isEmpty() ? "LEAF"
                : "E1SINGLE") + (dirichlet > 1 ? "|C3A" : "") + (filter != null ? "|" + (dirichlet > 0
                    ? "FILTERED by " : "N2 from ") + filter : "");
            edges.add(new Edge(e.var(), e.label() == null ? e.var() : e.label(), e.range(), kind,
                root ? null : edgeSeq.get(e.var()), ps.stream().map(Node::param).distinct().toList(), children, filter,
                structure));
        }

        List<Group> groups = groups(edges, nodes, opt.indepSamplers());
        return new MixNet(s.name(), s.description(), opt, seqs, edges, nodes, groups, constants, s.code(), s);
    }

    /**
     * one node instance: network line l with output out. d is the declaration
     * of the (primary) parameter, decl the declaration as written (differs for
     * coupled nodes); primary the first instance of the parameter, or null
     */
    static Node instance(String src, Script s, NodeDecl d, NodeDecl decl, NetLine l, String out, String root,
        Map<String, String> edgeSeq, Node primary, Set<String> names, boolean coupled) {
        String where = src + ":" + l.line();
        for (String in : l.inputs())
            if (!edgeSeq.containsKey(in)) throw err(where, "unknown input edge " + in);
        if (!edgeSeq.containsKey(out)) throw err(where, "unknown output edge " + out);
        if (out.equals(root)) throw err(where, "root edge as node output");
        String seq = edgeSeq.get(out);
        for (String in : l.inputs())
            if (!in.equals(root) && !edgeSeq.get(in).equals(seq))
                throw new UnsupportedStructureException(where, "E4", "node " + d.param() + " joins edge " + in
                    + " of sequence " + edgeSeq.get(in) + " with output " + out + " of sequence " + seq
                    + ": aggregation across sequences");
        if (d.dims().size() < 2) throw err(src + ":" + d.line(), "node dims need 'components..., range'");
        List<Expr> comp = d.dims().subList(0, d.dims().size() - 1).stream().map(Dim::expr).toList();
        Expr range = d.dims().get(d.dims().size() - 1).expr();

        String selector = null, selCode = null;
        List<String> index = null;
        List<String> deps;
        if (l.index() != null && l.index().size() == 1 && s.selectors().containsKey(l.index().get(0))) {
            selector = l.index().get(0);
            selCode = s.selectors().get(selector).code();
            deps = l.inputs();
        } else {
            index = l.index() != null ? l.index() : l.inputs();
            for (String i : index)
                if (!edgeSeq.containsKey(i)) throw err(where, "index " + i + " is no edge (selector block '" + i
                    + " : { ... }.' missing?)");
            if (index.size() != comp.size())
                throw err(where, "node " + d.param() + " has " + comp.size() + " component dimensions but "
                    + index.size() + " index edges");
            deps = index;
        }
        boolean seqNode = deps.contains(root);
        boolean observed = d.hyper() == null;
        NodeKind kind = observed ? NodeKind.OBSERVED : seqNode ? NodeKind.SEQUENCE : NodeKind.TOPIC;
        if (primary != null && primary.kind() != kind)
            throw err(where, "instances of node " + d.param() + " differ in kind (" + primary.kind() + ", " + kind + ")");

        Hyper hyper = null;
        if (observed) {
            if (!d.flags().contains("sparse"))
                throw new UnsupportedStructureException(src + ":" + d.line(), "N2 dense", "observed node " + d.param()
                    + " with weights; only sparse observed parameters (flag 'sparse': lists of values) are supported");
            if (!deps.equals(List.of(root)))
                throw err(where, "observed node " + d.param() + " must be indexed by the root edge " + root);
            if (l.hyper() != null) throw err(where, "observed node " + d.param() + " has no hyperparameter");
        } else {
            String lh = l.hyper() == null ? null : coupled ? d.hyper() : l.hyper();
            if (l.hyper() != null && !coupled && !l.hyper().equals(d.hyper()))
                throw err(where, "hyperparameter " + l.hyper() + " does not match node declaration " + d.hyper());
            if (coupled && l.hyper() != null && !l.hyper().equals(decl.hyper()))
                throw err(where, "hyperparameter " + l.hyper() + " does not match node declaration " + decl.hyper());
            List<Expr> hd = d.hyperDims().stream().map(Dim::expr).toList();
            HyperShape shape;
            Expr groups = Build.lit(1);
            List<String> gidx = List.of();
            if (hd.size() == 1 && hd.get(0) instanceof Expr.Lit lit && lit.text().equals("1")) shape = HyperShape.SCALAR;
            else if (hd.size() == 1) shape = HyperShape.VECTOR;
            else {
                shape = HyperShape.GROUPED;
                groups = hd.subList(0, hd.size() - 1).stream().reduce(Build::mul).orElseThrow();
                if (l.hyperIndex() == null)
                    throw err(where, "grouped hyperparameter " + d.hyper() + " needs a group index, e.g. " + d.hyper()
                        + "[x]");
                gidx = l.hyperIndex();
                for (String g : gidx)
                    if (!deps.contains(g)) throw err(where, "hyperparameter group index " + g + " must be a node input");
            }
            hyper = new Hyper(lh == null ? d.hyper() : lh, shape, groups, gidx, d.flags().contains("fixed"));
        }

        String base = selector != null ? selector : String.join("", deps);
        String counts = null, sums = null;
        if (!observed) {
            if (primary != null) {
                counts = primary.counts();
                sums = primary.sums();
            } else {
                counts = "n" + base + out;
                if (!names.add(counts)) counts = "n" + d.param() + out;
                names.add(counts);
                sums = counts + "sum";
            }
        }
        String sel = (selector == null && deps.size() == 1) ? null : base + "sel";
        String jsel = hyper != null && hyper.grouped() && hyper.groupIndex().size() > 1
            ? String.join("", hyper.groupIndex()) + "jsel" : null;
        long hiddenDeps = deps.stream().filter(e -> !e.equals(root)).count();
        String structure = kind + "|" + (observed ? "N2 sparse" : selector != null ? "C2CUSTOM" : seqNode
            ? (hiddenDeps == 0 ? "C1ROOT" : "C1BSEQADD") : hiddenDeps > 1 ? "C2MULTI" : "C1B")
            + (coupled ? "|C5 with " + d.param() : primary != null ? "|instance of " + d.param() : "");
        String label = decl.label() == null ? decl.param() : decl.label();
        return new Node(label, d.param(), comp, range, deps, out, index, selector, selCode, hyper, kind, counts, sums,
            sel, jsel, structure, seq, primary == null, observed ? s.pref("data." + d.param(), d.param()) : null);
    }

    /**
     * structures of the typology the generator cannot handle yet, checked
     * before name resolution so that the message names the structure
     */
    static void unsupported(Script s) {
        String src = s.source();
        for (NodeDecl d : s.nodes())
            if (d.hyper() == null && d.flags().stream().anyMatch(f -> List.of("gaussian", "regression", "aggregate")
                .contains(f)))
                throw new UnsupportedStructureException(src + ":" + d.line(), "N5", "node " + d.param()
                    + " aggregating its inputs (" + String.join(", ", d.flags()) + ")");
        for (Script.SeqDecl q : s.sequences())
            if (q.nesting() != null)
                throw new UnsupportedStructureException(src + ":" + q.line(), "E1S", "sequence " + q.var() + " '"
                    + q.nesting() + "': sub-sequences");
        if (s.sequences().isEmpty()) throw err(src, "no sequence");
    }

    /**
     * dependency groups (Sec. 4.5.1 rule 1-2): hidden edges are sampled jointly
     * if a node selects its component with one and emits the other, or selects
     * with both. Union-find over the hidden edges; singletons for indepSamplers.
     * Observed nodes connect nothing: their values are fixed.
     */
    static List<Group> groups(List<Edge> edges, List<Node> nodes, boolean indep) {
        List<String> hidden = edges.stream().filter(Edge::hidden).map(Edge::var).toList();
        Map<String, String> parent = new LinkedHashMap<>();
        hidden.forEach(h -> parent.put(h, h));
        if (!indep) {
            for (Node n : nodes) {
                List<String> hs = new ArrayList<>(n.deps().stream().filter(parent::containsKey).toList());
                if (parent.containsKey(n.output())) hs.add(n.output());
                for (int i = 1; i < hs.size(); i++) union(parent, hs.get(0), hs.get(i));
            }
        }
        Map<String, List<String>> g = new LinkedHashMap<>();
        for (String h : hidden) g.computeIfAbsent(find(parent, h), k -> new ArrayList<>()).add(h);
        return g.values().stream().map(es -> new Group(es, edges.stream().filter(e -> e.var().equals(es.get(0)))
            .findFirst().orElseThrow().seq())).toList();
    }

    static String find(Map<String, String> p, String x) {
        while (!p.get(x).equals(x)) x = p.get(x);
        return x;
    }

    static void union(Map<String, String> p, String a, String b) {
        String ra = find(p, a), rb = find(p, b);
        if (!ra.equals(rb)) p.put(rb, ra);
    }

    static Options options(Script s) {
        int sync = Integer.parseInt(s.pref("syncMode", s.pref("parallelMode", "0")));
        String seed = s.pref("seed", null);
        return new Options(s.pref("language", "Java"), flag(s, "verbose", false), flag(s, "formatCode", false),
            flag(s, "fastSerial", false), flag(s, "fastParallel", false), sync, flag(s, "indepSamplers", false),
            flag(s, "directAssign", true), flag(s, "makeLatex", true), flag(s, "nameSuffix", false),
            flag(s, "syncSuffix", false), s.pref("package", "org.knowceans.topics.cgen"), flag(s, "checkState", false),
            flag(s, "correctSamples", false), flag(s, "runModel", false),
            Integer.parseInt(s.pref("K", s.pref("T", "10"))), Double.parseDouble(s.pref("alpha", "0.1")),
            s.pref("corpus", "nips/nips"), Integer.parseInt(s.pref("iter", "300")),
            Integer.parseInt(s.pref("iterq", "10")), Integer.parseInt(s.pref("hyperBurnIn", "15")),
            seed == null ? null : Long.parseLong(seed), Double.parseDouble(s.pref("hyperDamping", "0")));
    }

    static boolean flag(Script s, String k, boolean dflt) {
        String v = s.pref(k, dflt ? "1" : "0");
        return v.equals("1") || v.equalsIgnoreCase("true");
    }

    static IllegalArgumentException err(String where, String msg) {
        return new IllegalArgumentException(where + ": " + msg);
    }
}
