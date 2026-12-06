# TODO

Open points of the 2026 revival, roughly by priority. The long-term plan is in [ROAD.md](ROAD.md). The meta-sampler rejects
unsupported structures with a message instead of generating wrong code.

## Meta-sampler: model coverage (thesis typology, Ch. 4/5)

Supported since 2026-12-06: N2 (sparse), E2, E3, C3 (C3A), C5, parameter
filters, several sequences and sub-sequences E1S ([MODELS.md](MODELS.md)).

**Next work package (GAPS Q11): all N and E structures except regression.**
In order, each with a script, data and a `checkState` test:

- [x] **E1S sub-sequences** (`ldcc.mxn`), done 2026-12-06: latent
      super-sequences, position edges, the sub-sequence factor (6.6). Tested
      on a synthetic segmented corpus (`data/synthetic/ldcc`). Open:
  - [ ] LDCC on real segments: NIPS has no paragraphs (GAPS Q16).
  - [ ] Speed: the factor (6.6) costs L · (K + N_s) logarithms per segment,
        about 4× LDA per iteration on the synthetic corpus and 6× on NIPS
        (`eval/results/ldcc-nips.md`). Cache the log
        rising products per (count, group, t), or use log-gamma differences.
  - [ ] Recursive sub-sequences (sections, paragraphs, words) and the
        `ni` form of the grammar; the likelihood of a whole sub-sequence as
        one token (thesis footnote to (6.11)), needed where a sub-sequence
        is the observed unit (SRCM links).
- [ ] **Several observed leaves per token** (E3 on observed edges) and links
      as length-2 sub-sequences. Together with E1S they give the faithful
      SRCM (`srcm.mxn`) on Cora/Citeseer (`data/linqs/`, GAPS Q9). Compare
      with the paper: link and attribute perplexities, and class recovery.
- [ ] **N2 dense:** observed weights `a_{m,x}` instead of uniform lists.
- [ ] **N5A + E4: aggregation by selection.** A label drawn from the
      document's topic set (topic–tag model of Bundschus et al. 2009,
      thesis (5.13)); NIPS labels as labels.
- [ ] **N4 non-discrete components:** Gaussian components with conjugate
      priors (normal–inverse-Wishart; collapsed), as in GM-LDA. Needs
      continuous features: synthetic data first.
- [ ] **N3A structured Dirichlet** (mixture of Dirichlets, (5.6)), then
      **N3B** non-conjugate priors (logistic normal, CTM): an M-step or
      auxiliary-variable sampling inside the Gibbs sweep.
- Excluded for now: N5B regression branches (sLDA), which need other data.

Other structure work:

- [ ] **Exact C3B** (10.13) as an option next to the C3A approximation; the
      thesis implementation of ETT3 used C3B.
- [ ] **Several root edges** (`bilda.mxn`): ratings indexed by user and movie.
- [ ] **Retrieval functions** of the ETT models (10.6), (10.7), (10.12),
      (10.16): expert and tag queries (GAPS Q10).
- [ ] **Design support:** print the w-term product and the likelihood of a
      script (thesis Fig. 9.2) before generating code. Diagrams are done:
      `MixNetKernelGenerator --diagram mermaid|dot`.
- [ ] **Non-parametric nodes:** a DP/HDP node type that would make the
      `topics.simple.IldaGibbs` direct-assignment sampler a generated model.

## ILDA (ROAD B1–B3)

Fixed on 2026-12-06: the Antoniak table sampler of the library and the
bookkeeping of `topics.simple.IldaGibbs` (`2026 fix`); bars runs in
`eval/results/ilda-bars.md`. Split–merge started (B2).

- [x] **B1 NIPS runs** (2026-12-06, `eval/results/ilda-nips.md`): three
      seeds of 1000 iterations with beta fixed at 0.5 and 0.1, against LDA
      at ILDA's K1% and K. beta 0.5: K 18–22, the perplexity of LDA at K1%;
      beta 0.1: K1% 27–30, perplexity about 15 % lower, below LDA at K1%.
      LDA at ILDA's full K is 5–8 % better than ILDA.
