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
