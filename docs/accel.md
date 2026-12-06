# Accelerating the samplers: architectures and algorithms

Study of 2026-12-06 (prompt: "check the architectures that would accelerate
this numerical work: Java in-architecture improvements, vectorised Python and
PyTorch, C including GPU acceleration, Rust, any other"). The kernels are in
[`bench/accel/`](../bench/accel/README.md), the measurements in
[`eval/results/accel-lda.md`](../eval/results/accel-lda.md).

## 1 Where the time goes

All samplers of this repository spend their time in one loop: for each
token, the weights of all K topics, their sum, and a search for the sampled
topic. For LDA, per token and topic

    p(k) = (n_mk + alpha) (n_kt + beta) / (n_k + V beta),

which reads one entry of the document row, one of the topic-term counts and
one denominator. The cost per iteration is O(W K) (W tokens) and is limited by
memory access to the topic-term counts, not by arithmetic. Each token depends
on the counts left by the previous one, so the loop over tokens is
sequential; only the loop over topics can use SIMD.

Two things the language does not change:

- **Algorithms that do less work per token.** Sparse samplers visit only the
  topics with non-zero counts in the document or for the term.
- **Algorithms whose updates are parallel over tokens.** Blocked
  (uncollapsed) or partially collapsed Gibbs sampling and batch variational
  updates can be vectorised over all tokens, which is what GPUs need. They
  mix or converge differently per iteration.

For ILDA (`topics.simple.IldaGibbs`), profiling NIPS showed two other costs
on top of the sweep:

1. boxed lists (`List<Integer>` counts, `List<Double>` weights): each count
   read unboxes, each write allocates above 127;
2. the estimate of beta: its fixed point evaluated digamma(beta + n_kt) for
   all K x V topic-term counts in every step, over half of an iteration at
   K = 70, and growing with K.

Both are fixed (Sec. 4).

## 2 Measurements

Collapsed Gibbs sampling for LDA on NIPS (1741 documents, 2,301,375 tokens,
V = 13,649), alpha = 50 / K, beta = 0.01, one core of a 4-core Xeon at
2.1 GHz with AVX-512, while three other sampling jobs ran on the other
cores. Median seconds per iteration (after the first two); exact variants
with the same random generator run the same chain (same log likelihood), so
the comparison is of speed only.

| implementation | K = 100 | K = 1000 | |
|---|---|---|---|
| Java `LdaGibbs` (jagged arrays, topic-major) | 0.80 | 11.3 | baseline |
| Java `IldaGibbs`, K fixed, boxed lists (before) | 1.85 | 36.6 | |
| Java `IldaGibbs`, K fixed, arrays (after) | 0.79 ¹ | | |
| Java flat arrays, term-major, cached denominators | 0.40 | 4.59 | |
| Java Vector API (SIMD weights) | 0.35 | 2.08 | |
| **Java SparseLDA** (Yao et al. 2009) | 0.19–0.23 ² | **0.55** | exact, different chain |
| C `-O3 -march=native`, flat | 0.44 | 5.01 | |
| C two-pass, `-ffast-math` | 0.27 | 2.53 | |
| C two-pass, float, `-ffast-math` | 0.22 | 2.02 | |
| Rust, flat | 0.45 | 4.09 | |
| Rust, 8 explicit lanes | 0.43 | 3.69 | |
| Python numba (the flat kernel, `fastmath`) | 0.26 | 1.69 | |
| Python pure (extrapolated from 20 documents) | 34 ³ | | |
| Python NumPy per token (extrapolated) | 22 ³ | | |
| PyTorch blocked Gibbs (vectorised, CPU) | 4.53 | | different algorithm |
| PyTorch CVB0, batch (vectorised, CPU) | 2.86 | | different algorithm |

¹ Measured separately on the same machine (the boxed version took 2.25 s in
the same session). ² 0.30 s in the first iterations, 0.19 s after 40,
as the counts become sparse. ³ 0.42 s and 0.27 s for the 28,869 tokens of
the first 20 documents, scaled to the corpus.

Convergence of the vectorisable algorithms against collapsed Gibbs
(training perplexity under the point estimates of theta and phi, K = 100):

| iteration | numba collapsed Gibbs | PyTorch blocked Gibbs | PyTorch CVB0 |
|---|---|---|---|
| 10 | 1828 (3 s) | 2408 (44 s) | 2883 (29 s) |
| 30 | 1541 (10 s) | 1717 (132 s) | 1367 (88 s) |
| 50 | 1476 (15 s) | 1598 (221 s) | 1279 (153 s) |
| 100 | 1408 (31 s) | 1497 (458 s) | 1240 (290 s) |

Blocked Gibbs mixes more slowly per iteration than collapsed Gibbs, as
expected, and is slower per iteration on one core. CVB0 starts slowly
(the batch update from a random start) and then fits the training tokens
more closely (training perplexity, not held-out; its soft counts fit the
training data by construction). On one CPU core, compiled collapsed Gibbs is
ahead per unit of time; the vectorised algorithms are for the GPU.

## 3 The options

### Java in its own architecture

- **Data layout** (2× at K = 100 and 2.5× at K = 1000, no change in
  results): flat or term-major topic-term counts, so that the topics of one
  token are contiguous, and the denominators 1 / (n_k + V beta) kept up to
  date instead of divided per topic. The generated samplers and `LdaGibbs`
  read `nkt[k][t]` (one cache line per topic and token).
- **SIMD with the Vector API** (a further 1.15× at K = 100 and 2.2× at
  K = 1000): the weights of all topics in vector registers, the search
  stays scalar. The API is still an incubator module in JDK 25 (JEP 508,
  tenth incubator; JEP 529 for JDK 26), so it needs
  `--add-modules jdk.incubator.vector` at compile and run time; it waits on
  Valhalla. The auto-vectoriser does not vectorise the double reduction
  (strict floating-point order), the same as C without `-ffast-math`.
- **No boxing** in the HDP sampler (Sec. 4).
- **Threads**: the samplers of the generator already have parallel variants
  (syncMode 0 and 2, approximate as AD-LDA, Newman et al. 2009). An exact
  alternative is the partially collapsed sampler (Magnusson et al. 2018):
  phi is sampled, theta stays collapsed, and documents are independent given
  phi.
- GraalVM native images start faster but do not run loops faster than C2;
  not useful here.

### Vectorised Python and PyTorch

- **Pure Python** is about 40 times slower than `LdaGibbs` and 130 times
  slower than numba (34 s per iteration at K = 100); NumPy per token helps
  little (22 s), because each call handles only K numbers and the call
  overhead dominates.
- **numba** compiles the same loop to native code, as fast as C and Java
  with flat arrays and SIMD (0.26 s at K = 100, 1.69 s at K = 1000, the
  fastest dense kernel here, with `fastmath`), with one decorator and about
  a second of compilation. This is the fix for the slow Python port of ILDA
  (TODO: Python port).
- **PyTorch / JAX** pay off only for algorithms whose updates are parallel
  over tokens: blocked Gibbs (theta and phi drawn from their Dirichlet
  conditionals, then all z in parallel) and batch CVB0 (Asuncion et al.
  2009), here over the distinct (document, term) pairs (933,295 on NIPS
  instead of 2.3 million tokens). On one CPU core they are slower per
  iteration than the compiled collapsed sampler and need more iterations
  (Sec. 2). The same code runs on a GPU (`device = "cuda"`), where the
  dense K-wide operations are what the hardware does best. This is the path
  for the CVB work of ROAD E (E0–E3): the CVB updates of the mixture
  networks are batch operations over (document, term, topic) arrays.

### C, including GPUs

- **C on the CPU** is as fast as Java with the same layout and SIMD
  (0.22–0.27 s against 0.35 s at K = 100; 2.0–2.5 s against 2.1 s at
  K = 1000), with `-O3 -march=native -ffast-math`; without fast-math, gcc
  does not vectorise the reduction (0.41 s). Single precision gives another
  10–20 %. Speed alone does not justify the C target (GAPS Q6, estimated at
  4–6 days); interoperability might.
- **GPUs.** No GPU was available for this study. The GPU samplers of the
  literature are sparsity-aware collapsed or MH samplers with their own data
  layouts: SaberLDA (Li et al., ASPLOS 2017; 10,000 topics, reported 5×
  faster than earlier GPU systems), CuLDA_CGS (Xie et al., HPDC 2019; up to
  7.3× over earlier GPU solutions on one GPU, 3× more on four), EZLDA
  (Wang et al. 2020; about 900 million tokens per second on NYTimes and
  PubMed for the first 100 iterations, by its own report). At that rate an
  iteration over NIPS (2.3 million tokens) takes milliseconds, so a GPU
  pays off for corpora of 10^8 tokens and more; for NIPS the transfer and
  launch overhead would dominate. For the generator, GPU kernels remain
  ROAD C3 ("architecture-aware generation").

### Rust

Rust compiles through LLVM like clang and runs the same chain as the C code
(same generator and log likelihood): 0.43–0.45 s at K = 100, between C
without and with fast-math. Rust does not reassociate floating-point sums
either; explicit lanes (`chunks_exact` with eight partial sums) remove the
bounds checks but gained little here. Rust's advantages are safety and
packaging (a Python extension with PyO3, `rayon` threads), not speed over C
or tuned Java. A choice for a standalone sampling library, not for speed.

### Others

- **Julia**: JIT-compiled loops at C speed with array syntax; a natural fit
  for samplers written as equations, but a third language here.
- **JAX**: like PyTorch for the vectorisable algorithms, with `jit` and
  `vmap`; XLA on CPU, GPU and TPU.
- **Go, Mojo, Zig**: nothing beyond C for this loop.
- **Distributed systems** (Yahoo LDA, LightLDA on Petuum, WarpLDA): for
  billions of tokens; WarpLDA reports 11 G tokens per second on a cluster.

## 4 Algorithms first

The largest factors in this study are algorithmic:

- **SparseLDA** (Yao, Mimno, McCallum 2009), the sampler of MALLET: the
  weights split into a smoothing bucket (alpha beta / D_k, kept up to date
  in O(1)), a document bucket (n_mk beta / D_k, over the topics of the
  document) and a term bucket ((alpha + n_mk) n_kt / D_k, over the topics of
  the term). Exact. 20× faster than the baseline at K = 1000, 4× faster
  than the best dense SIMD kernel (C or Java) at K = 1000, and already
  faster at K = 100 once the counts are sparse.
- **Alias / Metropolis-Hastings samplers** (AliasLDA, Li, Ahmed, Ravi,
  Smola, KDD 2014, also for HDP and PDP; LightLDA, Yuan et al. 2015;
  WarpLDA, Chen et al., VLDB 2016, 5–15× over LightLDA): O(1) or O(K_d)
  per token with alias tables and MH corrections; exact in the limit,
  different chains.
- **HDP**: the same buckets apply to ILDA (the new-topic weight alpha
  tau_new / V belongs to the smoothing bucket). Terenin, Magnusson and
  Jonsson (EMNLP 2020) give a doubly sparse, data-parallel HDP sampler;
  Chang and Fisher (NIPS 2014) parallel split-merge moves with sub-clusters
  (relevant to ROAD B2).

### Done in this study: `IldaGibbs`

- Boxed lists replaced by primitive arrays by topic id (term-major
  topic-term counts, doubling capacity). The chain is the same bit for bit
  (`IldaEquivalenceTest` against the boxed version, kept in the tests as
  `IldaGibbsBoxed`; on NIPS the same trace of K, alpha, beta and gamma).
  2.9× per sweep at K = 100 (0.79 against 2.25 s).
- beta estimated from the histogram of the topic-term counts
  (`DirichletEstimation.estimateAlphaMapHist`, flag `betaHistogram`, on by
  default): the same fixed point from a few hundred digamma calls per step
  instead of K x V. Equal to the original estimate up to rounding
  (< 1e-9 relative).
- Together 4.8× faster on NIPS over the first 214 iterations (85 against
  405 s), more as K grows.

## 5 Recommendations

1. **Keep Java** for the library and the generated samplers, and generate
   better kernels rather than port them: term-major counts and cached
   denominators (2×, results unchanged), then sparse buckets (ROAD C1).
   The w-term product of a model, which the generator already builds,
   determines the buckets: the factors that do not depend on the document
   form the smoothing and term buckets.
2. **SparseLDA-style buckets for ILDA** next (Sec. 4), then the doubly
   sparse HDP sampler of Terenin et al. for threads.
3. **Vector API** as an option of the generator, once it leaves incubation
   or behind a flag; worth it for dense models with large K.
4. **Python port: numba** for the kernels (as fast as Java and C), PyTorch
   only for the vectorisable algorithms.
5. **GPUs for CVB** (ROAD E): batch CVB0 and the CVB updates of mixture
   networks in PyTorch or JAX, where one implementation serves CPU and GPU.
6. **C and Rust only for interoperability**, not speed: tuned Java is within
   1.0–1.6× of C here.

## References

- A. Asuncion, M. Welling, P. Smyth, Y.W. Teh. On smoothing and inference
  for topic models. UAI 2009.
- J. Chang, J.W. Fisher III. Parallel sampling of HDPs using sub-cluster
  splits. NIPS 2014.
- J. Chen, K. Li, J. Zhu, W. Chen. WarpLDA: a cache efficient O(1)
  algorithm for latent Dirichlet allocation. VLDB 2016.
- K. Li, J. Chen, W. Chen, J. Zhu. SaberLDA: sparsity-aware learning of
  topic models on GPUs. ASPLOS 2017.
- A.Q. Li, A. Ahmed, S. Ravi, A.J. Smola. Reducing the sampling complexity
  of topic models. KDD 2014.
- M. Magnusson, L. Jonsson, M. Villani, D. Broman. Sparse partially
  collapsed MCMC for parallel inference in topic models. JCGS 2018
  (arXiv:1506.03784).
- D. Newman, A. Asuncion, P. Smyth, M. Welling. Distributed algorithms for
  topic models. JMLR 10, 2009.
- A. Terenin, M. Magnusson, L. Jonsson. Sparse parallel training of
  hierarchical Dirichlet process topic models. EMNLP 2020.
- X. Xie, Y. Liang, X. Li, W. Tan. CuLDA_CGS: solving large-scale LDA
  problems on GPUs. HPDC 2019.
- L. Yao, D. Mimno, A. McCallum. Efficient methods for topic model
  inference on streaming document collections. KDD 2009.
- J. Yuan et al. LightLDA: big topic models on modest computer clusters.
  WWW 2015.
- JEP 508: Vector API (Tenth Incubator), JDK 25.
