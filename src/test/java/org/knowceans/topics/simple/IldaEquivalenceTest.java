/*
 * (C) 2026, lda-simple revival of knowceans-ilda (Heinrich 2011). GPL v3.
 */
package org.knowceans.topics.simple;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Random;

import org.junit.jupiter.api.Test;
import org.knowceans.corpus.NumCorpus;
import org.knowceans.corpus.VisCorpus;
import org.knowceans.util.CokusRandom;

/**
 * {@link IldaGibbs} with primitive arrays gives the same chain, bit for bit, as
 * the version with boxed lists it replaced ({@link IldaGibbsBoxed}): the same
 * topics, counts, serials, table count, hyperparameters and query perplexity,
 * with the HDP, with split-merge moves, with fixed K and across packTopics.
 */
class IldaEquivalenceTest {

    static int[][][] bars(int docs, long seed) {
        NumCorpus c = VisCorpus.generateLdaCorpus(10, docs, 100, new CokusRandom(4711));
        Random rand = new CokusRandom(seed);
        c.split(10, 0, rand);
        return new int[][][] {((NumCorpus) c.getTrainCorpus()).getDocWords(rand),
            ((NumCorpus) c.getTestCorpus()).getDocWords(rand)};
    }

    static void same(IldaGibbs a, IldaGibbsBoxed b, String at, boolean serials) {
        assertEquals(b.getK(), a.getK(), at + ": K");
        assertArrayEquals(b.getTopicCounts(), a.getTopicCounts(), at + ": topic counts");
        if (serials) {
            assertArrayEquals(b.getTopicSerials(), a.getTopicSerials(), at + ": serials");
        }
        assertArrayEquals(b.getHyper(), a.getHyper(), 0, at + ": alpha, beta, gamma");
        assertEquals(b.getTables(), a.getTables(), 0, at + ": tables");
        assertEquals(b.births, a.births, at + ": births");
        assertEquals(b.deaths, a.deaths, at + ": deaths");
        assertEquals(b.splitsAccepted, a.splitsAccepted, at + ": splits");
        assertEquals(b.mergesAccepted, a.mergesAccepted, at + ": merges");
        double[][] pa = a.getPhi(), pb = b.getPhi();
        for (int k = 0; k < pa.length; k++) {
            assertArrayEquals(pb[k], pa[k], 0, at + ": phi " + k);
        }
    }

    static void run(int K0, double gamma, int splitMerge, boolean fixedHyper) {
        int[][][] d = bars(300, 3);
        IldaGibbs a = new IldaGibbs(d[0], d[1], K0, 25, 1, 0.1, gamma, new CokusRandom(5));
        IldaGibbsBoxed b = new IldaGibbsBoxed(d[0], d[1], K0, 25, 1, 0.1, gamma, new CokusRandom(5));
        a.splitMerge = b.splitMerge = splitMerge;
        // the boxed version estimates beta from all counts
        a.setFixedBeta(false);
        a.betaHistogram = false;
        a.setFixedHyper(fixedHyper);
        b.setFixedHyper(fixedHyper);
        a.init();
        b.init();
        same(a, b, "init", true);
        for (int i = 1; i <= 6; i++) {
            a.run(10);
            b.run(10);
            same(a, b, "iteration " + 10 * i, true);
            a.initq();
            b.initq();
            a.runq(5);
            b.runq(5);
            assertEquals(b.ppx(), a.ppx(), 0, "perplexity at iteration " + 10 * i);
        }
        // packTopics relabels the topics; the boxed version did not reorder
        // the serials, so they are not compared after it
        a.packTopics();
        b.packTopics();
        same(a, b, "packTopics", false);
        a.run(10);
        b.run(10);
        same(a, b, "after packTopics", false);
    }

    /**
     * the histogram estimator of beta gives the estimate of the original one
     * up to the rounding of the sums in another order
     */
    @Test
    void betaFromTheHistogramMatchesTheOriginalEstimator() {
        Random r = new CokusRandom(7);
        int K = 30, V = 500;
        int[][] nkt = new int[K][V];
        int[] nk = new int[K];
        int max = 0;
        for (int k = 0; k < K; k++) {
            for (int t = 0; t < V; t++) {
                // sparse, skewed counts as in a topic model
                nkt[k][t] = r.nextDouble() < 0.8 ? 0 : (int) Math.floor(Math.exp(5 * r.nextDouble()));
                nk[k] += nkt[k][t];
                max = Math.max(max, nkt[k][t]);
            }
        }
        long[] hist = new long[max + 1];
        for (int[] row : nkt) {
            for (int c : row) hist[c]++;
        }
        for (double beta0 : new double[] {0.01, 0.1, 1}) {
            double b1 = org.knowceans.util.DirichletEstimation.estimateAlphaMap(nkt, nk, beta0, 0.1, 0.1);
            double b2 = org.knowceans.util.DirichletEstimation.estimateAlphaMapHist(hist, nk, V, beta0, 0.1, 0.1);
            // far below the stopping precision of the fixpoint (1e-5)
            assertEquals(b1, b2, 1e-9 * b1, "beta from " + beta0);
        }
    }

    @Test
    void hdpChainIsUnchanged() {
        run(0, 1.5, 0, false);
    }

    @Test
    void hdpChainWithInitialTopicsIsUnchanged() {
        run(5, 1.5, 0, false);
    }

    @Test
    void splitMergeChainIsUnchanged() {
        run(0, 1.5, 5, false);
    }

    @Test
    void fixedKChainIsUnchanged() {
        run(10, 0, 0, true);
    }
}
