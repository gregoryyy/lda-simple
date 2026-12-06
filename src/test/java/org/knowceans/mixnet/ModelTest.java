/*
 * (C) 2026, lda-simple revival of the Gibbs meta-sampler (Heinrich 2009/2012). GPL v3.
 */
package org.knowceans.mixnet;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.knowceans.mixnet.gen.Diagram;
import org.knowceans.mixnet.gen.SelectorCode;
import org.knowceans.mixnet.ir.Expr;
import org.knowceans.mixnet.ir.JavaRenderer;
import org.knowceans.mixnet.model.Analyzer;
import org.knowceans.mixnet.model.MixNet;
import org.knowceans.mixnet.model.MixNet.NodeKind;
import org.knowceans.mixnet.model.UnsupportedStructureException;
import org.knowceans.mixnet.spec.ExprParser;
import org.knowceans.mixnet.spec.ScriptParser;

/** parser and analyser: scripts to mixture-network models */
class ModelTest {

    static MixNet load(String model, Map<String, String> opts) throws Exception {
        return Analyzer.analyse(ScriptParser.parse(Path.of("models", model)).withPreferences(opts));
    }

    @Test
    void expressionsRoundTrip() {
        for (String s : List.of("1 + X + Y", "w[m].length", "(a + b) * c", "a - (b - c)", "X * Y"))
            assertEquals(s, JavaRenderer.expr(ExprParser.parse(s)));
        assertInstanceOf(Expr.Bin.class, ExprParser.parse("1 + X + Y"));
    }

    @Test
    void ldaStructure() throws Exception {
        MixNet lda = load("lda.mxn", Map.of());
        assertEquals("LdaGibbsSampler", lda.className());
        assertEquals(List.of("z"), lda.hidden().stream().map(MixNet.Edge::var).toList());
        assertEquals(NodeKind.SEQUENCE, lda.nodes().get(0).kind());
        assertEquals(NodeKind.TOPIC, lda.nodes().get(1).kind());
        assertEquals("nmz", lda.nodes().get(0).counts());
        assertEquals(1, lda.groups().size());
    }

    @Test
    void dependencyGroups() throws Exception {
        // PAM5: x, y, z are coupled through thetax[m,x] -> y and thetay[m,y] -> z
        assertEquals(List.of(List.of("x", "y", "z")),
            load("pam.mxn", Map.of("indepSamplers", "0")).groups().stream().map(MixNet.Group::edges).toList());
        assertEquals(3, load("pam.mxn", Map.of("indepSamplers", "1")).groups().size());
        MixNet pam4 = load("pam4.mxn", Map.of());
        assertEquals(List.of("x", "y"), pam4.groups().get(0).edges());
        assertEquals(MixNet.HyperShape.GROUPED, pam4.nodes().get(1).hyper().shape());
    }

    @Test
    void classNamesFollowOptions() throws Exception {
        assertEquals("Pam5ipGibbsSampler",
            load("pam.mxn", Map.of("indepSamplers", "1", "fastParallel", "1")).className());
        assertEquals("Hpam2GibbsSampler", load("hpam2.mxn", Map.of("indepSamplers", "0")).className());
    }

    @Test
    void customSelectorWithShorthandAndIdle() {
        SelectorCode sc = SelectorCode.parse("if (x == 0) k = IDLE; else k = [x,y]; // [a,b] in comment", v -> v
            .toUpperCase());
        assertTrue(sc.uses("IDLE"));
        assertEquals("if (hx == 0) ksel = -1; else ksel = ((hx) * Y + hy); // [a,b] in comment",
            sc.render(Map.of("x", "hx", "y", "hy", "k", "ksel", "IDLE", "-1")));
    }