- [ ] **B1 gap to LDA at K:** find why LDA with ILDA's K beats ILDA on
      NIPS (Teh et al. 2006 report the HDP at the best LDA). Check the query
      sampler (fold-in with alpha tau_k against a flat prior over the
      topics), LDA with ILDA's tau as an asymmetric prior, the bars runs
      the same way, and longer ILDA chains.
- [ ] **B1 on NIPS, beta 0.1:** K is still growing at iteration 1000 (94–95,
      about 10 per 200 iterations, small topics), while K1%, alpha, gamma and
      the perplexity have levelled off. Run longer (3000 iterations, now about
      half an hour), and choose beta by held-out perplexity or sample it under
      a prior with shape above 1 (Metropolis–Hastings on log beta with the
      Dirichlet-multinomial likelihood), checking that the feedback below does
      not return.
- [ ] **B1 on bars:** one or two bars stay split over two topics (K1% 10–12
      instead of 10). The duplicate topic also absorbs tokens of other
      bars, so a merge alone does not resolve it.
- [ ] **B2 split–merge, measure:** `IldaRuns 500 5 bars 0 1 20` against the
      Gibbs runs; write `eval/results/ilda-splitmerge.md` (the posterior check
      on a tiny corpus, the bars runs, the GIFs).
- [ ] **B2 finding to check:** with split–merge, bars fragment into more
      topics (K1% 22 against 11 after 300 iterations) at the same perplexity.
      Hypothesis: the posterior of K is broad, the more so with the 2011
      hyperpriors on alpha and gamma (Gamma(5, 0.1), mean 50), and Gibbs
      alone looks cleaner because it mixes poorly. Test weaker hyperpriors
      (`setGammaPrior`) and fixed hyperparameters over seeds.
- [ ] **B2 proposals:** merge proposals aimed at similar topics (pairs drawn
      by the similarity of their word distributions, with that probability in
      the acceptance ratio); a merge followed by restricted Gibbs over the
      absorbed tokens.
- [ ] **B2 animations:** births, deaths, splits and merges side by side for
      Gibbs and split–merge, once the proposals have an effect; optionally
      several seeds.
- [ ] **Paper listing** (`topics.paper.IldaGibbs`): run it on bars with the
      fixed library to document what its own defects do (kept verbatim).
- [ ] **Python port:** stick-breaking and initialisation fixed, but it
      remains slow (pure Python loops). Compile the sweep with numba, which
      runs the LDA kernel as fast as C and Java with flat arrays
      ([accel.md](accel.md)). Mirror split–merge only if needed.
- [x] **Speed** (2026-12-06, [accel.md](accel.md)): primitive arrays instead
      of boxed lists (the same chain bit for bit, 2.9× per sweep), beta
      estimated from the histogram of the counts (the digamma calls of its
      fixed point were most of an iteration on NIPS); together 4.8× on NIPS
      over the first 214 iterations, about 7× at K = 350.
- [ ] **Sparse ILDA sweep:** SparseLDA buckets for `IldaGibbs` (the
      new-topic weight alpha tau_new / V in the smoothing bucket); then the
      doubly sparse parallel HDP sampler of Terenin et al. (EMNLP 2020).
- [x] **B1 on NIPS, K runs away** (2026-12-06): with beta estimated by
      the 2011 MAP fixed point (Gamma(0.1, 0.1) prior), beta and K feed each
      other (K 1018, beta 0.006 at iteration 485). beta is now fixed by
      default, as in Teh et al. (2006) and Teh's npbayes code
      ([teh-npbayes.md](teh-npbayes.md)); `IldaRuns --estimate-beta` keeps
      the 2011 behaviour. Bars: `ilda-bars.md` still has the 2011 estimate
      (beta about 0.07); rerun with beta fixed when the bars results are next
      regenerated.
