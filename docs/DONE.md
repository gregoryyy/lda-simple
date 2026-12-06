# DONE

## 2011: original work (Gregor Heinrich)

- TN2011/1 *"Infinite LDA": implementing the HDP with minimum code complexity*
  (`paper/`), with the sampler listing (`topics.paper.IldaGibbs`).
- knowceans-ilda 0.96: `topics.simple.IldaGibbs` (v0.95), `LdaGibbs`, the
  knowceans-tools classes (`corpus`, `util`) and the NIPS corpus.
- Generated samplers from the 2009 Gibbs meta-sampler, published on
  arbylon.net (`topics.cgen2011`, scripts in `models/`).
- Doctoral thesis, Leipzig 2012: theory and design of NoMMs and of the
  meta-sampler. Its code was never published.

## 2026: revival

### Repository and build
- Restructured into `paper/`, `src/` (by package), `lib/`, `data/`, `eval/`,
  `dist/`, `models/` and `docs/`.
- Gradle 9.9 Kotlin DSL build:
  - wrapper with a SHA-256 pin, version catalog, Java 21 toolchain,
    configuration cache
  - `generated` source set and `generateSamplers` task
  - `eval` task and `dist` fat jar
  - JUnit 5
- Executable runner `topics.simple.TopicRun` for LDA, ILDA and the paper
  listing, plus the synthetic "bars" corpus.
- Python port `src/main/python/ilda_gibbs.py`, with its two crash bugs fixed.

### Gibbs meta-sampler (`org.knowceans.mixnet`)
- Parser for the NoMM script language (App. C, Fig. C.2):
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
