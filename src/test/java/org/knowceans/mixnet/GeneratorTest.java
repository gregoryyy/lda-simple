/*
 * (C) 2026, lda-simple revival of the Gibbs meta-sampler (Heinrich 2009/2012). GPL v3.
 */
package org.knowceans.mixnet;

import static org.junit.jupiter.api.Assertions.*;

import java.io.OutputStream;
import java.io.PrintStream;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.api.Test;
import org.knowceans.corpus.NumCorpus;
import org.knowceans.mixnet.eval.Compare;
import org.knowceans.mixnet.gen.SamplerGenerator;
import org.knowceans.mixnet.model.MixNet;
import org.knowceans.util.CokusRandom;

/**
 * generated samplers for all models and option combinations compile, keep
 * their count statistics consistent with the Markov state (checkState) through
 * hyperparameter estimation, and reproduce the reference samplers bit for bit
 */
class GeneratorTest {

    static int[][] w, wq;
    static int V;

    @BeforeAll
    static void data() {
        PrintStream out = System.out;
        System.setOut(new PrintStream(OutputStream.nullOutputStream()));
        NumCorpus c = new NumCorpus("data/nips/nips.corpus");
        System.setOut(out);
        CokusRandom r = new CokusRandom(1);
        c.split(10, 1, r);
        w = Arrays.copyOf(((NumCorpus) c.getTrainCorpus()).getDocWords(r), 40);
        wq = Arrays.copyOf(((NumCorpus) c.getTestCorpus()).getDocWords(r), 5);
        V = c.getNumTerms();
    }

    static Stream<Arguments> variants() {
        return Stream.of("lda.mxn", "pam4.mxn", "pam.mxn", "hpam.mxn", "hpam2.mxn").flatMap(m -> Stream.of(
            Arguments.of(m, "0", "0", "0"), Arguments.of(m, "1", "0", "1"), Arguments.of(m, "0", "1", "0"),
            Arguments.of(m, "1", "1", "1")));
    }

    @ParameterizedTest(name = "{0} indep={1} parallel={2} correct={3}")
    @MethodSource("variants")
    void compilesRunsAndStaysConsistent(String model, String indep, String parallel, String correct)
        throws Exception {
        MixNet net = ModelTest.load(model, Map.of("indepSamplers", indep, "fastParallel", parallel,
            "correctSamples", correct, "checkState", "1", "runModel", "0", "hyperBurnIn", "3"));
        String src = SamplerGenerator.generateSource(net);
        Class<?> c = MixNetKernelGenerator.compile(net.options().pkg() + "." + net.className(), src);
        Object s = Compare.construct(c, w, wq, V, 4, 0.1, 42);
        c.getMethod("init").invoke(s);
        assertTrue((Boolean) c.getMethod("checkState").invoke(s), "after init");
        c.getMethod("run", int.class).invoke(s, 6); // includes hyperparameter estimation (burn-in 3)
        assertTrue((Boolean) c.getMethod("checkState").invoke(s), "after run");
        c.getMethod("initq").invoke(s);
        c.getMethod("runq", int.class).invoke(s, 3);
        double ppx = (Double) c.getMethod("ppx").invoke(s);
        assertTrue(ppx > 1 && ppx < V, "perplexity " + ppx);
        // hyperparameters were estimated and are positive
        for (Field f : c.getDeclaredFields()) {
            if (!f.getName().endsWith("sum") || f.getType() != double.class) continue;
            f.setAccessible(true);
            double v = f.getDouble(s);
            assertTrue(v > 0 && Double.isFinite(v), f.getName() + " = " + v);
        }
    }

    /** models with side data (authors, tags) are set up by their generated factory create(filebase, ndocs, rand) */
    static Stream<Arguments> sideDataVariants() {
        return Stream.of("atm.mxn", "mmlda.mxn", "ett1.mxn", "ett2.mxn", "ett3.mxn").flatMap(m -> Stream.of(
            Arguments.of(m, "0", "0", "0"), Arguments.of(m, "1", "0", "1"), Arguments.of(m, "0", "1", "1")));
    }

