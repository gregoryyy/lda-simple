/*
 * (C) 2026, lda-simple revival of the Gibbs meta-sampler (Heinrich 2009/2012). GPL v3.
 */
package org.knowceans.mixnet.gen;

import java.util.List;
import java.util.stream.Collectors;

import org.knowceans.mixnet.model.MixNet;
import org.knowceans.mixnet.model.MixNet.Group;
import org.knowceans.mixnet.model.MixNet.HyperShape;
import org.knowceans.mixnet.model.MixNet.Node;
import org.knowceans.mixnet.model.MixNet.NodeKind;

/**
 * LaTeX rendering of the full conditional of a dependency group (option
 * makeLatex), placed as a comment above the weight computation. A second,
 * tiny renderer over the same model, which documents the generic equation
 * (6.5) instantiated for the network (6.10 for query kernels).
 */
final class Latex {

    private Latex() {}

    static String fullConditional(MixNet net, Group g, Ctx c, List<Node> touched) {
        MixNet.Sequence q = net.sequence(g.seq());
        String i = String.join("", q.indices());
        String lhs = g.edges().stream().map(e -> e + "_{" + i + "}=" + e).collect(Collectors.joining(", "));
        String cond = c.query() ? "\\vec " + q.var() + "', \\cdot" : "\\vec " + q.var() + ", \\cdot";
        String rhs = touched.stream().map(n -> factor(n, g, c)).collect(Collectors.joining("\n    \\cdot "));
        return (c.query() ? "query conditional (6.10):\n" : "full conditional (6.5):\n") + "p(" + lhs + " | "
            + "\\vec h^{\\neg i}, " + cond + ") \\propto\n    " + rhs;
    }

    static String factor(Node n, Group g, Ctx c) {
        String k = n.custom() ? n.selector() : String.join(",", n.index());
        String t = n.output();
        String sup = "^{\\neg i}";
        if (n.observed()) return "\\delta(" + t + " \\in \\vec " + n.param() + "_{" + k + "})";
        if (c.query() && n.kind() == NodeKind.TOPIC) return greek(n.param()) + "_{" + k + "," + t + "}";
        String h = greek(n.hyper().var());
        String ht = switch (n.hyper().shape()) {
            case SCALAR -> h;
            case VECTOR -> h + "_{" + t + "}";
            case GROUPED -> h + "_{" + String.join(",", n.hyper().groupIndex()) + "," + t + "}";
        };
        String num = "(n" + sup + "_{" + k + "," + t + "} + " + ht + ")";
        if (g.edges().stream().noneMatch(n::dependsOn)) return num;
        String hs = n.hyper().shape() == HyperShape.GROUPED ? "\\sum_t " + h + "_{" + String.join(",",
            n.hyper().groupIndex()) + ",t}" : n.hyper().shape() == HyperShape.SCALAR
            ? org.knowceans.mixnet.ir.JavaRenderer.expr(n.range()) + " " + h : "\\sum_t " + h + "_t";
        return "\\frac{" + num + "}{(n" + sup + "_{" + k + "} + " + hs + ")}";
    }

    static String greek(String v) {
        for (String g : List.of("alpha", "beta", "gamma", "delta", "epsilon", "eta", "theta", "phi", "psi", "lambda",
            "kappa", "mu", "nu", "rho", "sigma", "tau", "omega", "zeta", "xi", "chi"))
            if (v.startsWith(g)) return "\\" + g + (v.length() > g.length() ? "^{" + v.substring(g.length()) + "}" : "");
        return v;
    }
}
