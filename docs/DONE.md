# DONE

## 2011: original work (Gregor Heinrich)

- TN2011/1 *"Infinite LDA": implementing the HDP with minimum code complexity*
  (`papers/ilda-2011/`), with the sampler listing (`topics.paper.IldaGibbs`).
- knowceans-ilda 0.96: `topics.simple.IldaGibbs` (v0.95), `LdaGibbs`, the
  knowceans-tools classes (`corpus`, `util`) and the NIPS corpus.
- Generated samplers from the 2009 Gibbs meta-sampler, published on
  arbylon.net (`topics.cgen2011`, scripts in `models/`).
- Doctoral thesis, Leipzig 2012: theory and design of NoMMs and of the
  meta-sampler. Its code was never published.

## 2026: revival

### Repository and build
- Restructured into `papers/`, `src/` (by package), `lib/`, `data/`, `eval/`,
  `dist/`, `models/` and `docs/`.
- Gradle 9.9 Kotlin DSL build:
  - wrapper with a SHA-256 pin, version catalog, Java 25 toolchain
    (foojay resolver; was 21 until GAPS Q4), configuration cache
  - `generated` source set and `generateSamplers` task
  - `eval` task and `dist` fat jar
  - JUnit 5
- Executable runner `topics.TopicRun` for LDA, ILDA and the paper
  listing, plus the synthetic "bars" corpus.
- Python port `src/main/python/ilda_gibbs.py`, with its two crash bugs fixed.

### Gibbs meta-sampler (`org.knowceans.mixnet`)
- Parser for the mixture-network script language (App. C, Fig. C.2):
  - preferences, nodes (constants such as `L = 3`, flags such as `fixed`),
    sequences, edges, network lines (`thetax[m,x] | alphax[x]`)
  - custom selector blocks `k : { ... }.`
  - `code@location` sections
- Analyser:
  - name resolution and typology classification (N1, E1, E3, C1A/C1B,
    C2 multi-parent and custom)
  - sequence vs. topic nodes; scalar, vector and grouped hyperparameters
  - dependency groups by union-find
  - error messages for unsupported structures
- Target AST (`ir`): sealed `Expr`/`Stmt`/`Decl` records, a combinator DSL, a
  structural map, and a renderer with precedence-based parenthesisation and
  line wrapping.
- Facets as pure functions over an explicit context: factors of (6.5) and
  (6.10), count updates, selectors, parameter estimates (6.9), loops over
  edge values.
- Generated functions (Fig. 6.5):
  - main, constructor, init, initq, run, runq, estAlpha (6.7/6.8 through
    `util.DirichletMap`), ppx (6.11), checkState, toString
  - a LaTeX comment of each full conditional
- Options:
  - `indepSamplers`, `fastParallel` (syncMode 0/2), `directAssign`,
    `correctSamples`, `checkState`, `makeLatex`
  - `nameSuffix`, `syncSuffix`, `package`, `runModel` (in-memory compilation)
  - `hyperBurnIn`, `seed`, `K`, `alpha`, `corpus`, `iter`, `iterq`
- Query-stateless hidden edges (sampled but not stored), as derived from the
  2011 samplers.
- CLI `MixNetKernelGenerator` (`--out`, `--print`, `--run`, `--no-run`,
  `--args`).
- Models: scripts for all 11 models of thesis Fig. 6.6.
  - The 2011 `pam.mxn`, `hpam.mxn` and `hpam2.mxn` are unchanged.
  - The new `lda.mxn` and `pam4.mxn` generate.
  - The new `atm`, `ldcc`, `slda`, `mmlda`, `bilda` and `srcm` scripts parse
    and are rejected with the structure they need
    (`UnsupportedStructureException`; GAPS Q1).
- The parser accepts the full grammar of Fig. C.2, including sub-sequences
  `n in s` and node couplings `phi == phi2`.
- `docs/GAPS.md`: questions for the owner and assumptions, in the format of
  the Lakeshore project.

### Validation
- Bitwise equivalence (`eval.Compare`, `eval/results/equivalence.md`) for
  regenerated LDA, PAM5, PAM5i, HPAM1, HPAM2 and HPAM2i against `LdaGibbs` and
  the 2011 samplers.
- Defect found in the 2011 `Hpam1GibbsSampler`: `gammasum = L * gamma` is
  computed before `L = 3` is assigned, so `gammasum` is 0. Once it is
  corrected, the two are identical.
