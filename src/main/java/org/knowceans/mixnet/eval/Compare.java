/*
 * (C) 2026, lda-simple revival of the Gibbs meta-sampler (Heinrich 2009/2012). GPL v3.
 */
package org.knowceans.mixnet.eval;

import java.io.OutputStream;
import java.io.PrintStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

import org.knowceans.corpus.NumCorpus;
import org.knowceans.mixnet.MixNetKernelGenerator;
import org.knowceans.mixnet.gen.SamplerGenerator;
import org.knowceans.mixnet.model.Analyzer;
import org.knowceans.mixnet.model.MixNet;
import org.knowceans.mixnet.spec.ScriptParser;
import org.knowceans.util.CokusRandom;

/**
 * Equivalence test of the regenerated samplers: a model script is generated
 * with the options of a published 2011 sampler (cgen2011) or of the
 * hand-written LdaGibbs, compiled in memory, and both are run from the same
 * seed on the same data. Since the samplers consume the random stream in the
 * same order and evaluate the weights in the same floating-point order, the
 * Markov states (all integer arrays with equal names) and the query
 * perplexities must be identical, bit for bit. Runs stay below the
 * hyperparameter burn-in (15 iterations), because the 2011 code never
 * estimated hyperparameters (its iteration counter was never incremented).
 *
 * <p>
 * Usage: {@code Compare [docs [iterations [seed]]]}, writes a Markdown table
 * to stdout.
 */
public final class Compare {

    /**
     * a comparison case; fix: correction of a known defect of the reference,
     * applied to the reference object after construction (field -> value)
     */
    public record Case(String model, Map<String, String> options, String reference, Map<String, Object> fix) {
        Case(String model, Map<String, String> options, String reference) {
            this(model, options, reference, Map.of());
        }
    }

    public static final List<Case> CASES = List.of(
        new Case("lda.mxn", Map.of("package", "org.knowceans.topics.cgen"), "org.knowceans.topics.simple.LdaGibbs"),
        new Case("pam.mxn", Map.of("indepSamplers", "0", "fastParallel", "0"),
            "org.knowceans.topics.cgen2011.Pam5GibbsSampler"),
        new Case("pam.mxn", Map.of("indepSamplers", "1", "fastParallel", "0"),
            "org.knowceans.topics.cgen2011.Pam5iGibbsSampler"),
        new Case("hpam.mxn", Map.of("indepSamplers", "0", "fastParallel", "0", "runModel", "0"),
            "org.knowceans.topics.cgen2011.Hpam1GibbsSampler"),
        // 2011 defect: the constructor computes gammasum = L * gamma before it assigns the constant L = 3,
        // hence gammasum = 0; the regenerated sampler declares L as a constant. With the correction: identical.
        new Case("hpam.mxn", Map.of("indepSamplers", "0", "fastParallel", "0", "runModel", "0"),
            "org.knowceans.topics.cgen2011.Hpam1GibbsSampler", Map.of("gammasum", 3 * 0.1)),
        new Case("hpam2.mxn", Map.of("indepSamplers", "0", "fastParallel", "0"),
            "org.knowceans.topics.cgen2011.Hpam2GibbsSampler"),
        new Case("hpam2.mxn", Map.of("indepSamplers", "1", "fastParallel", "0"),
            "org.knowceans.topics.cgen2011.Hpam2iGibbsSampler"));

    public record Result(String model, String generated, String reference, boolean stateEqual, List<String> compared,
        double ppx, double ppxRef, long msGen, long msRef) {
        public boolean ok() {
            return stateEqual && Double.doubleToLongBits(ppx) == Double.doubleToLongBits(ppxRef);
        }
    }

    public static void main(String[] args) throws Exception {
        int docs = args.length > 0 ? Integer.parseInt(args[0]) : 300;
        int niter = args.length > 1 ? Integer.parseInt(args[1]) : 10;
        long seed = args.length > 2 ? Long.parseLong(args[2]) : 4711;
        Path models = Path.of(args.length > 3 ? args[3] : "models");
        PrintStream out = System.out;
        System.setOut(new PrintStream(OutputStream.nullOutputStream()));
        NumCorpus corpus = new NumCorpus("data/nips/nips.corpus");
        System.setOut(out);
        Random split = new CokusRandom(seed);
        corpus.split(10, 1, split);
        int[][] w = ((NumCorpus) corpus.getTrainCorpus()).getDocWords(split);
        int[][] wq = ((NumCorpus) corpus.getTestCorpus()).getDocWords(split);
        w = Arrays.copyOf(w, Math.min(docs, w.length));
        wq = Arrays.copyOf(wq, Math.min(Math.max(docs / 9, 1), wq.length));
        int V = corpus.getNumTerms();
        System.out.printf(Locale.ROOT, "Equivalence of regenerated and 2011 samplers: NIPS, %d training / %d test "
            + "documents, %d iterations, seed %d%n%n", w.length, wq.length, niter, seed);
        System.out.println("| model | generated | reference | state arrays | ppx generated | ppx reference | "
            + "bitwise | ms gen / ref |");
        System.out.println("|---|---|---|---|---|---|---|---|");
        int failed = 0;
        for (Case c : CASES) {
            Result r = run(c, models, w, wq, V, niter, seed);
            // the uncorrected 2011 HPAM1 is expected to differ (defect documented above)
            boolean expected = c.fix().isEmpty() && CASES.stream().anyMatch(x -> x != c && !x.fix().isEmpty()
                && x.reference().equals(c.reference()));
            if (!r.ok() && !expected) failed++;
            System.out.printf(Locale.ROOT, "| %s | %s | %s | %s | %.10f | %.10f | %s | %d / %d |%n", r.model(),
                r.generated(), r.reference().replaceFirst(".*\\.", "") + (c.fix().isEmpty() ? "" : " + fix "
                    + c.fix().keySet()), String.join(", ", r.compared()), r.ppx(),
                r.ppxRef(), r.ok() ? "**identical**" : "DIFFERENT", r.msGen(), r.msRef());
        }
        if (failed > 0) {
            System.err.println(failed + " case(s) differ");
            System.exit(1);
        }
    }

