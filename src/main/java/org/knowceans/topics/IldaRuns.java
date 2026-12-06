/*
 * (C) 2026, lda-simple revival of knowceans-ilda (Heinrich 2011). GPL v3.
 */
package org.knowceans.topics;

import java.io.PrintStream;
import java.util.Arrays;
import java.util.Locale;
import java.util.Random;

import org.knowceans.corpus.NumCorpus;
import org.knowceans.corpus.VisCorpus;
import org.knowceans.topics.simple.IldaGibbs;
import org.knowceans.topics.simple.LdaGibbs;
import org.knowceans.util.CokusRandom;

/**
 * Convergence and evaluation runs of the HDP sampler {@link IldaGibbs} over
 * several seeds, against LDA ({@link LdaGibbs}) with the number of topics and
 * the hyperparameters ILDA found. By default on the 10-bar corpus of {@link VisCorpus} (1000 documents
 * of 200 words, corpus seed 4711), where the true topics are known.
 *
 * <p>
 * For each seed: the number of topics K, the number of topics with at least 1
 * % of the tokens (K1%), on bars the number of bars recovered (a topic with
 * cosine similarity above 0.9 to the bar), the held-out perplexity, the
 * hyperparameters alpha, beta, gamma, the number of tables T and the seconds
 * per iteration.
 *
 * <p>
 * Usage: {@code IldaRuns [iterations [seeds [corpus [docs [first seed [split-merge [report]]]]]]]}, corpus
 * {@code bars} (default), {@code tehbars} (the bars demo of Teh's npbayes,
 * {@link VisCorpus#generateTehBarsCorpus}) or a file base such as {@code data/nips/nips};
 * Markdown to stdout; progress every report iterations (default 10) to stderr.
 * Options anywhere: {@code --alpha=}, {@code --beta=}, {@code --gamma=} (initial
 * values, default 1, 0.1, 1.5), {@code --estimate-beta} (the 2011 MAP estimate;
 * default since 2026: beta fixed), and the Gamma hyperpriors
 * {@code --alpha-prior=shape,rate}, {@code --beta-prior=}, {@code --gamma-prior=}
 * (default: the 2011 values).
 */
public final class IldaRuns {