- 2011 quirk, documented: `run()` declares a local `iter` that shadows the
  field, so `estAlpha()` never passes its burn-in check and hyperparameters
  were never estimated.
- JUnit tests (`./gradlew test`):
  - parser and analyser
  - 20 model × option variants, each compiled and run through hyperparameter
    estimation with `checkState`
  - the equivalence suite

### 2026-12-06: generator expansion and owner answers (GAPS Q1–Q7)
- Node instances: one per network line and output; instances of a parameter
  share counts and hyperparameter. This covers E2 (autonomous branches), C5
  (coupled nodes) and C3 (merged inputs, C3A approximation (10.14)).
- Observed sparse nodes (N2) as candidate lists of their output edge, also as
  filters next to a Dirichlet parent (ETT2). Hidden leaf edges are allowed.
- Several token sequences per document; side data read by
  `corpus.SideData` and aligned with the split; a generated factory
  `create(filebase, ndocs, rand)`; main takes a document count.
- New scripts `ett1/2/3.mxn` (thesis Ch. 10). ATM, MM-LDA, ETT1–3 and SRCM
  generate; the first five run on NIPS (authors, labels as tags).
- `hyperDamping` (GAPS Q2) via damped `DirichletMap` overloads.
- The 2011 samplers fixed in their own commit after the originals (GAPS Q3),
  each fix marked `2026 fix`:
  - the shadowed `iter` (all 10 samplers);
  - the k-to-j maps sized by `Mq` instead of `M`;
  - the hyperparameter sums not updated in `estAlpha`;
  - HPAM1's `gammasum` before `L`.
- Java 25 toolchain (Q4); the jar is no longer committed (Q5); C-target
  estimate in TODO (Q6).
- Packages consolidated: `gibbstest` → `topics.lda2005`; `TopicRun` →
  `topics`. Every package has a `package-info.java` saying what it is and
  how it was created; the generator writes one for `topics.cgen`;
  `./gradlew javadoc` includes the generated samplers.
- `paper/` → `papers/` with `papers/revival-2026.md`; `docs/MODELS.md`;
  `eval.ModelRuns` and `./gradlew evalModels`.


### 2026-12-06: papers and session log

- `papers/revival-2026.md` Sec. 6: an analysis of the human–agent
  collaboration (several years of work became a few hours of prompting),
  and an outline of the planned prompting study of the thesis equations.
- `docs/sessions/2026-12-06-revival.md`: the author's prompts of the
  revival session, with typos corrected.
- `papers/mixture-networks/`: draft paper on thesis Ch. 5 and 9, with NoMMs
  introduced as mixture networks.
- Mixture-network diagrams from scripts: `gen.Diagram`, via
  `MixNetKernelGenerator --diagram mermaid|dot`. These cover all 14
  scripts, including those the generator rejects.

### 2026-12-06: sub-sequences (E1S) and LDCC

- The generator supports sub-sequences (thesis Sec. 5.3.1, Eq. (6.6)), the
  first item of the N/E work package (GAPS Q11):
  - `words = w : m, n in s` nests a sequence in the tokens of a latent
    super-sequence; tokens are `w[m][s][n]`;
  - position edges (the segment `s`): one node component per segment, at
    the flat index `soff[m] + s`;
  - a hyperparameter group index outside the component index (`alpha[y]`
    with `thetay[s]`);
  - edges of different sequences are never sampled jointly (Sec. 6.2);
  - the segment topic is sampled with the sub-sequence factor (6.6),
    computed in log space; its LaTeX is in the kernel comment.
  All earlier generated samplers are unchanged.
- `corpus.Segments`: words per segment from the paragraphs of a corpus, or
  segments of `segmentLength` words.
- `models/ldcc.mxn` generates (`LdccGibbsSampler`). The synthetic corpus
  `data/synthetic/ldcc` is drawn from LDCC with known segment topics
  (`data/synthetic/ldcc.py`). On it, the generated sampler recovers the
  segment topics (purity 0.99 over five seeds) and reaches a held-out
  perplexity of 27.0 against 49.9 for LDA
  ([eval/results/ldcc-synthetic.md](../eval/results/ldcc-synthetic.md),
  `eval.SubSequenceRuns`).
- Tests: LDCC in three option variants on the synthetic corpus and on NIPS
  (`checkState`), and the recovery of the segment topics.

### 2026-12-06: ILDA fixes (ROAD B1) and split–merge (B2, started)