    public static Result run(Case c, Path models, int[][] w, int[][] wq, int V, int niter, long seed) throws Exception {
        MixNet net = Analyzer.analyse(ScriptParser.parse(models.resolve(c.model())).withPreferences(c.options()));
        String fqn = net.options().pkg() + "." + net.className();
        Class<?> gen = MixNetKernelGenerator.compile(fqn, SamplerGenerator.generateSource(net));
        Class<?> ref = Class.forName(c.reference());
        int K = 5;
        double a = 0.1;
        Object g = construct(gen, w, wq, V, K, a, seed);
        Object r = construct(ref, w, wq, V, K, a, seed);
        for (var fx : c.fix().entrySet()) {
            Field f = ref.getDeclaredField(fx.getKey());
            f.setAccessible(true);
            f.set(r, fx.getValue());
        }
        long t0 = System.currentTimeMillis();
        double ppx = sample(g, niter);
        long t1 = System.currentTimeMillis();
        double ppxRef = sample(r, niter);
        long t2 = System.currentTimeMillis();
        // compare all integer state arrays present in both (hidden edges, counts)
        List<String> names = new ArrayList<>();
        boolean equal = true;
        for (Field f : gen.getDeclaredFields()) {
            if (f.getType() != int[][].class && f.getType() != int[].class) continue;
            if (f.getName().startsWith("w")) continue;
            Field fr;
            try {
                fr = ref.getDeclaredField(f.getName());
            } catch (NoSuchFieldException e) {
                continue;
            }
            if (fr.getType() != f.getType()) continue;
            f.setAccessible(true);
            fr.setAccessible(true);
            if (f.get(g) == null || fr.get(r) == null) continue; // not stored (query-stateless edge)
            boolean same = Arrays.deepEquals(new Object[] {f.get(g)}, new Object[] {fr.get(r)});
            names.add(same ? f.getName() : "~~" + f.getName() + "~~");
            equal &= same;
        }
        return new Result(c.model(), net.className(), c.reference(), equal && !names.isEmpty(), names, ppx, ppxRef,
            t1 - t0, t2 - t1);
    }

    /** sample with stdout muted (the 2011 samplers print every iteration) */
    public static double sample(Object s, int niter) throws Exception {
        PrintStream out = System.out;
        System.setOut(new PrintStream(OutputStream.nullOutputStream()));
        try {
            Class<?> c = s.getClass();
            c.getMethod("init").invoke(s);
            c.getMethod("run", int.class).invoke(s, niter);
            c.getMethod("initq").invoke(s);
            c.getMethod("runq", int.class).invoke(s, Math.max(1, niter / 2));
            return (Double) c.getMethod("ppx").invoke(s);
        } finally {
            System.setOut(out);
        }
    }

    /**
     * generic construction by parameter types: doubles are hyperparameters,
     * ints before the data are ranges, the int after the data is V
     */
    public static Object construct(Class<?> c, int[][] w, int[][] wq, int V, int K, double a, long seed) throws Exception {
        Constructor<?> ctor = Arrays.stream(c.getConstructors()).max((x, y) -> x.getParameterCount()
            - y.getParameterCount()).orElseThrow();
        Class<?>[] ts = ctor.getParameterTypes();
        Object[] args = new Object[ts.length];
        boolean dataSeen = false;
        int arrays = 0;
        for (int i = 0; i < ts.length; i++) {
            if (ts[i] == double.class) args[i] = a;
            else if (ts[i] == int[][].class) {
                args[i] = arrays++ == 0 ? w : wq;
                dataSeen = true;
            } else if (ts[i] == int.class) args[i] = dataSeen ? V : K;
            else if (Random.class.isAssignableFrom(ts[i])) args[i] = new CokusRandom(seed);
            else throw new IllegalArgumentException("constructor parameter " + ts[i]);
        }
        // LdaGibbs(w, wq, K, V, alpha, beta, rand): K precedes V after the data
        if (c.getSimpleName().equals("LdaGibbs")) args[2] = K;
        return ctor.newInstance(args);
    }
}