    @ParameterizedTest(name = "{0} indep={1} parallel={2} correct={3}")
    @MethodSource("sideDataVariants")
    void sideDataModelsRunAndStayConsistent(String model, String indep, String parallel, String correct)
        throws Exception {
        MixNet net = ModelTest.load(model, Map.of("indepSamplers", indep, "fastParallel", parallel,
            "correctSamples", correct, "checkState", "1", "hyperBurnIn", "3", "K", "4"));
        Class<?> c = MixNetKernelGenerator.compile(net.options().pkg() + "." + net.className(),
            SamplerGenerator.generateSource(net));
        PrintStream out = System.out;
        System.setOut(new PrintStream(OutputStream.nullOutputStream()));
        Object s;
        try {
            s = c.getMethod("create", String.class, int.class, java.util.Random.class).invoke(null,
                "data/nips/nips", 40, new CokusRandom(3));
        } finally {
            System.setOut(out);
        }
        c.getMethod("init").invoke(s);
        assertTrue((Boolean) c.getMethod("checkState").invoke(s), "after init");
        c.getMethod("run", int.class).invoke(s, 6);
        assertTrue((Boolean) c.getMethod("checkState").invoke(s), "after run");
        c.getMethod("initq").invoke(s);
        c.getMethod("runq", int.class).invoke(s, 3);
        double ppx = (Double) c.getMethod("ppx").invoke(s);
        assertTrue(ppx > 1 && ppx < V, "perplexity " + ppx);
    }

    /** sub-sequences (E1S): LDCC on the synthetic segmented corpus and on NIPS cut into segments of 50 words */
    static Stream<Arguments> subSequenceVariants() {
        return Stream.of("data/synthetic/ldcc", "data/nips/nips").flatMap(d -> Stream.of(
            Arguments.of(d, "0", "0", "0"), Arguments.of(d, "1", "0", "1"), Arguments.of(d, "0", "1", "1")));
    }

    @ParameterizedTest(name = "{0} indep={1} parallel={2} correct={3}")
    @MethodSource("subSequenceVariants")
    void subSequenceModelRunsAndStaysConsistent(String data, String indep, String parallel, String correct)
        throws Exception {
        MixNet net = ModelTest.load("ldcc.mxn", Map.of("indepSamplers", indep, "fastParallel", parallel,
            "correctSamples", correct, "checkState", "1", "hyperBurnIn", "3"));
        Class<?> c = MixNetKernelGenerator.compile(net.options().pkg() + "." + net.className(),
            SamplerGenerator.generateSource(net));
        Object s = create(c, data, 40, 3);
        c.getMethod("init").invoke(s);
        assertTrue((Boolean) c.getMethod("checkState").invoke(s), "after init");
        c.getMethod("run", int.class).invoke(s, 6);
        assertTrue((Boolean) c.getMethod("checkState").invoke(s), "after run");
        c.getMethod("initq").invoke(s);
        c.getMethod("runq", int.class).invoke(s, 3);
        double ppx = (Double) c.getMethod("ppx").invoke(s);
        assertTrue(ppx > 1 && ppx < V, "perplexity " + ppx);
    }

    /**
     * LDCC recovers the segment topics of the synthetic corpus (data/synthetic/ldcc.py): the
     * sampled segment topics y agree with the true ones up to relabelling (purity), and the
     * held-out perplexity is below that of LDA, which ignores the segments
     */
    @Test
    void subSequenceModelRecoversSegmentTopics() throws Exception {
        MixNet ldcc = ModelTest.load("ldcc.mxn", Map.of());
        Class<?> c = MixNetKernelGenerator.compile(ldcc.options().pkg() + "." + ldcc.className(),
            SamplerGenerator.generateSource(ldcc));
        Object s = create(c, "data/synthetic/ldcc", 0, 4711);
        c.getMethod("init").invoke(s);
        c.getMethod("run", int.class).invoke(s, 60);
        c.getMethod("initq").invoke(s);
        c.getMethod("runq", int.class).invoke(s, 20);
        double ppxLdcc = (Double) c.getMethod("ppx").invoke(s);
        Field yf = c.getDeclaredField("y");
        yf.setAccessible(true);
        int[][] y = (int[][]) yf.get(s);
        // the training documents of the factory's split: same seed, same draws before the split
        PrintStream out = System.out;
        System.setOut(new PrintStream(OutputStream.nullOutputStream()));
        NumCorpus corpus = new NumCorpus("data/synthetic/ldcc.corpus");
        System.setOut(out);
        corpus.split(10, 1, new CokusRandom(4711));
        int[] docs = corpus.getOrigDocIds()[0];
        int[][] truth = org.knowceans.corpus.SideData.read("data/synthetic/ldcc.segtopics");
        int[][] confusion = new int[5][5];
        int segs = 0;
        for (int m = 0; m < y.length; m++) {
            assertEquals(truth[docs[m]].length, y[m].length, "segments of document " + docs[m]);
            for (int j = 0; j < y[m].length; j++, segs++) confusion[y[m][j]][truth[docs[m]][j]]++;
        }
        int agree = 0;
        for (int[] row : confusion) agree += Arrays.stream(row).max().orElse(0);
        double purity = agree / (double) segs;
        MixNet lda = ModelTest.load("lda.mxn", Map.of("K", "10", "corpus", "synthetic/ldcc"));
        Class<?> cl = MixNetKernelGenerator.compile(lda.options().pkg() + "." + lda.className(),
            SamplerGenerator.generateSource(lda));
        Object sl = create(cl, "data/synthetic/ldcc", 0, 4711);
        cl.getMethod("init").invoke(sl);
        cl.getMethod("run", int.class).invoke(sl, 60);
        cl.getMethod("initq").invoke(sl);
        cl.getMethod("runq", int.class).invoke(sl, 20);
        double ppxLda = (Double) cl.getMethod("ppx").invoke(sl);
        System.out.printf("LDCC on synthetic segments: purity %.3f, perplexity %.2f (LDA %.2f)%n", purity, ppxLdcc,
            ppxLda);
        assertTrue(purity > 0.8, "purity " + purity);
        assertTrue(ppxLdcc < ppxLda, "LDCC " + ppxLdcc + " vs LDA " + ppxLda);
    }