    public static void main(String[] args) {
        Locale.setDefault(Locale.US);
        // options --name=value anywhere, the rest positional
        java.util.Map<String, String> opt = new java.util.HashMap<>();
        args = Arrays.stream(args).filter(a -> {
            if (!a.startsWith("--")) return true;
            int e = a.indexOf('=');
            opt.put(e < 0 ? a.substring(2) : a.substring(2, e), e < 0 ? "" : a.substring(e + 1));
            return false;
        }).toArray(String[]::new);
        double alpha0 = Double.parseDouble(opt.getOrDefault("alpha", "1"));
        double beta0 = Double.parseDouble(opt.getOrDefault("beta", "0.1"));
        double gamma0 = Double.parseDouble(opt.getOrDefault("gamma", "1.5"));
        double[] alphaPrior = pair(opt.get("alpha-prior")), betaPrior = pair(opt.get("beta-prior")),
            gammaPrior = pair(opt.get("gamma-prior"));
        // beta fixed by default (2026 fix); --estimate-beta: the 2011 MAP estimate
        boolean fixBeta = !opt.containsKey("estimate-beta");
        int niter = args.length > 0 ? Integer.parseInt(args[0]) : 500;
        int nseeds = args.length > 1 ? Integer.parseInt(args[1]) : 5;
        String data = args.length > 2 ? args[2] : "bars";
        int docs = args.length > 3 ? Integer.parseInt(args[3]) : 0;
        int first = args.length > 4 ? Integer.parseInt(args[4]) : 1;
        int sm = args.length > 5 ? Integer.parseInt(args[5]) : 0;
        int niterq = 20, every = Math.max(1, niter / 5);
        // progress on stderr every `report` iterations, with the perplexity every `every`
        int report = args.length > 6 ? Integer.parseInt(args[6]) : 10;
        boolean bars = data.equals("bars") || data.equals("tehbars");
        int barsK = 10;
        double[][] truth = bars ? bars(barsK) : null;
        PrintStream out = System.out;

        out.printf("ILDA (K0 = 0, alpha = %s, beta = %s, gamma = %s, %s%s) on %s (90/10 split), "
            + "%d iterations, %d query iterations; LDA with K = ILDA's K1%%, "
            + "alpha = ILDA's alpha / K and ILDA's beta (fixed)%n%n",
            alpha0, beta0, gamma0, (fixBeta ? "beta fixed, alpha and gamma sampled" : "all sampled, beta by the 2011 MAP estimate")
                + (alphaPrior != null ? ", alpha ~ Gamma(" + alphaPrior[0] + ", " + alphaPrior[1] + ")" : "")
                + (betaPrior != null ? ", beta prior Gamma(" + betaPrior[0] + ", " + betaPrior[1] + ")" : "")
                + (gammaPrior != null ? ", gamma ~ Gamma(" + gammaPrior[0] + ", " + gammaPrior[1] + ")" : "")
                + (alphaPrior == null && gammaPrior == null ? ", 2011 hyperpriors of alpha and gamma" : ""),
            sm > 0 ? ", " + sm + " split-merge proposals per iteration" : "", data.equals("bars")
                ? "10 bars (1000 x 200, corpus seed 4711)" : data.equals("tehbars")
                ? "Teh's bars demo (" + (docs > 0 ? docs : 50) + " x 50, 1-3 bars per document, noise 0.01, corpus seed 4711)"
                : data
                + (docs > 0 ? " (" + docs + " documents)" : ""), niter, niterq);
        out.println("Trace (seed, iteration: K / K1% / ppx):");
        out.println();
        StringBuilder table = new StringBuilder();
        table.append("| seed | K | K1% | " + (bars ? "bars | " : "")
            + "ILDA ppx | LDA ppx | alpha | beta | gamma | T | ILDA s / it | LDA s / it |\n");
        table.append("|---" + "|---".repeat(bars ? 11 : 10) + "|\n");
        double[] sum = new double[6];
        for (int i = 0; i < nseeds; i++) {
            // CokusRandom seeds with seed | 1: odd seeds 2 apart
            long seed = first + 2 * i;
            NumCorpus corpus = corpus(data, docs, barsK);
            Random rand = new CokusRandom(seed);
            corpus.split(10, 0, rand);
            int[][] w = ((NumCorpus) corpus.getTrainCorpus()).getDocWords(rand);
            int[][] wq = ((NumCorpus) corpus.getTestCorpus()).getDocWords(rand);
            int V = corpus.getNumTerms();
            IldaGibbs g = new IldaGibbs(w, wq, 0, V, alpha0, beta0, gamma0, rand);
            g.splitMerge = sm;
            g.setFixedBeta(fixBeta);
            if (alphaPrior != null) g.setAlphaPrior(alphaPrior[0], alphaPrior[1]);
            if (betaPrior != null) g.setBetaPrior(betaPrior[0], betaPrior[1]);
            if (gammaPrior != null) g.setGammaPrior(gammaPrior[0], gammaPrior[1]);
            g.init();
            StringBuilder trace = new StringBuilder("seed " + seed + ":");
            long t0 = System.nanoTime();
            for (int it = 0; it < niter;) {
                int n = Math.min(Math.min(report, every - it % every), niter - it);
                g.run(n);
                it += n;
                String p = "";
                if (it % every == 0 || it == niter) {
                    double pp = ppx(g, niterq);
                    trace.append(String.format(" %d: %d / %d / %.2f;", it, g.getK(), k1(g.getTopicCounts()), pp));
                    p = String.format(", ppx %.2f", pp);
                }
                double[] hh = g.getHyper();
                System.err.printf("seed %d ILDA iteration %d: K %d, K1%% %d, alpha %.3f, beta %.4f, gamma %.3f%s, "
                    + "%.2f s / iteration, %.0f s%n", seed, it, g.getK(), k1(g.getTopicCounts()), hh[0], hh[1], hh[2],
                    p, (System.nanoTime() - t0) / 1e9 / it, (System.nanoTime() - t0) / 1e9);
            }
            double sec = (System.nanoTime() - t0) / 1e9 / niter;
            out.println(trace.substring(0, trace.length() - 1) + (sm > 0 ? String.format(
                " (splits %d / %d, merges %d / %d)", g.splitsAccepted, g.splitsProposed, g.mergesAccepted,
                g.mergesProposed) : ""));
            int[] nk = g.getTopicCounts();
            int K1 = k1(nk);
            double ppx = ppx(g, niterq);
            double[] h = g.getHyper();
            int rec = bars ? recovered(truth, g.getPhi()) : 0;

            // LDA with ILDA's K1% and the hyperparameters ILDA found
            int KL = Math.max(1, K1);
            LdaGibbs lda = new LdaGibbs(w, wq, KL, V, h[0] / KL, h[1], new CokusRandom(seed));
            PrintStream so = System.out;
            System.setOut(new PrintStream(PrintStream.nullOutputStream()));
            double lsec, lppx;
            try {
                lda.init();
                t0 = System.nanoTime();
                // LdaGibbs has fixed hyperparameters, so chunks give the same chain
                for (int it = 0; it < niter;) {
                    int n = Math.min(report, niter - it);
                    lda.run(n);
                    it += n;
                    System.err.printf("seed %d LDA (K = %d) iteration %d: %.2f s / iteration%n", seed, KL, it,
                        (System.nanoTime() - t0) / 1e9 / it);
                }
                lsec = (System.nanoTime() - t0) / 1e9 / niter;
                lppx = ppx(lda, niterq);
            } finally {
                System.setOut(so);
            }
            table.append(String.format("| %d | %d | %d | %s%.2f | %.2f | %.2f | %.3f | %.2f | %.0f | %.3f | %.3f |\n",
                seed, g.getK(), K1, bars ? rec + " | " : "", ppx, lppx, h[0], h[1], h[2], g.getTables(), sec, lsec));
            sum[0] += g.getK();
            sum[1] += K1;
            sum[2] += rec;
            sum[3] += ppx;
            sum[4] += lppx;
        }
        out.println();
        out.print(table);
        int n = nseeds;
        out.printf("| mean | %.1f | %.1f | %s%.2f | %.2f | | | | | | |%n", sum[0] / n, sum[1] / n,
            bars ? String.format("%.1f | ", sum[2] / n) : "", sum[3] / n, sum[4] / n);
    }