    /** scripts of thesis Fig. 6.6 that need structures not generated yet, with the structure they need */
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"slda.mxn, N5", "bilda.mxn, C2B over roots"})
    void pendingModelsParseAndNameTheirStructure(String model, String structure) throws Exception {
        var script = ScriptParser.parse(Path.of("models", model));
        assertNotNull(script.name());
        var e = assertThrows(UnsupportedStructureException.class, () -> Analyzer.analyse(script));
        assertEquals(structure, e.structure(), e.getMessage());
    }

    @Test
    void nodeInstancesShareTheirStatistics() throws Exception {
        // ETT1: theta used by words (x) and tags (xc), E2 branches of the author node
        MixNet ett1 = load("ett1.mxn", Map.of());
        var thetas = ett1.nodes().stream().filter(n -> n.param().equals("theta")).toList();
        assertEquals(2, thetas.size());
        assertEquals(thetas.get(0).counts(), thetas.get(1).counts());
        assertEquals(List.of("words", "tags"), ett1.sequences().stream().map(MixNet.Sequence::label).toList());
        assertEquals(List.of(List.of("x", "z"), List.of("xc", "y")), ett1.groups().stream().map(MixNet.Group::edges)
            .toList());
        assertEquals("eta", ett1.edge("x").filter());
        // ETT2: u filtered by the tags of the document, sampled jointly with x and z (10.11)
        MixNet ett2 = load("ett2.mxn", Map.of());
        assertEquals(List.of(List.of("x", "z", "u")), ett2.groups().stream().map(MixNet.Group::edges).toList());
        assertEquals("tagset", ett2.edge("u").filter());
        // ETT3: C3A, two instances of phi emit w; the sampler splits into {x, zx} and {u, zu} (10.15)
        MixNet ett3 = load("ett3.mxn", Map.of());
        assertEquals(List.of(List.of("x", "zx"), List.of("u", "zu")), ett3.groups().stream()
            .map(MixNet.Group::edges).toList());
        assertTrue(ett3.edge("w").structure().contains("C3A"), ett3.edge("w").structure());
        // SRCM: the coupled node phi2 is an instance of phi (C5)
        MixNet srcm = load("srcm.mxn", Map.of());
        assertEquals(2, srcm.nodes().stream().filter(n -> n.param().equals("phi")).count());
    }

    @Test
    void subSequences() throws Exception {
        // LDCC: words are a sub-sequence of the latent segments (E1S); y and z are sampled separately
        MixNet ldcc = load("ldcc.mxn", Map.of());
        assertEquals(List.of("m", "s", "n"), ldcc.sequence("w").indices());
        assertEquals("y", ldcc.sequence("w").parent());
        assertTrue(ldcc.sequence("y").latent());
        assertEquals("w", ldcc.sequence().var());
        assertEquals(MixNet.EdgeKind.POSITION, ldcc.edge("s").kind());
        assertEquals(MixNet.EdgeKind.HIDDEN, ldcc.edge("y").kind());
        assertEquals(List.of(List.of("y"), List.of("z")), ldcc.groups().stream().map(MixNet.Group::edges).toList());
        MixNet.Node thetay = ldcc.nodes().get(1);
        assertEquals(NodeKind.SEQUENCE, thetay.kind());
        assertEquals(List.of("s", "y"), thetay.deps());
        assertEquals(List.of("s"), thetay.componentEdges());
        assertTrue(ldcc.aggregates(thetay, ldcc.group("y")));
        assertFalse(ldcc.aggregates(thetay, ldcc.group("z")));
        assertTrue(ldcc.edge("z").structure().contains("E1S"), ldcc.edge("z").structure());
    }

    @Test
    void unsupportedStructuresAreReported() {
        String script = """
            mixnet = bad
            nodes:
            	a = theta : M, K | alpha : 1
            	b = phi : K, V | beta : 1
            	c = psi : K, V | beta : 1
            sequences:
            	words = w : m, n : M, w[m].length : W
            edges:
            words = w ::
            	document = m : M
            	topic = z : K
            	word = w : V
            network:
            	m >> theta >> z
            	z >> phi >> w
            	z >> psi >> w
            """;
        var e = assertThrows(IllegalArgumentException.class, () -> MixNetKernelGenerator.analyse(script, "bad"));
        assertTrue(e.getMessage().contains("C3"), e.getMessage());
    }

    @Test
    void diagramsOfAllScripts() throws Exception {
        assertEquals("""
            flowchart LR
              t_m(("m"))
              theta("θ[m] | α")
              phi("φ[z] | β")
              t_w(("w"))
              t_m -- "m [M]" --> theta
              theta -- "z [K]" --> phi
              phi -- "w [V]" --> t_w
            """, Diagram.mermaid(ScriptParser.parse(Path.of("models", "lda.mxn"))));
        // C3: one node with two inputs; C5: two coupled nodes; N2: observed nodes
        String ett3 = Diagram.mermaid(ScriptParser.parse(Path.of("models", "ett3.mxn")));
        assertTrue(ett3.contains("theta -- \"zx [K]\" --> phi") && ett3.contains("zeta -- \"zu [K]\" --> phi"));
        assertTrue(ett3.contains("eta{{\"η[m]\"}}"));
        assertTrue(Diagram.dot(ScriptParser.parse(Path.of("models", "srcm.mxn"))).contains("phi -> phi2 [style=dotted"));
        // every script draws, also those the sampler generator rejects
        try (var files = java.nio.file.Files.list(Path.of("models"))) {
            for (Path f : files.filter(f -> f.toString().endsWith(".mxn")).toList()) {
                var script = ScriptParser.parse(f);
                String d = Diagram.mermaid(script);
                for (var l : script.network()) assertTrue(d.contains("  " + l.param()), f + ": " + l.param());
            }
        }
    }
}
