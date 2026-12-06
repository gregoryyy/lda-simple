/*
 * (C) 2026, lda-simple revival. GPL v3.
 */
import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

import jdk.incubator.vector.DoubleVector;
import jdk.incubator.vector.IntVector;
import jdk.incubator.vector.VectorOperators;
import jdk.incubator.vector.VectorSpecies;

import org.knowceans.topics.simple.LdaGibbs;
import org.knowceans.util.CokusRandom;

/**
 * Collapsed Gibbs sampling for LDA in four Java variants, timed on the same
 * corpus as the C, Rust and Python kernels of bench/accel (ROAD: acceleration
 * study).
 *
 * <ul>
 * <li>{@code base}: {@link LdaGibbs} as it is (jagged arrays, topic-major
 * nkt[k][t], a division per topic and token).
 * <li>{@code flat}: flat arrays, term-major nwk[t * K + k] so that the topic
 * loop reads contiguous memory, the denominators 1 / (n_k + V beta) cached,
 * the cumulative weights in one pass.
 * <li>{@code vector}: flat with the weights computed by the Vector API (SIMD),
 * the search for the sampled topic stays scalar.
 * <li>{@code ilda}: {@link org.knowceans.topics.simple.IldaGibbs} with K fixed
 * (gamma = 0, alpha K tau_k = alpha) and fixed hyperparameters: the same
 * chain as LDA, in the boxed list-based data structures of the HDP sampler.
 * <li>{@code sparse}: SparseLDA (Yao, Mimno, McCallum 2009): the weights split
 * into the buckets s (smoothing), r (document) and q (term), each sampled over
 * its non-zero topics only; exact, same stationary distribution.
 * </ul>
 *
 * Usage: {@code AccelBench variant K iterations [corpus [docs]]}; prints the
 * seconds per iteration (median after the first two) and the log likelihood
 * log p(w | z) per token.
 */
public final class AccelBench {

    static final VectorSpecies<Double> SD = DoubleVector.SPECIES_PREFERRED;
    static final VectorSpecies<Integer> SI = IntVector.SPECIES_256.length() == SD.length() ? IntVector.SPECIES_256
        : IntVector.SPECIES_128;

    public static void main(String[] args) throws IOException {
        Locale.setDefault(Locale.US);
        String variant = args[0];
        int K = Integer.parseInt(args[1]);
        int niter = Integer.parseInt(args[2]);
        String file = args.length > 3 ? args[3] : "data/nips/nips.corpus";
        int docs = args.length > 4 ? Integer.parseInt(args[4]) : 0;
        int[][] w = read(file, docs);
        int V = 0;
        long W = 0;
        for (int[] d : w) {
            W += d.length;
            for (int t : d) V = Math.max(V, t + 1);
        }
        double alpha = 50. / K, beta = 0.01;
        Random rand = new CokusRandom(4711);
        Sampler s = switch (variant) {
            case "base" -> new Base(w, K, V, alpha, beta, rand);
            case "flat" -> new Flat(w, K, V, alpha, beta, rand);
            case "vector" -> new Vec(w, K, V, alpha, beta, rand);
            case "sparse" -> new Sparse(w, K, V, alpha, beta, rand);
            case "ilda" -> new Ilda(w, K, V, alpha, beta, rand);
            default -> throw new IllegalArgumentException(variant);
        };
        double[] sec = new double[niter];
        for (int i = 0; i < niter; i++) {
            long t0 = System.nanoTime();
            s.iterate();
            sec[i] = (System.nanoTime() - t0) / 1e9;
            System.err.printf("%s K=%d iteration %d: %.3f s%n", variant, K, i + 1, sec[i]);
        }
        double[] tail = java.util.Arrays.copyOfRange(sec, Math.min(2, niter - 1), niter);
        java.util.Arrays.sort(tail);
        System.out.printf("java-%s K=%d M=%d W=%d V=%d: %.4f s/iteration, loglik/token %.4f%n", variant, K,
            w.length, W, V, tail[tail.length / 2], loglik(s.nwk(), K, V, beta) / W);
    }

