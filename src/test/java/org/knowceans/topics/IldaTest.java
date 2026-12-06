/*
 * (C) 2026, lda-simple revival of knowceans-ilda (Heinrich 2011). GPL v3.
 */
package org.knowceans.topics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.knowceans.corpus.NumCorpus;
import org.knowceans.corpus.VisCorpus;
import org.knowceans.topics.simple.IldaGibbs;
import org.knowceans.util.CokusRandom;
import org.knowceans.util.RandomSamplers;
import org.knowceans.util.Samplers;

/**
 * The 2026 fixes of the HDP sampler {@link IldaGibbs} and of the Antoniak
 * table sampler it uses.
 */
class IldaTest {

    /** E[tables] of a CRP(alpha) after n customers */
    static double exactTables(double alpha, int n) {
        double e = 0;
        for (int i = 0; i < n; i++) e += alpha / (alpha + i);
        return e;
    }

    @Test
    void antoniakMeanMatchesTheCrpOnRepeatedCalls() {
        RandomSamplers samp = new RandomSamplers(new CokusRandom(4711));
        for (double alpha : new double[] {0.1, 1, 5}) {
            for (int n : new int[] {1, 2, 50, 400}) {
                int R = 20000;
                double sum = 0, sums = 0;
                // repeated calls with the same n corrupted the Stirling cache
                for (int r = 0; r < R; r++) {
                    sum += samp.randAntoniak(alpha, n);
                    sums += Samplers.randAntoniak(alpha, n);
                }
                double e = exactTables(alpha, n);
                double tol = 0.05 * e + 0.02;
                assertEquals(e, sum / R, tol, "RandomSamplers alpha " + alpha + " n " + n);
                assertEquals(e, sums / R, tol, "Samplers alpha " + alpha + " n " + n);
            }
        }
    }

    static int[][][] bars(long seed) {
        NumCorpus c = VisCorpus.generateLdaCorpus(10, 500, 100, new CokusRandom(4711));
        Random rand = new CokusRandom(seed);
        c.split(10, 0, rand);
        return new int[][][] {((NumCorpus) c.getTrainCorpus()).getDocWords(rand),
            ((NumCorpus) c.getTestCorpus()).getDocWords(rand)};
    }

    @Test
    void barsAreRecoveredAndTheStateStaysConsistent() {
        int[][][] d = bars(1);
        int W = Arrays.stream(d[0]).mapToInt(x -> x.length).sum();
        IldaGibbs g = new IldaGibbs(d[0], d[1], 0, 25, 1, 0.1, 1.5, new CokusRandom(1));
        g.init();
        for (int i = 0; i < 6; i++) {
            // chunked like TopicRun --eval; hyperparameters are sampled from
            // the 10th iteration of all chunks on
            g.run(50);
            assertEquals(W, Arrays.stream(g.getTopicCounts()).sum());
            assertEquals(g.getK(), g.getPhi().length);
            g.initq();
            g.runq(10);
            assertTrue(g.ppx() < 25, "perplexity " + g.ppx());
        }
        int K1 = IldaRuns.k1(g.getTopicCounts());
        assertTrue(K1 >= 10 && K1 <= 13, "K1% " + K1);
        assertEquals(10, IldaRuns.recovered(IldaRuns.bars(10), g.getPhi()));
        // alpha near the true document Dirichlet precision K * 1
        double[] h = g.getHyper();
        assertTrue(h[0] > 5 && h[0] < 15, "alpha " + h[0]);
        // packing removes gaps; sampling and querying continue
        g.packTopics();
        g.run(5);
        assertEquals(W, Arrays.stream(g.getTopicCounts()).sum());
        g.initq();
        g.runq(10);
        assertTrue(g.ppx() < 25);
    }

    @Test
    void fixedKKeepsItsTopicsAndHyperparameters() {
        int[][][] d = bars(3);
        IldaGibbs g = new IldaGibbs(d[0], d[1], 10, 25, 1, 0.1, 0, new CokusRandom(3));
        g.init();
        g.run(30);
        assertEquals(10, g.getK());
        double[] h = g.getHyper();
        // alpha and gamma are not sampled without tables (alpha was 0)
        assertEquals(1, h[0]);
        assertEquals(0, h[2]);
        g.initq();
        g.runq(10);
        assertTrue(g.ppx() < 25, "perplexity " + g.ppx());
    }
}
