# Gaps

Open questions and explicit assumptions of the 2026 revival.

* **Questions** are for the owner to answer.
* **Assumptions** are what the code and docs currently take for granted
  because they seemed clear enough not to ask. Check them and correct any
  that are wrong.

Status: 2026-12-06 06:35.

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
- **Answer:**

### Q2. Should `estAlpha` keep the 2011 damping?

The 2011 generated `estAlpha` averages old and new values (`(old + new) / 2`)
and estimates only while a value is below 2. It also uses
`DirichletEstimation.estimateAlphaMap` with gamma prior (1, 0). In practice
it never ran, because `iter` was never incremented (see A4). The
regenerated samplers instead use an undamped Minka fixed point
(`util.DirichletMap`, 20 iterations) after `hyperBurnIn` iterations.

- **Proposed:** keep the undamped estimator. Add the 2011 damping as a
  preference (`hyperDamping = 1`) only if results on NIPS show oscillation.
- **Answer:**

### Q3. Should the 2011 sources stay verbatim, defects included?

`cgen2011.Hpam1GibbsSampler` computes `gammasum` before the constant `L` is
set, so `gammasum` is 0. Its `run()` loop variable `iter` shadows the field.
Both defects are documented, not fixed (`eval/README.md`).

- **Proposed:** keep `topics.cgen2011`, `topics.simple` and `topics.paper`
  verbatim as historical references, apart from the package moves and
  accessors recorded in README. The regenerated samplers in `topics.cgen`
  are the corrected versions.
- **Answer:**

### Q4. Which Java baseline: 21 or 25?

The build uses a Java 21 toolchain, the JDK installed in the development
container. Java 25 has been the current LTS since September 2025. The code
uses no feature beyond 21.

- **Proposed:** stay on 21 for now and move to 25 when the build machines
  have it. It is a one-line change in `build.gradle.kts`.
- **Answer:**

### Q5. Should generated sources and the jar be committed?

`src/generated/java` (the output of `./gradlew generateSamplers`) and
`dist/lda-simple.jar` are committed, so the repository can be read and run
without a build. The cost is that both must be regenerated when the
generator or the sources change.

- **Proposed:** keep both committed, as the 2011 site published its
  generated code. Add a test that fails when `src/generated` is stale.
- **Answer:**

### Q6. Is a C target wanted?

The thesis generator also emitted C (`language = C`). The new IR is
language-neutral apart from `JavaRenderer`, so a `CRenderer` and a small
runtime would be enough.

- **Proposed:** not now. Revisit if the samplers are needed outside the JVM.
- **Answer:**

### Q7. Is the repository to become public?

The code is GPL v3. The NIPS data comes with the 2011 knowceans
distribution. The thesis and the 2011 site are public.

- **Proposed:** it can be public once the owner confirms that redistributing
  `data/nips` is fine (A6).
- **Answer:**

## Assumptions

| ID | Assumption | Basis | Correction |
| --- | --- | --- | --- |
| A1 | The target model list is the thesis's code-generator results (Fig. 6.6): LDA, ATM, LDCC, PAM4, PAM5, hPAM1, hPAM2, sLDA, MM-LDA, Bi-LDA and SRCM. | owner, "mxn files for lda and others"; thesis Fig. 6.6 | |
| A2 | Scripts for unsupported structures follow the BNF of Fig. C.2 and the model equations of Ch. 4/5. They are drafts until the generator supports them. This applies in particular to the sub-sequence syntax `n in s` in `ldcc.mxn`, for which the BNF gives one example only. | thesis Fig. C.2, Eqs. (5.10)–(5.17) | |
| A3 | Regenerated samplers must equal the 2011 samplers bit for bit wherever the 2011 code is correct. Deviations are allowed only for documented 2011 defects. | eval/README.md | |
| A4 | The 2011 samplers never estimated hyperparameters, because their `run()` declares a local `iter`. This is a defect, not a design choice. | 2011 sources, `cgen2011.*.run` | |
| A5 | The 2011 scripts `pam.mxn`, `hpam.mxn` and `hpam2.mxn` are kept unchanged, including `runModel = 1` in `hpam.mxn`. The build passes `--no-run` instead of editing them. | models/, build.gradle.kts | |
| A6 | `data/nips` may be redistributed with the code, as in the 2011 knowceans packages. | data/nips/readme.txt, sources.txt | |
| A7 | Generated samplers go to the package `org.knowceans.topics.cgen` unless a script sets `package`. | Analyzer defaults; 2011 package name | |
| A8 | The parallel kernels follow 2011 syncMode 0: rows of topic-node counts are synchronised and reads are not. Results are not deterministic, and statistical checks are enough for them. | thesis Ch. 6; 2011 `p` samplers | |
| A9 | The Python port stays a port of the ILDA sampler. The meta-sampler has no Python target. | README | |