    /** documents as token lists, counts expanded in file order */
    static int[][] read(String file, int docs) throws IOException {
        List<int[]> out = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(new FileReader(file))) {
            String line;
            while ((line = br.readLine()) != null && (docs == 0 || out.size() < docs)) {
                String[] f = line.trim().split(" ");
                int n = 0;
                int[] tt = new int[f.length - 1], cc = new int[f.length - 1];
                for (int i = 1; i < f.length; i++) {
                    int c = f[i].indexOf(':');
                    tt[i - 1] = Integer.parseInt(f[i].substring(0, c));
                    cc[i - 1] = Integer.parseInt(f[i].substring(c + 1));
                    n += cc[i - 1];
                }
                int[] d = new int[n];
                n = 0;
                for (int i = 0; i < tt.length; i++)
                    for (int j = 0; j < cc[i]; j++) d[n++] = tt[i];
                out.add(d);
            }
        }
        return out.toArray(new int[0][]);
    }

    /** log p(w | z), the topic-word part of the collapsed likelihood, from term-major counts */
    static double loglik(int[] nwk, int K, int V, double beta) {
        double ll = K * (lgamma(V * beta) - V * lgamma(beta));
        long[] nk = new long[K];
        for (int t = 0; t < V; t++) {
            for (int k = 0; k < K; k++) {
                int c = nwk[t * K + k];
                nk[k] += c;
                if (c > 0) ll += lgamma(c + beta) - lgamma(beta);
            }
        }
        for (int k = 0; k < K; k++) ll -= lgamma(nk[k] + V * beta);
        return ll;
    }

    static double lgamma(double x) {
        return org.knowceans.util.Gamma.lgamma(x);
    }

    interface Sampler {
        void iterate();

        int[] nwk();
    }

    /** the existing sampler, run one iteration at a time */
    static final class Base implements Sampler {
        final LdaGibbs g;
        final int K, V;

        Base(int[][] w, int K, int V, double alpha, double beta, Random rand) {
            this.K = K;
            this.V = V;
            g = new LdaGibbs(w, new int[0][], K, V, alpha, beta, rand);
            g.init();
        }

        public void iterate() {
            PrintStream so = System.out;
            System.setOut(new PrintStream(PrintStream.nullOutputStream()));
            try {
                g.run(1);
            } finally {
                System.setOut(so);
            }
        }

        public int[] nwk() {
            try {
                java.lang.reflect.Field f = LdaGibbs.class.getDeclaredField("nkt");
                f.setAccessible(true);
                int[][] nkt = (int[][]) f.get(g);
                int[] out = new int[K * V];
                for (int k = 0; k < K; k++)
                    for (int t = 0; t < V; t++) out[t * K + k] = nkt[k][t];
                return out;
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
        }
    }

    /** the HDP sampler with K fixed, to measure its data structures */
    static final class Ilda implements Sampler {
        final org.knowceans.topics.simple.IldaGibbs g;
        final int K, V;

        Ilda(int[][] w, int K, int V, double alpha, double beta, Random rand) {
            this.K = K;
            this.V = V;
            // the prior of topic k is alpha tau_k with tau_k = 1 / K
            g = new org.knowceans.topics.simple.IldaGibbs(w, new int[0][], K, V, alpha * K, beta, 0, rand);
            g.setFixedHyper(true);
            g.init();
        }

        public void iterate() {
            g.run(1);
        }

        @SuppressWarnings("unchecked")
        public int[] nwk() {
            // with K fixed, the topic ids are 0 to K - 1
            int[] out = new int[K * V];
            try {
                // since 2026-12-06: term-major arrays nwk[t][k]
                java.lang.reflect.Field f = g.getClass().getDeclaredField("nwk");
                f.setAccessible(true);
                int[][] nwk = (int[][]) f.get(g);
                for (int t = 0; t < V; t++)
                    for (int k = 0; k < K; k++) out[t * K + k] = nwk[t][k];
                return out;
            } catch (NoSuchFieldException e) {
                // before: boxed lists, topic rows nkt.get(k)[t]
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
            try {
                java.lang.reflect.Field f = g.getClass().getDeclaredField("nkt");
                f.setAccessible(true);
                List<int[]> nkt = (List<int[]>) f.get(g);
                for (int k = 0; k < K; k++)
                    for (int t = 0; t < V; t++) out[t * K + k] = nkt.get(k)[t];
                return out;
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
        }
    }

    /** flat term-major arrays, cached inverse denominators */
    static class Flat implements Sampler {
        final int[][] w, z;
        final int K, V, M;
        final int[] nwk, nmk, nk;
        final double[] inv, p;
        final double alpha, beta, vbeta;
        final Random rand;

        Flat(int[][] w, int K, int V, double alpha, double beta, Random rand) {
            this.w = w;
            this.K = K;
            this.V = V;
            this.M = w.length;
            this.alpha = alpha;
            this.beta = beta;
            this.vbeta = V * beta;
            this.rand = rand;
            nwk = new int[V * K];
            nmk = new int[M * K];
            nk = new int[K];
            inv = new double[K];
            p = new double[K];
            z = new int[M][];
            for (int m = 0; m < M; m++) {
                z[m] = new int[w[m].length];
                for (int n = 0; n < w[m].length; n++) {
                    int k = rand.nextInt(K);
                    z[m][n] = k;
                    nwk[w[m][n] * K + k]++;
                    nmk[m * K + k]++;
                    nk[k]++;
                }
            }
            for (int k = 0; k < K; k++) inv[k] = 1. / (nk[k] + vbeta);
        }

        public void iterate() {
            for (int m = 0; m < M; m++) {
                int[] wm = w[m], zm = z[m];
                int dm = m * K;
                for (int n = 0; n < wm.length; n++) {
                    int t = wm[n], k = zm[n], tk = t * K;
                    nwk[tk + k]--;
                    nmk[dm + k]--;
                    inv[k] = 1. / (--nk[k] + vbeta);
                    k = sample(dm, tk);
                    zm[n] = k;
                    nwk[tk + k]++;
                    nmk[dm + k]++;
                    inv[k] = 1. / (++nk[k] + vbeta);
                }
            }
        }

        int sample(int dm, int tk) {
            double psum = 0;
            for (int k = 0; k < K; k++) {
                psum += (nmk[dm + k] + alpha) * (nwk[tk + k] + beta) * inv[k];
                p[k] = psum;
            }
            double u = rand.nextDouble() * psum;
            int k = 0;
            while (k < K - 1 && p[k] < u) k++;
            return k;
        }

        public int[] nwk() {
            return nwk;
        }
    }

    /** flat with SIMD weights (Vector API); the topic search stays scalar */
    static final class Vec extends Flat {
        Vec(int[][] w, int K, int V, double alpha, double beta, Random rand) {
            super(w, K, V, alpha, beta, rand);
        }

        @Override
        int sample(int dm, int tk) {
            int L = SD.length(), k = 0;
            DoubleVector acc = DoubleVector.zero(SD);
            int ub = SD.loopBound(K);
            for (; k < ub; k += L) {
                DoubleVector a = ((IntVector) IntVector.fromArray(SI, nmk, dm + k)).convertShape(VectorOperators.I2D,
                    SD, 0).reinterpretAsDoubles().add(alpha);
                DoubleVector b = ((IntVector) IntVector.fromArray(SI, nwk, tk + k)).convertShape(VectorOperators.I2D,
                    SD, 0).reinterpretAsDoubles().add(beta);
                DoubleVector q = a.mul(b).mul(DoubleVector.fromArray(SD, inv, k));
                q.intoArray(p, k);
                acc = acc.add(q);
            }
            double psum = acc.reduceLanes(VectorOperators.ADD);
            for (; k < K; k++) {
                p[k] = (nmk[dm + k] + alpha) * (nwk[tk + k] + beta) * inv[k];
                psum += p[k];
            }
            double u = rand.nextDouble() * psum;
            for (k = 0; k < K - 1; k++) {
                u -= p[k];
                if (u <= 0) break;
            }
            return k;
        }
    }

    /**
     * SparseLDA (Yao, Mimno, McCallum, KDD 2009). p(k) = alpha beta / D_k +
     * n_mk beta / D_k + (alpha + n_mk) n_kt / D_k with D_k = n_k + V beta: s is
     * kept up to date in O(1), r and the coefficients (alpha + n_mk) / D_k per
     * document, q is summed over the topics of term t only. Non-zero topics of
     * terms and documents are unordered lists with position indices.
     */
    static final class Sparse implements Sampler {
        final int[][] w, z;
        final int K, V, M;
        final int[] nwk, nk, nmk1;
        // non-zero topics per term: list tk[t][0..tn[t]), position tpos[t*K+k]
        final int[][] tk;
        final int[] tn, tpos;
        // non-zero topics of the current document
        final int[] dk, dpos;
        int dn;
        final double[] coef, qq;
        final double alpha, beta, vbeta;
        double s, r;
        final Random rand;

        Sparse(int[][] w, int K, int V, double alpha, double beta, Random rand) {
            this.w = w;
            this.K = K;
            this.V = V;
            this.M = w.length;
            this.alpha = alpha;
            this.beta = beta;
            this.vbeta = V * beta;
            this.rand = rand;
            nwk = new int[V * K];
            nk = new int[K];
            nmk1 = new int[K];
            tk = new int[V][];
            tn = new int[V];
            tpos = new int[V * K];
            dk = new int[K];
            dpos = new int[K];
            coef = new double[K];
            qq = new double[K];
            z = new int[M][];
            for (int m = 0; m < M; m++) {
                z[m] = new int[w[m].length];
                for (int n = 0; n < w[m].length; n++) {
                    int k = rand.nextInt(K);
                    z[m][n] = k;
                    nwk[w[m][n] * K + k]++;
                    nk[k]++;
                }
            }
            for (int t = 0; t < V; t++) {
                tk[t] = new int[4];
                for (int k = 0; k < K; k++)
                    if (nwk[t * K + k] > 0) addTerm(t, k);
            }
        }

        void addTerm(int t, int k) {
            if (tn[t] == tk[t].length) tk[t] = java.util.Arrays.copyOf(tk[t], Math.min(K, 2 * tn[t]));
            tpos[t * K + k] = tn[t];
            tk[t][tn[t]++] = k;
        }

        void removeTerm(int t, int k) {
            int i = tpos[t * K + k], last = tk[t][--tn[t]];
            tk[t][i] = last;
            tpos[t * K + last] = i;
        }

        void addDoc(int k) {
            dpos[k] = dn;
            dk[dn++] = k;
        }

        void removeDoc(int k) {
            int i = dpos[k], last = dk[--dn];
            dk[i] = last;
            dpos[last] = i;
        }

        public void iterate() {
            s = 0;
            for (int k = 0; k < K; k++) {
                s += alpha * beta / (nk[k] + vbeta);
                coef[k] = alpha / (nk[k] + vbeta);
            }
            for (int m = 0; m < M; m++) {
                int[] wm = w[m], zm = z[m];
                // document counts and r for document m
                dn = 0;
                r = 0;
                for (int k : zm) {
                    if (nmk1[k]++ == 0) addDoc(k);
                }
                for (int i = 0; i < dn; i++) {
                    int k = dk[i];
                    double d = nk[k] + vbeta;
                    r += nmk1[k] * beta / d;
                    coef[k] = (alpha + nmk1[k]) / d;
                }
                for (int n = 0; n < wm.length; n++) {
                    int t = wm[n], k = zm[n];
                    change(t, k, -1);
                    k = sample(t);
                    zm[n] = k;
                    change(t, k, +1);
                }
                // reset the document state
                for (int i = 0; i < dn; i++) {
                    int k = dk[i];
                    nmk1[k] = 0;
                    coef[k] = alpha / (nk[k] + vbeta);
                }
            }
        }

        /** add d = +-1 to the counts of (t, k), keeping s, r, coef and the lists */
        void change(int t, int k, int d) {
            double den = nk[k] + vbeta;
            s -= alpha * beta / den;
            r -= nmk1[k] * beta / den;
            nk[k] += d;
            int c = nmk1[k];
            nmk1[k] = c + d;
            int ct = nwk[t * K + k];
            nwk[t * K + k] = ct + d;
            if (d < 0) {
                if (c == 1) removeDoc(k);
                if (ct == 1) removeTerm(t, k);
            } else {
                if (c == 0) addDoc(k);
                if (ct == 0) addTerm(t, k);
            }
            den = nk[k] + vbeta;
            s += alpha * beta / den;
            r += nmk1[k] * beta / den;
            coef[k] = (alpha + nmk1[k]) / den;
        }

        int sample(int t) {
            int[] tl = tk[t];
            int n = tn[t], tK = t * K;
            double q = 0;
            for (int i = 0; i < n; i++) {
                int k = tl[i];
                double v = coef[k] * nwk[tK + k];
                qq[i] = v;
                q += v;
            }
            double u = rand.nextDouble() * (s + r + q);
            if (u < q) {
                for (int i = 0; i < n - 1; i++) {
                    u -= qq[i];
                    if (u <= 0) return tl[i];
                }
                return tl[n - 1];
            }
            u -= q;
            if (u < r) {
                for (int i = 0; i < dn - 1; i++) {
                    int k = dk[i];
                    u -= nmk1[k] * beta / (nk[k] + vbeta);
                    if (u <= 0) return k;
                }
                return dk[dn - 1];
            }
            u -= r;
            for (int k = 0; k < K - 1; k++) {
                u -= alpha * beta / (nk[k] + vbeta);
                if (u <= 0) return k;
            }
            return K - 1;
        }

        public int[] nwk() {
            return nwk;
        }
    }
}
