/*
 * (C) 2026, lda-simple revival of the Gibbs meta-sampler (Heinrich 2009/2012). GPL v3.
 */
package org.knowceans.mixnet.eval;

import java.io.OutputStream;
import java.io.PrintStream;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;
import java.util.Random;

import org.knowceans.util.CokusRandom;

/**
 * Training runs of the generated samplers ({@code org.knowceans.topics.cgen})
 * on the NIPS corpus, or the corpus of the system property {@code corpus}
 * (e.g. {@code -Dcorpus=data/synthetic/ldcc}): every sampler is set up by its factory
 * {@code create(filebase, ndocs, rand)} with the parameters of its script,
 * trained, and evaluated by the perplexity of the 10 % held-out documents
 * (6.11), before and after training.
 *
 * <p>
 * Usage: {@code ModelRuns [iterations [docs [seed [classes...]]]]} (docs 0:
 * all), writes a Markdown table to stdout. Needs the generated classes on the
 * class path ({@code ./gradlew evalModels}).
 */
public final class ModelRuns {

    public static final List<String> MODELS = List.of("LdaGibbsSampler", "Pam4GibbsSampler", "Pam5GibbsSampler",
        "Hpam1ipGibbsSampler", "Hpam2iGibbsSampler", "AtmGibbsSampler", "MmldaGibbsSampler", "Ett1GibbsSampler",
        "Ett2GibbsSampler", "Ett3GibbsSampler");

    public static void main(String[] args) throws Exception {
        int niter = args.length > 0 ? Integer.parseInt(args[0]) : 100;
        int ndocs = args.length > 1 ? Integer.parseInt(args[1]) : 0;
        long seed = args.length > 2 ? Long.parseLong(args[2]) : 4711;
        List<String> models = args.length > 3 ? List.of(args).subList(3, args.length) : MODELS;
        int niterq = 20;
        String corpus = System.getProperty("corpus", "data/nips/nips");
        PrintStream out = System.out;
        out.printf(Locale.ROOT, "Generated samplers on %s (%s documents, 90/10 split), %d iterations, %d query "
            + "iterations, seed %d, parameters of the scripts%n%n", corpus.equals("data/nips/nips") ? "NIPS" : corpus,
            ndocs == 0 ? "all" : ndocs, niter, niterq, seed);
        out.println("| sampler | ppx before | ppx after | s / iteration | state after training |");
        out.println("|---|---|---|---|---|");
        for (String m : models) {
            Class<?> c = Class.forName("org.knowceans.topics.cgen." + m);
            Random rand = new CokusRandom(seed);
            System.setOut(new PrintStream(OutputStream.nullOutputStream()));
            Object s;
            double before, after;
            long t0, t1;
            try {
                s = c.getMethod("create", String.class, int.class, Random.class).invoke(null, corpus, ndocs, rand);
                c.getMethod("init").invoke(s);
                before = query(c, s, niterq);
                t0 = System.nanoTime();
                c.getMethod("run", int.class).invoke(s, niter);
                t1 = System.nanoTime();
                after = query(c, s, niterq);
            } finally {
                System.setOut(out);
            }
            out.printf(Locale.ROOT, "| %s | %.1f | %.1f | %.2f | %s |%n", m, before, after, (t1 - t0) / 1e9 / niter,
                s.toString().replaceFirst("^\\w+: ", "").replace("|", "/"));
        }
    }

    static double query(Class<?> c, Object s, int niterq) throws Exception {
        c.getMethod("initq").invoke(s);
        c.getMethod("runq", int.class).invoke(s, niterq);
        Method ppx = c.getMethod("ppx");
        return (Double) ppx.invoke(s);
    }
}
