# Gaps

Open questions and explicit assumptions of the 2026 revival.

* **Questions** are for the owner to answer.
* **Assumptions** are what the code and docs currently take for granted
  because they seemed clear enough not to ask. Check them and correct any
  that are wrong.

Status: 2026-12-06 08:30. Questions Q1–Q15 are answered; Q8 and Q10 wait for the owner's data. Q16 is open.

How this file works (the convention of the Lakeshore project's `docs/GAPS.md`):

- **Recording answers.** Answers are recorded with date, time and author:
  `**Answer** (2026-12-06 12:30, Gregor Heinrich): …`. Corrections of
  assumptions record the same in the **Correction** column. Short answers
  are fine.
- **If an answer changes,** the new answer goes on top with its own date,
  time and author. The earlier ones stay below it under *Earlier answers*,
  struck through, each with its date, time and author. Nothing is
  overwritten silently.
- **Resolving.** Once a question is answered, the decision moves into the
  document it affects (README, IDEA, TODO, the code). The entry gets a line
  `**Resolved** (date time, by whom): where the decision went`. Resolved
  entries stay as a record.
- **Adding entries.** Agents add new questions and assumptions as they find
  them. A question that blocks further work is marked **blocking**. Never
  act on a blocking question's proposed answer without the owner's reply.

## Questions

### Q1. Which of the pending models should the meta-sampler support first? — blocking for generator work beyond the current structures

All eleven models of the thesis's code-generator results (Fig. 6.6) now have
scripts in `models/`. Five generate and run: LDA, PAM4, PAM5, hPAM1 and
hPAM2. The other six parse, and the analyser rejects each with the structure
it lacks (`ModelTest.pendingModelsParseAndNameTheirStructure`):

| script | model | needs | data in the repo |
|---|---|---|---|
| `atm.mxn` | author–topic model | N2, observed sparse parameters | yes: `data/nips/nips.authors` |
| `mmlda.mxn` | MM-LDA | E2 branches, several sequences | no tag data; NIPS labels could serve |
| `ldcc.mxn` | LDCC | E1S sub-sequences | no segments; NIPS paragraphs (`getDocParBounds`) could serve |
| `bilda.mxn` | Bi-LDA | several root edges | no rating data |
| `srcm.mxn` | SRCM | C5 coupled nodes, E2, several sequences | NIPS citations (`nips.cite`) as the graph |
| `slda.mxn` | sLDA | N5 regression node, E4 aggregation, regression library | no response data |

Each structure also needs a data format and loading code in the generated
`main`. The 2011 generator handled this through manual adjustments (Fig. 6.6,
column "Man. adjustment").

- **Proposed:** ATM first, because it is the most widely used model in the
  list and NIPS has author data. Then MM-LDA (E2), then LDCC (E1S).
- **Answer** (2026-12-06 07:09, owner): "atm" — ATM first.
- **Resolved** (2026-12-06 07:09, agent): the generator now supports N2 (sparse observed nodes), node instances (E2, C5, C3A), parameter filtering and several sequences. ATM, MM-LDA, ETT1–ETT3 (new, thesis Ch. 10) and SRCM generate; ATM, MM-LDA and ETT1–3 run on NIPS (authors, labels). LDCC (E1S), Bi-LDA and sLDA remain; see Q11. Recorded in docs/MODELS.md, DONE.md, TODO.md.

### Q2. Should `estAlpha` keep the 2011 damping?

The 2011 generated `estAlpha` averages old and new values (`(old + new) / 2`)
and estimates only while a value is below 2. It also uses
`DirichletEstimation.estimateAlphaMap` with gamma prior (1, 0). In practice
it never ran, because `iter` was never incremented (see A4). The
regenerated samplers instead use an undamped Minka fixed point
(`util.DirichletMap`, 20 iterations) after `hyperBurnIn` iterations.

- **Proposed:** keep the undamped estimator. Add the 2011 damping as a
  preference (`hyperDamping = 1`) only if results on NIPS show oscillation.
- **Answer** (2026-12-06 07:09, owner): "yes, optional damping".
- **Resolved** (2026-12-06 07:09, agent): preference `hyperDamping` (weight of the old value; 0 = undamped, the default; 0.5 = the 2011 averaging) in the generated `estAlpha`, implemented by damped overloads in `util.DirichletMap`. The 2011 condition "estimate only below 2" is not reproduced. Recorded in docs/MODELS.md and README.

### Q3. Should the 2011 sources stay verbatim, defects included?

`cgen2011.Hpam1GibbsSampler` computes `gammasum` before the constant `L` is
set, so `gammasum` is 0. Its `run()` loop variable `iter` shadows the field.
Both defects are documented, not fixed (`eval/README.md`).

- **Proposed:** keep `topics.cgen2011`, `topics.simple` and `topics.paper`
  verbatim as historical references, apart from the package moves and
  accessors recorded in README. The regenerated samplers in `topics.cgen`
  are the corrected versions.
- **Answer** (2026-12-06 07:09, owner): "adjust defects after committing originals".
- **Resolved** (2026-12-06 07:09, agent): the originals stay verbatim in the history (initial import); a separate commit ("Fix the defects of the 2011 generated samplers") corrects them, each place marked `2026 fix`: the shadowed `iter` (all 10 samplers), the k→j maps sized by `Mq` instead of `M` and the hyperparameter sums never updated in `estAlpha` (both latent while `estAlpha` never ran), and HPAM1's `gammasum` before `L`. `Compare` needs no correction any more. Recorded in eval/README.md and DONE.md.

### Q4. Which Java baseline: 21 or 25?

The build uses a Java 21 toolchain, the JDK installed in the development
container. Java 25 has been the current LTS since September 2025. The code
uses no feature beyond 21.

- **Proposed:** stay on 21 for now and move to 25 when the build machines
  have it. It is a one-line change in `build.gradle.kts`.
- **Answer** (2026-12-06 07:09, owner): "25".
- **Resolved** (2026-12-06 07:09, agent): Java 25 toolchain in `build.gradle.kts`; the foojay resolver in `settings.gradle.kts` provisions the JDK when it is not installed. Recorded in README.

### Q5. Should generated sources and the jar be committed?

`src/generated/java` (the output of `./gradlew generateSamplers`) and
`dist/lda-simple.jar` are committed, so the repository can be read and run
without a build. The cost is that both must be regenerated when the
generator or the sources change.

- **Proposed:** keep both committed, as the 2011 site published its
  generated code. Add a test that fails when `src/generated` is stale.
- **Answer** (2026-12-06 07:09, owner): "gen code committed, but not jar built from local source".
- **Resolved** (2026-12-06 07:09, agent): `src/generated/java` stays committed; `dist/lda-simple.jar` is removed from git and ignored, `./gradlew dist` builds it locally (dist/README.md). `GeneratorTest.generatedSourcesAreUpToDate` fails when `src/generated` is stale.

### Q6. Is a C target wanted?

The thesis generator also emitted C (`language = C`). The new IR is
language-neutral apart from `JavaRenderer`, so a `CRenderer` and a small
runtime would be enough.

- **Proposed:** not now. Revisit if the samplers are needed outside the JVM.
- **Answer** (2026-12-06 07:09, owner): "c target: estimate effort; the ast should again be very similar, as in the 'implicit-ast' original implementation".
- **Resolved** (2026-12-06 07:09, agent): estimate in docs/TODO.md ("C target"): about 4–6 working days. The IR stays as it is apart from array lengths and labelled breaks; the work is a `CRenderer`, a small C runtime (corpus and side-data readers, the Cokus Mersenne twister, digamma, the Dirichlet estimators) and a bitwise test against the Java samplers. Not started.

### Q7. Is the repository to become public?

The code is GPL v3. The NIPS data comes with the 2011 knowceans
distribution. The thesis and the 2011 site are public.

- **Proposed:** it can be public once the owner confirms that redistributing
  `data/nips` is fine (A6).
- **Answer** (2026-12-06 07:09, owner): "repo can become public after my explicit go".
- **Resolved** (2026-12-06 07:09, agent): stays private until the owner says go. No action.

### Q8. Is the tag data of the ETT study available?

The ETT study of the thesis (Sec. 10.4) used 2520 manually assigned tags
with a vocabulary of C = 165, and a corpus filtered by document frequency
(V = 9570). Neither is in the repository: `data/nips` has V = 13649. The
earlier ETT paper (Heinrich 2011b, ECML/PKDD) used the conference tracks as
tags (thesis footnote 14 in Sec. 10.4.3). `ett1/2/3.mxn` and `mmlda.mxn`
use the NIPS section labels (`nips.labels`, one of 51 per document), which
are these tracks. So every document has exactly one tag, and ETT2's filter
and ETT3's tag branch have a single candidate (u = c_m).

- **Proposed:** if the 165-tag data (and the filtered corpus) still exist,
  add them as `data/nips/nips.tags` (one line of tag ids per document) and
  point `data.c` / `data.tagset` at it. Otherwise keep the tracks, as in
  2011b, and say so in the results (done in `papers/revival-2026.md`).
- **Answer** (2026-12-06 07:47, owner): "the tag and split data are not in the dataset? need to find backup and exact corpora".
- **Resolved** (2026-12-06 07:52, agent): waiting for the owner to find the
  backup of the exact corpora: the 165-tag data and the filtered NIPS corpus
  (V = 9570). Until then the ETT scripts use the conference tracks, as in
  Heinrich 2011b, and the results say so. When the data arrive: add them
  under `data/nips/`, point `data.c` / `data.tagset` at the tags, and rerun
  `eval/run.sh`. Tracked in TODO.

### Q9. Which data for SRCM?

SRCM (C5) generates and compiles, but the repository has no graph data in
the form the script expects (links and node attributes per graph).
`nips.cite` (citations) could provide links within one graph.

- **Proposed:** leave SRCM as a compile-only example until a data set is
  chosen.
- **Answer** (2026-12-06 07:47, owner): "recover from the original paper".
- **Resolved** (2026-12-06 07:52, agent): the SRCM paper (Sinkkonen,
  Parkkinen, Aukia, Kaski, NIPS workshop 2008) used the Cora and Citeseer
  citation graphs with binary word attributes (Sen & Getoor 2007). Both are
  now in `data/linqs/`, converted by `convert.py`; the sizes match the paper.
  Running SRCM on them needs two structures that `srcm.mxn` approximates
  today:
  - a link emits *two* observed vertices from one topic (a sub-sequence of
    length 2, E1S);
  - an attribute pair emits *two* observed values, a vertex and a word,
    from one topic (coupled observed leaves, E3).

  Both are part of the Q11 work. The script and a data reader follow with
  it.

### Q10. Which evaluation protocol for the author models?

ATM and ETT1–3 have no document-level state, so their query perplexity
depends only on the trained author (and tag) topics of the test documents'
authors. With a random 90/10 document split, many test authors have little
or no training data, and the perplexity barely improves with training
(`eval/results/models.md`). The thesis evaluated retrieval (expert finding,
tag queries), not perplexity.

- **Proposed:** add a split that keeps the authors of test documents in the
  training set, and report perplexities with both splits. Retrieval
  functions (10.6)–(10.7) later.
- **Answer** (2026-12-06 07:47, owner): see Q8: the split of the study is
  not in the data set either; the backup and the exact corpora are to be
  found.
- **Resolved** (2026-12-06 07:52, agent): waiting for the owner's data. The
  thesis split will replace the random 90/10 split when it is found. Until
  then, a split that keeps test authors in training remains an option for
  the perplexities (TODO).

### Q11. Which structures next: E1S (LDCC), several roots (Bi-LDA), N5/E4 (sLDA), exact C3B?

- **Proposed:** LDCC (E1S) first, with NIPS paragraphs as segments
  (`NumCorpus.getDocParBounds`). Then the exact C3B weight (10.13) as an
  option for ETT3, which the thesis implementation used. Bi-LDA and sLDA
  need data that is not in the repository.
- **Answer** (2026-12-06 07:47, owner): "all n and e structures except for regression branches which may require other data".
- **Resolved** (2026-12-06 07:52, agent): the next generator work package
  is every N and E structure of the typology except regression (N5B):
  - N2 dense;
  - N3 (A, structured Dirichlet; then B);
  - N4 (Gaussian components);
  - N5A (selection) with E4 aggregation branches;
  - E1S sub-sequences;
  - E3 with several observed leaves.

  The order and the data are in TODO.md and ROAD.md, theme A.

### Q12. Where should the revival report live, and in which form?

`papers/revival-2026.md` describes the revival and the experiments, so that
it can become a LaTeX report later.

- **Proposed:** keep it in Markdown until the experiments are settled
  (Q8, Q10), then convert it with the TN2011/1 style (`papers/ilda-2011/myoptions.sty`).
- **Answer** (2026-12-06 07:47, owner): "md at first, informal notes that later distill into a paper".
- **Resolved** (2026-12-06 07:52, agent): the reports stay Markdown notes in
  `papers/` and are distilled into papers later. No LaTeX conversion for
  now (TODO updated).

### Q13. Can the April 2026 re-derivation transcript be added?

`papers/revival-2026.md` Sec. 6.5 plans a part on re-deriving the inference
equations of the thesis by prompting, based on the session of April 2026
with ChatGPT. The transcript is not in the repository.

- **Proposed:** add it as `docs/sessions/2026-04-chatgpt-derivation.md`
  (prompts and answers, with typos corrected as in the revival log), with a
  note on which model version was used. Then annotate each step with the
  kind of inference (recall, analogy, symbolic manipulation, generalisation,
  error).
- **Answer** (2026-12-06 07:40, owner): "yes coming".
- **Resolved** (2026-12-06 07:41, agent): the transcript is to be added as
  `docs/sessions/2026-04-chatgpt-derivation.md`; the annotation and the
  report section (revival report Sec. 6.5) wait for it. Tracked in TODO.

### Q14. Should "mixture network" replace "NoMM" in the code and docs as well?

The mixture-networks paper (`papers/mixture-networks/`) introduces NoMMs as
mixture networks. The code (`mixnet`), the scripts (`.mxn`) and the docs
still say NoMM in places.

- **Proposed:** use "mixture network" in prose (README, MODELS, IDEA) with
  "(NoMM in the thesis)" at first mention. Keep the names `mixnet` and
  `.mxn`, which already fit.
- **Answer** (2026-12-06 07:35, owner): "yes".
- **Resolved** (2026-12-06 07:40, agent): "mixture network" is used in the
  prose of README, IDEA, MODELS, DONE, the revival report, the javadoc and
  the comments of the generated samplers, with the thesis term (network of
  mixed membership, NoMM) at first mention. The names `mixnet`, `.mxn`,
  `MixNet` and `MixNetKernelGenerator` stay. The session log, GAPS and
  ROAD keep "NoMM" where they quote or refer to the thesis.

### Q15. Where should the mixture-networks paper go?

It is a draft in Markdown with generated Mermaid diagrams, based on thesis
Ch. 5 and 9.

- **Proposed:** keep it in Markdown with the diagrams generated by
  `papers/mixture-networks/diagrams.py`. For LaTeX, generate the diagrams as
  Graphviz (`--diagram dot`) or TikZ. A venue or arXiv is the owner's
  decision.
- **Answer** (2026-12-06 07:35, owner): "papers/".
- **Resolved** (2026-12-06 07:40, agent): the paper stays in
  `papers/mixture-networks/`, in Markdown with generated diagrams, listed
  in `papers/README.md`. No venue for now.

### Q16. Is there a NIPS corpus with paragraph boundaries, or the LDCC data of the thesis?

LDCC (sub-sequences, E1S) now generates (GAPS Q11). The plan was to use NIPS
paragraphs as segments, but `data/nips/nips.corpus` has none: every line is
one bag of words (the paragraph format of `NumCorpus`, which repeats
`nterms term:count …` per paragraph, is not used). Word order is lost too,
so segments cut from a document are random subsets of its words, and the
segment topics carry no information beyond the document. Thesis Fig. 6.6
lists LDCC among the generated models but reports no experiment.

- **Proposed:** until real segments are available, test on the synthetic
  corpus `data/synthetic/ldcc` (drawn from the model, with known segment
  topics) and run NIPS with segments of 50 words for scale only. If the
  backups have NIPS in paragraph format (or the full texts), add it as
  `data/nips/nips-par.corpus` and run LDCC on it.
- **Answer:** open.

## Assumptions

| ID | Assumption | Basis | Correction |
| --- | --- | --- | --- |
| A1 | The target model list is the thesis's code-generator results (Fig. 6.6): LDA, ATM, LDCC, PAM4, PAM5, hPAM1, hPAM2, sLDA, MM-LDA, Bi-LDA and SRCM. | owner, "mxn files for lda and others"; thesis Fig. 6.6 | |
| A2 | Scripts for unsupported structures follow the BNF of Fig. C.2 and the model equations of Ch. 4/5. They are drafts until the generator supports them. The sub-sequence syntax `n in s` (one example in the BNF) is now supported; its reading is A16. | thesis Fig. C.2, Eqs. (5.10)–(5.17) | |
| A3 | Regenerated samplers must equal the 2011 samplers bit for bit wherever the 2011 code is correct. Deviations are allowed only for documented 2011 defects. | eval/README.md | |
| A4 | The 2011 samplers never estimated hyperparameters, because their `run()` declares a local `iter`. This is a defect, not a design choice. | 2011 sources, `cgen2011.*.run` | confirmed by Q3 answer; fixed 2026-12-06 |
| A5 | The 2011 scripts `pam.mxn`, `hpam.mxn` and `hpam2.mxn` are kept unchanged, including `runModel = 1` in `hpam.mxn`. The build passes `--no-run` instead of editing them. | models/, build.gradle.kts | |
| A6 | `data/nips` may be redistributed with the code, as in the 2011 knowceans packages. | data/nips/readme.txt, sources.txt | |
| A7 | Generated samplers go to the package `org.knowceans.topics.cgen` unless a script sets `package`. | Analyzer defaults; 2011 package name | |
| A8 | The parallel kernels follow 2011 syncMode 0: rows of topic-node counts are synchronised and reads are not. Results are not deterministic, and statistical checks are enough for them. | thesis Ch. 6; 2011 `p` samplers | |
| A9 | The Python port stays a port of the ILDA sampler. The meta-sampler has no Python target. | README | |
| A10 | Instances of one node (several network lines or outputs of one parameter) share all counts and the hyperparameter; coupled nodes (`phi == phi2`) use the primary node's dimensions and hyperparameter. | thesis Sec. 5.3 (E2, C5), Eq. (10.14) | |
| A11 | Observed nodes are sparse and uniform (1/\|a_m\|), as in ATM; weighted observed parameters (dense N2) are not supported yet. | thesis Fig. 4.5(b), Eq. (10.15) `a_{m,x}` | |
| A12 | The query perplexity of a model with several parent instances of the visible edge (C3) is the geometric mean over the branches. | thesis Sec. 9.3.2 | |
| A13 | A dependency group whose edges are touched only by topic and observed nodes needs no query sampling (ATM, ETT): its likelihood is computed directly from the trained parameters. | generalisation of the query-stateless rule (IDEA.md) | |
| A14 | The LINQS Cora/Citeseer data (`data/linqs/`) may be redistributed with the repository: no licence is stated, and they are distributed for research and widely mirrored. | data/linqs/README.md | |
| A15 | The samplers published in 2011 (`topics.cgen2011`) are an earlier state than the code of the thesis experiments: their defects would have prevented the hyperparameter estimation that the thesis reports. The fixed versions stand in until the owner's backups are compared. | owner, 2026-12-06 07:52; revival report Sec. 4.2 | |
| A16 | Sub-sequences are written as in `ldcc.mxn`: the super-sequence is declared first (`segments = y : m, s : M, w[m].length : S`) and is latent, since its tokens are the sub-sequences and its variable is a hidden edge. The sub-sequence follows with `n in s`. Its tokens are `w[m][s][n]`. The segment index `s` is declared as an edge and is a *position*: its value is the flat index of the segment, so a node has one component per segment (`thetay : S, K` with `s,y >> thetay[s]`). The thesis writes the component as (m, s) (Fig. 4.5(c)), which is the same. Only one level of nesting and the `in` form are supported (`ni` is rejected). | thesis Fig. C.2, Sec. 5.3.1, Eq. (6.6) | |
| A17 | A corpus without paragraphs is cut into segments of `segmentLength` words after shuffling (`corpus.Segments`); a corpus in the paragraph format of `NumCorpus` uses its paragraphs. | Q16 | |
| A18 | `CokusRandom` seeds its generator with `seed \| 1` (Knuth's seeding needs an odd start), so seeds 2k and 2k + 1 give identical runs. This is kept for bit-identity with the 2011 code; multi-seed evaluations use odd seeds spaced by 2. | `util.CokusRandom.setSeed` | |
| A19 | The Antoniak table counts are drawn by simulating the Chinese restaurant (customer i opens a table with probability α/(α + i)), as in TN2011/1, not from the Stirling numbers. The 2011 Stirling version (`randAntoniakStirling`, deprecated) multiplied the cached Stirling row in place, so repeated calls with the same n drew from a corrupted distribution (α = 1, n = 50: 49.97 tables on average instead of 4.50). Its TODO, that direct simulation gave *higher* counts, was this defect. | `util.Samplers`, `util.RandomSamplers` | |
| A20 | ILDA's held-out perplexity folds in test documents with the prior α τ_k over the known topics, τ renormalised over them (the HDP predictive for a new document without new topics). 2011 used a symmetric α per topic and marked the HDP version as TODO. | `IldaGibbs.initq`, `ppx` | |
| A21 | A topic born during a Gibbs sweep takes its weight from the new-topic mass by stick-breaking, b ~ Beta(1, γ) (Teh et al. 2006). A topic that dies returns its weight to it. τ is resampled from the table counts once per iteration. 2011 resampled τ after every birth and death, which with exact table counts costs a pass over all tokens each time. | `IldaGibbs.run`, Python port | |
| A22 | ILDA's number of topics is reported as K (all active topics) and K1% (topics with at least 1 % of the tokens). The Gibbs sampler keeps a tail of topics with a few tokens each that are born and die; K1% is the number the bars runs are judged by. A bar counts as recovered if a topic has cosine similarity above 0.9 to it. | `topics.IldaRuns` | |