- [ ] **DP trees** (ROAD D): npbayes builds any tree of DPs with a parent
      index per DP and shared concentration parameters; the same for
      `IldaGibbs` would give grouped and nested corpora (corpus, group,
      document).

## C target (GAPS Q6: estimate)

The thesis generator also emitted C. The 2026 AST is close to the original's
"implicit AST" (facets per language), and it is language-neutral apart from
`JavaRenderer`. Estimate: **about 4–6 working days.**

| part | work | days |
|---|---|---|
| IR | array lengths as explicit `int *wlen` (now `.length`), labelled `break` as `goto`, allocation and freeing of jagged arrays | 0.5–1 |
| `CRenderer` | statements and expressions (mostly as in Java), declarations as a `struct` plus functions, `main` | 1–1.5 |
| C runtime | corpus reader (svmlight format), side-data reader, split, the Cokus Mersenne twister (as `CokusRandom`), digamma, Dirichlet fixed point | 1.5–2 |
| parallel | OpenMP `parallel for` with per-thread generators; critical sections for topic rows (syncMode 0) | 0.5–1 |
| tests | build with `cc` from the tests, bitwise equivalence with the Java samplers (same generator, same evaluation order) | 1 |

The user code in selector blocks is Java, but the C2C selectors in use are
also valid C.

## Meta-sampler: options

- [ ] **Faster kernels** ([accel.md](accel.md)): term-major topic-term
      counts and cached denominators in the generated code (2× for LDA,
      same chain); sparse buckets as the first fast kernel (ROAD C1); the
      Vector API behind an option while it is an incubator module.
- [ ] `fastSerial` (Ch. 8): bound-based fast sampling. Only a marker comment
      is generated today.
- [ ] `syncMode = 1`, split state (copy counts per thread and merge after each
      iteration). Only syncMode 0 (synchronised topic rows) and 2 (no
      synchronisation) are generated.
- [ ] `formatCode`: rendering is already formatted; the option is ignored.
- [ ] `import` edge cases of `code@import` (static imports, wildcards).
- [ ] Hyperparameter priors other than the non-informative gamma. (Damping
      is done: `hyperDamping`.)

## Evaluation

- [ ] Compare the parallel variants (`p`, `ip`) statistically (perplexity
      over seeds). They are not deterministic, so bitwise checks do not apply.
- [ ] Topic quality (coherence) for the generated PAM4/HPAM samplers on NIPS.
- [ ] **When the owner's backups are at hand:**
      - the exact corpora of the thesis: the 165-tag data, the filtered
        NIPS corpus (V = 9570) and the study's split (GAPS Q8, Q10). Then
        rerun `eval/run.sh` with them;
      - the code of the thesis experiments. Compare it with the fixed 2011
        samplers (`topics.cgen2011`) and with the regenerated ones, and
        check the four `2026 fix` corrections against it (GAPS A15).
- [ ] Until then, optionally: a split that keeps the authors of test
      documents in training, for ATM and ETT perplexities.
- [ ] A benchmark harness (JMH) to replace the rough timings in `Compare`.

## Repository

- [ ] CI workflow: `./gradlew build` plus `eval` on a small subset.
- [ ] `pyproject.toml` for the Python port, managed with uv.
- [ ] Publish the Javadoc site (`./gradlew javadoc` builds it, including
      the generated samplers), like the 2011 preview on arbylon.net, once the
      repository is public (GAPS Q7).
- [ ] Keep `papers/` as Markdown notes; distil them into papers later
      (GAPS Q12).
- [ ] Revival report Sec. 6.5: the prompting study of the thesis equations.
      The owner is providing the April 2026 transcript (GAPS Q13); add it as
      `docs/sessions/2026-04-chatgpt-derivation.md`, annotate each step by
      kind of inference, then write the section.
- [ ] Mixture-networks paper: Graphviz/TikZ diagrams once it is distilled
      into a LaTeX paper.