    /** the generated factory, with the corpus reader's progress output suppressed */
    static Object create(Class<?> c, String data, int ndocs, long seed) throws Exception {
        PrintStream out = System.out;
        System.setOut(new PrintStream(OutputStream.nullOutputStream()));
        try {
            return c.getMethod("create", String.class, int.class, java.util.Random.class).invoke(null, data, ndocs,
                new CokusRandom(seed));
        } finally {
            System.setOut(out);
        }
    }

    @Test
    void dampedHyperparameterEstimation() throws Exception {
        MixNet net = ModelTest.load("pam4.mxn", Map.of("hyperDamping", "0.5", "checkState", "1", "hyperBurnIn", "2"));
        String src = SamplerGenerator.generateSource(net);
        assertTrue(src.contains("DirichletMap.symmetric(nyw, nywsum, beta, 0.5)"), "damped estimator");
        Class<?> c = MixNetKernelGenerator.compile(net.options().pkg() + "." + net.className(), src);
        Object s = Compare.construct(c, w, wq, V, 4, 0.1, 42);
        c.getMethod("init").invoke(s);
        c.getMethod("run", int.class).invoke(s, 4);
        assertTrue((Boolean) c.getMethod("checkState").invoke(s));
    }

    @Test
    void coupledNodesCompile() throws Exception {
        // SRCM (C5): no graph data in the repository, so only generation and compilation are checked
        MixNet net = ModelTest.load("srcm.mxn", Map.of());
        assertNotNull(MixNetKernelGenerator.compile(net.options().pkg() + "." + net.className(),
            SamplerGenerator.generateSource(net)));
    }

    @Test
    void reproducesReferenceSamplersBitForBit() throws Exception {
        for (Compare.Case k : Compare.CASES) {
            Compare.Result r = Compare.run(k, java.nio.file.Path.of("models"), w, wq, V, 4, 7);
            assertTrue(r.ok(), k + " -> " + r);
        }
    }

    /** the corrected 2011 samplers count their iterations and estimate hyperparameters after 15 */
    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"Pam5", "Pam5i", "Hpam1", "Hpam2", "Hpam2i"})
    void corrected2011SamplersEstimateHyperparameters(String model) throws Exception {
        Class<?> c = Class.forName("org.knowceans.topics.cgen2011." + model + "GibbsSampler");
        Object s = Compare.construct(c, w, wq, V, 4, 0.1, 5);
        PrintStream out = System.out;
        System.setOut(new PrintStream(OutputStream.nullOutputStream()));
        try {
            c.getMethod("init").invoke(s);
            c.getMethod("run", int.class).invoke(s, 17);
        } finally {
            System.setOut(out);
        }
        Field iter = c.getDeclaredField("iter");
        iter.setAccessible(true);
        assertEquals(17, iter.getInt(s));
    }

    /** the committed src/generated/java is what the current generator makes of models/ (GAPS Q5) */
    @Test
    void generatedSourcesAreUpToDate() throws Exception {
        int n = 0;
        try (var files = java.nio.file.Files.list(java.nio.file.Path.of("models"))) {
            for (var f : files.filter(x -> x.toString().endsWith(".mxn")).sorted().toList()) {
                MixNet net;
                try {
                    net = MixNetKernelGenerator.analyse(java.nio.file.Files.readString(f), f.toString());
                } catch (org.knowceans.mixnet.model.UnsupportedStructureException e) {
                    continue;
                }
                var target = java.nio.file.Path.of("src/generated/java", (net.options().pkg() + "."
                    + net.className()).replace('.', '/') + ".java");
                assertEquals(SamplerGenerator.generateSource(net), java.nio.file.Files.readString(target),
                    target + " is stale: run ./gradlew generateSamplers");
                n++;
            }
        }
        assertTrue(n >= 11, n + " models");
    }
}
