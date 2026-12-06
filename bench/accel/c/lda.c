/*
 * (C) 2026, lda-simple revival. GPL v3.
 *
 * Collapsed Gibbs sampling for LDA in C, the same kernel as
 * bench/accel/java/AccelBench.java (variants flat and vector), for the
 * acceleration study.
 *
 *   cc -O3 -march=native -o lda lda.c -lm
 *   ./lda flat|twopass|float K iterations [corpus [docs]]
 *
 * flat:    one pass with the cumulative weights (a loop-carried sum that the
 *          compiler cannot vectorise);
 * twopass: the weights in a vectorisable loop, then a scalar search;
 * float:   twopass in single precision (twice the SIMD lanes).
 */
#include <math.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>

static uint64_t s[4];

static inline uint64_t rotl(uint64_t x, int k) { return (x << k) | (x >> (64 - k)); }

/* xoshiro256+ (Blackman, Vigna), a double in [0, 1) */
static inline double urand(void) {
    uint64_t r = s[0] + s[3], t = s[1] << 17;
    s[2] ^= s[0]; s[3] ^= s[1]; s[1] ^= s[2]; s[0] ^= s[3];
    s[2] ^= t; s[3] = rotl(s[3], 45);
    return (r >> 11) * 0x1.0p-53;
}

static void seed(uint64_t x) {
    for (int i = 0; i < 4; i++) { /* splitmix64 */
        uint64_t z = (x += 0x9e3779b97f4a7c15ULL);
        z = (z ^ (z >> 30)) * 0xbf58476d1ce4e5b9ULL;
        z = (z ^ (z >> 27)) * 0x94d049bb133111ebULL;
        s[i] = z ^ (z >> 31);
    }
}

static double now(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return ts.tv_sec + ts.tv_nsec * 1e-9;
}

static int cmp(const void *a, const void *b) {
    double x = *(const double *)a, y = *(const double *)b;
    return x < y ? -1 : x > y;
}

int main(int argc, char **argv) {
    if (argc < 4) { fprintf(stderr, "usage: lda flat|twopass|float K iterations [corpus [docs]]\n"); return 1; }
    const char *variant = argv[1];
    int K = atoi(argv[2]), niter = atoi(argv[3]);
    const char *file = argc > 4 ? argv[4] : "data/nips/nips.corpus";
    int maxdocs = argc > 5 ? atoi(argv[5]) : 0;
    int vflat = !strcmp(variant, "flat"), vfloat = !strcmp(variant, "float");

    /* read: per line "n t:c t:c ...", counts expanded in file order */
    FILE *f = fopen(file, "r");
    if (!f) { perror(file); return 1; }
    int cap = 1 << 22, W = 0, M = 0, mcap = 1024, V = 0;
    int *w = malloc(cap * sizeof(int)), *doff = malloc((mcap + 1) * sizeof(int));
    char *line = NULL;
    size_t ll = 0;
    doff[0] = 0;
    while (getline(&line, &ll, f) > 0 && (!maxdocs || M < maxdocs)) {
        char *p = line;
        strtol(p, &p, 10);
        while (*p && *p != '\n') {
            int t = strtol(p, &p, 10), c = strtol(p + 1, &p, 10);
            if (t + 1 > V) V = t + 1;
            while (W + c > cap) w = realloc(w, (cap *= 2) * sizeof(int));
            for (int j = 0; j < c; j++) w[W++] = t;
            while (*p == ' ') p++;
        }
        if (M + 1 >= mcap) doff = realloc(doff, ((mcap *= 2) + 1) * sizeof(int));
        doff[++M] = W;
    }
    fclose(f);

    double alpha = 50. / K, beta = 0.01, vbeta = V * beta;
    int *z = malloc(W * sizeof(int)), *nwk = calloc((size_t)V * K, sizeof(int)),
        *nmk = calloc((size_t)M * K, sizeof(int)), *nk = calloc(K, sizeof(int));
    double *inv = malloc(K * sizeof(double)), *p = malloc(K * sizeof(double));
    float *invf = malloc(K * sizeof(float)), *pf = malloc(K * sizeof(float));
    seed(4711);
    for (int m = 0; m < M; m++)
        for (int n = doff[m]; n < doff[m + 1]; n++) {
            int k = (int)(urand() * K);
            z[n] = k; nwk[w[n] * K + k]++; nmk[m * K + k]++; nk[k]++;
        }
    for (int k = 0; k < K; k++) { inv[k] = 1. / (nk[k] + vbeta); invf[k] = (float)inv[k]; }

    double *sec = malloc(niter * sizeof(double));
    for (int it = 0; it < niter; it++) {
        double t0 = now();
        for (int m = 0; m < M; m++) {
            int *dm = nmk + (size_t)m * K;
            for (int n = doff[m]; n < doff[m + 1]; n++) {
                int t = w[n], k = z[n];
                int *tk = nwk + (size_t)t * K;
                tk[k]--; dm[k]--; nk[k]--;
                inv[k] = 1. / (nk[k] + vbeta); invf[k] = (float)inv[k];
                if (vflat) {
                    double psum = 0;
                    for (int kk = 0; kk < K; kk++) {
                        psum += (dm[kk] + alpha) * (tk[kk] + beta) * inv[kk];
                        p[kk] = psum;
                    }
                    double u = urand() * psum;
                    k = 0;
                    while (k < K - 1 && p[k] < u) k++;
                } else if (vfloat) {
                    float psum = 0, a = (float)alpha, b = (float)beta;
                    for (int kk = 0; kk < K; kk++) {
                        pf[kk] = (dm[kk] + a) * (tk[kk] + b) * invf[kk];
                        psum += pf[kk];
                    }
                    float u = (float)urand() * psum;
                    for (k = 0; k < K - 1; k++) { u -= pf[k]; if (u <= 0) break; }
                } else {
                    double psum = 0;
                    for (int kk = 0; kk < K; kk++) {
                        p[kk] = (dm[kk] + alpha) * (tk[kk] + beta) * inv[kk];
                        psum += p[kk];
                    }
                    double u = urand() * psum;
                    for (k = 0; k < K - 1; k++) { u -= p[k]; if (u <= 0) break; }
                }
                z[n] = k; tk[k]++; dm[k]++; nk[k]++;
                inv[k] = 1. / (nk[k] + vbeta); invf[k] = (float)inv[k];
            }
        }
        sec[it] = now() - t0;
        fprintf(stderr, "c-%s K=%d iteration %d: %.3f s\n", variant, K, it + 1, sec[it]);
    }
    /* log p(w | z) */
    double llik = K * (lgamma(vbeta) - V * lgamma(beta));
    for (size_t i = 0; i < (size_t)V * K; i++)
        if (nwk[i] > 0) llik += lgamma(nwk[i] + beta) - lgamma(beta);
    for (int k = 0; k < K; k++) llik -= lgamma(nk[k] + vbeta);
    int skip = niter > 2 ? 2 : niter - 1;
    qsort(sec + skip, niter - skip, sizeof(double), cmp);
    printf("c-%s K=%d M=%d W=%d V=%d: %.4f s/iteration, loglik/token %.4f\n", variant, K, M, W, V,
           sec[skip + (niter - skip) / 2], llik / W);
    return 0;
}
