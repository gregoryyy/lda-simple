/*
 * (C) 2026, lda-simple revival of the Gibbs meta-sampler (Heinrich 2009/2012). GPL v3.
 */
package org.knowceans.mixnet;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.knowceans.mixnet.gen.SelectorCode;
import org.knowceans.mixnet.ir.Expr;
import org.knowceans.mixnet.ir.JavaRenderer;
import org.knowceans.mixnet.model.Analyzer;
import org.knowceans.mixnet.model.MixNet;
import org.knowceans.mixnet.model.MixNet.NodeKind;
import org.knowceans.mixnet.model.UnsupportedStructureException;
import org.knowceans.mixnet.spec.ExprParser;
import org.knowceans.mixnet.spec.ScriptParser;

/** parser and analyser: scripts to NoMM models */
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
    @org.junit.jupiter.params.provider.CsvSource({"atm.mxn, N2", "ldcc.mxn, E1S", "slda.mxn, N5", "mmlda.mxn, E2",
        "bilda.mxn, C2B over roots", "srcm.mxn, C5"})
    void pendingModelsParseAndNameTheirStructure(String model, String structure) throws Exception {
        var script = ScriptParser.parse(Path.of("models", model));
        assertNotNull(script.name());
        var e = assertThrows(UnsupportedStructureException.class, () -> Analyzer.analyse(script));
        assertEquals(structure, e.structure(), e.getMessage());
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
}
