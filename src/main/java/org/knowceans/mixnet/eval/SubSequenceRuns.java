/*
 * (C) 2026, lda-simple revival of the Gibbs meta-sampler (Heinrich 2009/2012). GPL v3.
 */
package org.knowceans.mixnet.eval;

import java.io.OutputStream;
import java.io.PrintStream;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

import org.knowceans.corpus.NumCorpus;
import org.knowceans.corpus.SideData;
import org.knowceans.mixnet.MixNetKernelGenerator;
import org.knowceans.mixnet.gen.SamplerGenerator;
import org.knowceans.mixnet.model.Analyzer;
import org.knowceans.mixnet.model.MixNet;
import org.knowceans.mixnet.spec.ScriptParser;
import org.knowceans.util.CokusRandom;

/**
 * Sub-sequences (E1S): LDCC ({@code models/ldcc.mxn}) against LDA
 * ({@code models/lda.mxn}) with the same number of word topics, over several
 * seeds, by default on the synthetic segmented corpus of
 * {@code data/synthetic/ldcc.py}. Reports the held-out perplexity of both and,
 * if the corpus has true segment topics ({@code <corpus>.segtopics}), the
 * purity of LDCC's segment topics (each sampled topic counted with its
 * majority true topic).
 *
 * <p>
 * Usage: {@code SubSequenceRuns [iterations [seeds [corpus [K L]]]]}, Markdown
 * to stdout. A corpus without paragraphs is cut into segments of the script's
 * segmentLength.
 */
public final class SubSequenceRuns {

    static String data = "data/synthetic/ldcc";

    public static void main(String[] args) throws Exception {
        int niter = args.length > 0 ? Integer.parseInt(args[0]) : 200;
        int nseeds = args.length > 1 ? Integer.parseInt(args[1]) : 5;
        if (args.length > 2) data = args[2];
        String K = args.length > 3 ? args[3] : "10", L = args.length > 4 ? args[4] : "5";
        int niterq = 20;
        Class<?> ldcc = compile("ldcc.mxn", Map.of("K", K, "L", L));
        Class<?> lda = compile("lda.mxn", Map.of("K", K));
        int[][] truth = java.nio.file.Files.exists(Path.of(data + ".segtopics")) ? SideData.read(data + ".segtopics")
            : null;
        PrintStream out = System.out;
        out.printf(Locale.ROOT, "LDCC (K = %s, L = %s) and LDA (K = %s) on %s (90/10 split), %d iterations, %d query "
            + "iterations, other parameters of the scripts%n%n", K, L, K, data, niter, niterq);
        out.println("| seed | LDA ppx | LDCC ppx | LDCC segment-topic purity | LDA s / iteration | LDCC s / iteration |");
        out.println("|---|---|---|---|---|---|");
        double[] sum = new double[3];
        for (int i = 0; i < nseeds; i++) {
            // CokusRandom seeds with seed | 1, so seeds 2k and 2k + 1 give the same run
            long seed = 4711 + 2 * i;
            double[] rl = train(lda, seed, niter, niterq, null);
            double[] r = train(ldcc, seed, niter, niterq, truth);
            out.printf(Locale.ROOT, "| %d | %.2f | %.2f | %s | %.3f | %.3f |%n", seed, rl[0], r[0], truth == null ? "–"
                : String.format(Locale.ROOT, "%.3f", r[1]), rl[2], r[2]);
            double pl = rl[0];
            sum[0] += pl;
            sum[1] += r[0];
            sum[2] += r[1];
        }
        out.printf(Locale.ROOT, "| mean | %.2f | %.2f | %s | | |%n", sum[0] / nseeds, sum[1] / nseeds, truth == null
            ? "–" : String.format(Locale.ROOT, "%.3f", sum[2] / nseeds));
    }

    static Class<?> compile(String model, Map<String, String> prefs) throws Exception {
        MixNet net = Analyzer.analyse(ScriptParser.parse(Path.of("models", model)).withPreferences(prefs));
        return MixNetKernelGenerator.compile(net.options().pkg() + "." + net.className(),
            SamplerGenerator.generateSource(net));
    }

    /** @return perplexity, purity of the segment topics (if truth is given), seconds per iteration */
    static double[] train(Class<?> c, long seed, int niter, int niterq, int[][] truth) throws Exception {
        PrintStream out = System.out;
        System.setOut(new PrintStream(OutputStream.nullOutputStream()));
        Object s;
        NumCorpus corpus;
        try {
            s = c.getMethod("create", String.class, int.class, Random.class).invoke(null, data, 0,
                new CokusRandom(seed));
            // the factory's split: same seed, no draws before it
            corpus = new NumCorpus(data + ".corpus");
        } finally {
            System.setOut(out);
        }
        c.getMethod("init").invoke(s);
        long t0 = System.nanoTime();
        c.getMethod("run", int.class).invoke(s, niter);
        double sec = (System.nanoTime() - t0) / 1e9 / niter;
        c.getMethod("initq").invoke(s);
        c.getMethod("runq", int.class).invoke(s, niterq);
        double ppx = (Double) c.getMethod("ppx").invoke(s);
        if (truth == null) return new double[] {ppx, 0, sec};
        corpus.split(10, 1, new CokusRandom(seed));
        int[] docs = corpus.getOrigDocIds()[0];
        Field yf = c.getDeclaredField("y");
        yf.setAccessible(true);
        int[][] y = (int[][]) yf.get(s);
        int L = Arrays.stream(truth).flatMapToInt(Arrays::stream).max().orElse(0) + 1;
        int[][] confusion = new int[L][L];
        int segs = 0;
        for (int m = 0; m < y.length; m++)
            for (int j = 0; j < y[m].length; j++, segs++) confusion[y[m][j]][truth[docs[m]][j]]++;
        int agree = 0;
        for (int[] row : confusion) agree += Arrays.stream(row).max().orElse(0);
        return new double[] {ppx, agree / (double) segs, sec};
    }
}