    /** "shape,rate" */
    static double[] pair(String s) {
        if (s == null) return null;
        String[] f = s.split(",");
        return new double[] {Double.parseDouble(f[0]), Double.parseDouble(f[1])};
    }

    static NumCorpus corpus(String data, int docs, int barsK) {
        if (data.equals("bars")) {
            return VisCorpus.generateLdaCorpus(barsK, 1000, 200, new CokusRandom(4711));
        }
        if (data.equals("tehbars")) {
            // the bars demo of Teh's npbayes package; docs > 0: number of documents
            return VisCorpus.generateTehBarsCorpus(barsK / 2, 0.01, docs > 0 ? docs : 50, 50,
                new CokusRandom(4711));
        }
        NumCorpus c = new NumCorpus(data + ".corpus");
        if (docs > 0) c.reduce(docs, new CokusRandom(4711));
        return c;
    }

    static double ppx(Object g, int niterq) {
        if (g instanceof IldaGibbs i) {
            i.initq();
            i.runq(niterq);
            return i.ppx();
        }
        LdaGibbs l = (LdaGibbs) g;
        l.initq();
        l.runq(niterq);
        return l.ppx();
    }

    /** number of topics with at least 1 % of the tokens */
    static int k1(int[] nk) {
        long W = Arrays.stream(nk).asLongStream().sum();
        return (int) Arrays.stream(nk).filter(c -> c >= 0.01 * W).count();
    }

    /** the true bar topics of {@link VisCorpus#generateLdaCorpus} */
    static double[][] bars(int K) {
        int K2 = K >> 1;
        double[][] phi = new double[K][K2 * K2];
        for (int k = 0; k < K2; k++) {
            for (int i = 0; i < K2; i++) {
                phi[k][i + k * K2] = 1. / K2;
                phi[k + K2][i * K2 + k] = 1. / K2;
            }
        }
        return phi;
    }

    /** number of true topics with a sampled topic of cosine similarity above 0.9 */
    static int recovered(double[][] truth, double[][] phi) {
        int r = 0;
        for (double[] b : truth) {
            for (double[] p : phi) {
                if (cos(b, p) > 0.9) {
                    r++;
                    break;
                }
            }
        }
        return r;
    }

    static double cos(double[] a, double[] b) {
        double ab = 0, aa = 0, bb = 0;
        for (int i = 0; i < a.length; i++) {
            ab += a[i] * b[i];
            aa += a[i] * a[i];
            bb += b[i] * b[i];
        }
        return ab / Math.sqrt(aa * bb);
    }
}
