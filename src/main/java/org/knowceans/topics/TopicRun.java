/*
 * Command-line driver for the knowceans-ilda samplers (lda-simple).
 * License: GPL v3, like the samplers it drives.
 */
package org.knowceans.topics;

import java.io.File;
import java.util.Locale;
import java.util.Random;

import org.knowceans.corpus.CorpusResolver;
import org.knowceans.corpus.NumCorpus;
import org.knowceans.corpus.VisCorpus;
import org.knowceans.topics.simple.ISimpleGibbs;
import org.knowceans.topics.simple.ISimplePpx;
import org.knowceans.topics.simple.ISimpleQueryGibbs;
import org.knowceans.topics.simple.IldaGibbs;
import org.knowceans.topics.simple.LdaGibbs;
import org.knowceans.topics.simple.LdaTopics;
import org.knowceans.util.CokusRandom;
import org.knowceans.util.IndexQuickSort;
import org.knowceans.util.StopWatch;

/**
 * Headless command-line runner for the Gibbs samplers in this repository:
 * <ul>
 * <li><b>lda</b> -- {@link LdaGibbs}, finite LDA collapsed Gibbs sampler
 * (knowceans-ilda 0.96)</li>
 * <li><b>ilda</b> -- {@link IldaGibbs}, infinite LDA / HDP direct-assignment
 * sampler, version 0.95 (knowceans-ilda 0.96)</li>
 * <li><b>ilda-paper</b> -- {@link org.knowceans.topics.paper.IldaGibbs},
 * version 0.9 exactly as listed in the appendix of the ILDA paper (TN2011/1)</li>
 * </ul>
 * The original main() methods of the samplers hard-code the corpus path and
 * open a Swing window; this runner makes all settings configurable and runs
 * without a display.
 */
public class TopicRun {

    static void usage() {
        System.out.println(String.join("\n", //
            "usage: TopicRun [options]", //
            "  --model lda|ilda|ilda-paper   sampler (default ilda)", //
            "  --corpus FILEBASE|synthetic   corpus file base without .corpus", //
            "                                (default data/nips/nips)", //
            "  --docs N        use only the first N documents (default all)", //
            "  --iter N        Gibbs iterations (default 200)", //
            "  --iterq N       query iterations for test perplexity (default 10)", //
            "  --eval N        report test perplexity every N iterations", //
            "                  (default 0 = before and after training only)", //
            "  --K N           lda: number of topics (default 50);", //
            "                  ilda: initial number of topics (default 0)", //
            "  --alpha X       (default lda 0.1, ilda 1.0)", //
            "  --beta X        (default 0.1)", //
            "  --gamma X       ilda root DP precision (default 1.5)", //
            "  --seed N        random seed (default 56567651)", //
            "  --folds N       1/N of the documents is held out (default 10)", //
            "  --top N         top terms printed per topic (default 10)", //
            "  --synth-K N     synthetic: number of bar topics, even (default 10)", //
            "  --synth-M N     synthetic: number of documents (default 1000)", //
            "  --synth-N N     synthetic: words per document (default 200)", //
            "  --synth-seed N  synthetic: corpus seed, 0 = unseeded (default 4711)"));
    }