- `util.Samplers` / `RandomSamplers.randAntoniak`: exact simulation of the
  Chinese restaurant; the Stirling version corrupted its cache, so repeated
  calls drew wrong table counts (GAPS A19). The deprecated
  `randAntoniakStirling` keeps the original on a copy of the cached row.
- `topics.simple.IldaGibbs` (`2026 fix`): separate new-topic mass, query
  φ by position with the prior α τ_k (A20), cumulative iteration counter,
  β estimated over the active topics, no α/γ sampling with fixed K and
  topics kept, τ reordered in `packTopics`, stick-breaking on birth (A21),
  quiet by default (`verbose`).
- `VisCorpus.generateLdaCorpus(K, M, N, Random)`: reproducible bars
  (`TopicRun --synth-seed`).
- `topics.IldaRuns` (`./gradlew evalIlda`): ILDA over seeds against LDA at
  ILDA's K and hyperparameters. On bars, all 10 bars recovered for every
  seed, K1% 10–12, perplexity 20.63 against 20.68
  ([eval/results/ilda-bars.md](../eval/results/ilda-bars.md)); before the
  fixes K = 31–40 and perplexity 22.2–22.9.
- Python port: new-topic mass, query prior, initialisation by the full
  conditional, stick-breaking.
- Paper listing: defects documented in its package Javadoc, code verbatim.
- B2 started: split–merge on the tables of the franchise
  (`IldaGibbs.splitMerge`), verified against long Gibbs chains;
  `topics.IldaMovie` (`./gradlew ildaMovie`) renders the bars runs as
  animated GIFs. Findings and next steps in TODO.
- `IldaTest`: Antoniak means, bars recovery and consistency, fixed K,
  split–merge posterior.

### 2026-12-06: acceleration study and a faster `IldaGibbs`

- [docs/accel.md](accel.md): the same LDA Gibbs kernel in Java (plain,
  flat arrays, Vector API, SparseLDA), C, Rust and Python (pure, NumPy,
  numba, PyTorch blocked Gibbs and CVB0) on NIPS at K = 100 and 1000, with
  a literature check of sparse, alias and GPU samplers. Tuned Java is
  within 1.0–1.6× of C, Rust is as fast as C, numba as fast as both;
  SparseLDA is 20× faster than `LdaGibbs` at K = 1000. Kernels in
  `bench/accel/`, numbers in
  [eval/results/accel-lda.md](../eval/results/accel-lda.md).
- `topics.simple.IldaGibbs`: primitive arrays instead of boxed lists
  (term-major topic-term counts); the same chain bit for bit
  (`IldaEquivalenceTest` against `IldaGibbsBoxed`, the previous version in
  the tests), 2.9× per sweep. β estimated from the histogram of the
  counts (`DirichletEstimation.estimateAlphaMapHist`, `betaHistogram`):
  profiling had shown most of an iteration in its digamma calls. Together
  4.8× faster on NIPS over the first 214 iterations, about 7× at K = 350.

### 2026-12-06: β fixed, Teh's npbayes, ILDA on NIPS (B1)

- The NIPS runs with the 2011 settings did not converge: β, estimated by
  its MAP fixed point under a Gamma(0.1, 0.1) prior, and K feed each other
  (K 1018, β 0.006 at iteration 485). `IldaGibbs` keeps β fixed by default
  (`setFixedBeta`, `2026 fix`), as Teh et al. (2006) do; α and γ are still
  sampled. `IldaRuns` takes `--alpha=`, `--beta=`, `--gamma=`,
  `--estimate-beta` and Gamma hyperpriors `--alpha-prior=shape,rate` etc.
- [teh-npbayes.md](teh-npbayes.md): `IldaGibbs` against Teh's npbayes HDP
  code (read, not copied). The 2026 fixes match it at every step where the
  2011 code differed; the remaining differences are the deletion of empty
  topics, the start, the evaluation and DP trees. Teh's bars demo as the
  corpus `tehbars` (`VisCorpus.generateTehBarsCorpus`): all 10 bars in
  every seed ([ilda-tehbars.md](../eval/results/ilda-tehbars.md)).
- [ilda-nips.md](../eval/results/ilda-nips.md): three seeds of 1000
  iterations, 5–10 minutes each with the array version. β 0.5: K 18–22 at the
  perplexity of LDA with K1% topics; β 0.1: K1% 27–30 at a 15 % lower
  perplexity, K still growing slowly. LDA with ILDA's full K is 5–8 %
  better than ILDA (open, TODO).