    public static void main(String[] args) {
        Locale.setDefault(Locale.US);
        String model = "ilda";
        String filebase = "data/nips/nips";
        int docs = 0, niter = 200, niterq = 10, eval = 0, seed = 56567651;
        int folds = 10, top = 10;
        Integer K = null;
        Double alpha = null;
        double beta = 0.1, gamma = 1.5;
        int synthK = 10, synthM = 1000, synthN = 200, synthSeed = 4711;

        try {
            for (int i = 0; i < args.length; i++) {
                String a = args[i];
                if (a.equals("-h") || a.equals("--help")) {
                    usage();
                    return;
                }
                if (i + 1 >= args.length) {
                    throw new IllegalArgumentException("missing value for " + a);
                }
                String v = args[++i];
                switch (a) {
                case "--model": model = v; break;
                case "--corpus": filebase = v; break;
                case "--docs": docs = Integer.parseInt(v); break;
                case "--iter": niter = Integer.parseInt(v); break;
                case "--iterq": niterq = Integer.parseInt(v); break;
                case "--eval": eval = Integer.parseInt(v); break;
                case "--K": K = Integer.parseInt(v); break;
                case "--alpha": alpha = Double.parseDouble(v); break;
                case "--beta": beta = Double.parseDouble(v); break;
                case "--gamma": gamma = Double.parseDouble(v); break;
                case "--seed": seed = Integer.parseInt(v); break;
                case "--folds": folds = Integer.parseInt(v); break;
                case "--top": top = Integer.parseInt(v); break;
                case "--synth-K": synthK = Integer.parseInt(v); break;
                case "--synth-M": synthM = Integer.parseInt(v); break;
                case "--synth-N": synthN = Integer.parseInt(v); break;
                case "--synth-seed": synthSeed = Integer.parseInt(v); break;
                default: throw new IllegalArgumentException("unknown option " + a);
                }
            }
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            usage();
            System.exit(1);
        }
        boolean lda = model.equals("lda");
        if (!lda && !model.equals("ilda") && !model.equals("ilda-paper")) {
            System.err.println("unknown model " + model);
            usage();
            System.exit(1);
        }
        if (K == null) K = lda ? 50 : 0;
        if (alpha == null) alpha = lda ? 0.1 : 1.0;

        // corpus
        Random rand = new CokusRandom(seed);
        NumCorpus corpus;
        CorpusResolver resolver = null;
        boolean synthetic = filebase.equals("synthetic");
        if (synthetic) {
            corpus = VisCorpus.generateLdaCorpus(synthK, synthM, synthN,
                synthSeed != 0 ? new CokusRandom(synthSeed) : null);
            System.out.printf("synthetic bars corpus: %d topics, %d docs x %d words, V = %d%n",
                synthK, synthM, synthN, corpus.getNumTerms());
        } else {
            if (!new File(filebase + ".corpus").exists()) {
                System.err.println("corpus file not found: " + filebase + ".corpus");
                System.exit(1);
            }
            corpus = new NumCorpus(filebase + ".corpus");
            if (new File(filebase + ".vocab").exists()) {
                resolver = new CorpusResolver(filebase);
            }
            if (docs > 0) {
                corpus.reduce(docs, rand);
            }
        }
        corpus.split(folds, 0, rand);
        NumCorpus train = (NumCorpus) corpus.getTrainCorpus();
        NumCorpus test = (NumCorpus) corpus.getTestCorpus();
        int[][] w = train.getDocWords(rand);
        int[][] wq = test.getDocWords(rand);
        int V = corpus.getNumTerms();
        System.out.printf("corpus: %d training docs, %d test docs, V = %d%n",
            w.length, wq.length, V);

        // sampler
        ISimpleGibbs gs;
        if (lda) {
            gs = new LdaGibbs(w, wq, K, V, alpha, beta, rand);
        } else if (model.equals("ilda")) {
            gs = new IldaGibbs(w, wq, K, V, alpha, beta, gamma, rand);
        } else {
            gs = new PaperIlda(new org.knowceans.topics.paper.IldaGibbs(w, wq, K, V,
                alpha, beta, gamma, rand));
        }
        gs.init();
        System.out.println("initialised: " + gs);
        System.out.printf("iteration %d: test perplexity = %.2f%n", 0,
            perplexity(gs, niterq));

        StopWatch.start();
        int chunk = eval > 0 ? eval : niter;
        for (int done = 0; done < niter;) {
            int n = Math.min(chunk, niter - done);
            gs.run(n);
            done += n;
            System.out.printf("iteration %d: test perplexity = %.2f  (%s)%n",
                done, perplexity(gs, niterq), gs);
        }
        System.out.println("sampling time: " + StopWatch.format(StopWatch.stop()));

        // topics
        double[][] phi = null;
        if (gs instanceof LdaGibbs) phi = ((LdaGibbs) gs).getPhi();
        if (gs instanceof IldaGibbs) phi = ((IldaGibbs) gs).getPhi();
        if (gs instanceof PaperIlda) {
            ((PaperIlda) gs).g.packTopics();
            System.out.println("final: " + gs);
            System.out.println("(the paper version has no accessors for topics)");
        }
        if (phi != null && top > 0) {
            printTopics(phi, resolver, top);
        }
    }

    static double perplexity(ISimpleGibbs gs, int niterq) {
        ISimpleQueryGibbs q = (ISimpleQueryGibbs) gs;
        q.initq();
        q.runq(niterq);
        return ((ISimplePpx) gs).ppx();
    }

    static void printTopics(double[][] phi, CorpusResolver resolver, int top) {
        System.out.printf("%d topics:%n", phi.length);
        for (int k = 0; k < phi.length; k++) {
            int[] idx = IndexQuickSort.sort(phi[k]);
            IndexQuickSort.reverse(idx);
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < Math.min(top, idx.length); i++) {
                int t = idx[i];
                String term = resolver != null ? resolver.getTerm(t) : null;
                b.append(' ').append(term != null ? term.trim() : String.valueOf(t));
            }
            System.out.printf("  %3d:%s%n", k, b);
        }
    }

    /**
     * adapter for the paper version, which does not implement the interfaces
     */
    static class PaperIlda implements ISimpleGibbs, ISimpleQueryGibbs, ISimplePpx {
        final org.knowceans.topics.paper.IldaGibbs g;

        PaperIlda(org.knowceans.topics.paper.IldaGibbs g) {
            this.g = g;
        }

        public void init() { g.init(); }
        public void run(int niter) { g.run(niter); }
        public void initq() { g.initq(); }
        public void runq(int niter) { g.runq(niter); }
        public double ppx() { return g.ppx(); }
        public String toString() { return g.toString(); }
    }
}
