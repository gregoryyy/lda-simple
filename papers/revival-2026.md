# Reviving the Gibbs meta-sampler

*A 2026 re-creation of the code generator for networks of mixed membership,
and its experiments.*

Report of the lda-simple revival, 2026-12-06. Draft in Markdown, to become a
LaTeX report in the style of TN2011/1 (`ilda-2011/`).

## Abstract

Between 2009 and 2012, Gregor Heinrich developed a typology of topic models
as networks of mixed membership (NoMMs). He also built a *Gibbs
meta-sampler* that generates collapsed Gibbs samplers for such networks from
short model scripts. Only the generator's output was published (on
arbylon.net in 2011); the generator itself was not. This report describes how
the 2011 code was made executable again and how the meta-sampler was
re-created from the thesis, as a pipeline of pure functions over a typed
syntax tree. It then reports four results:

1. The re-created generator reproduces the published samplers **bit for
   bit** from their original scripts.
2. The comparison exposed four defects in the 2011 samplers, which went
   unnoticed because the hyperparameter estimation never ran.
3. One modelling rule, *node instances*, together with observed
   candidate lists covers the structures the 2011 generator needed manual
   code for: observed author lists (N2), autonomous branches (E2), parameter
   filtering, merged inputs (C3) and coupled nodes (C5). The
   expert–tag–topic models of the thesis's case study are generated from
   their scripts alone.
4. Training runs of all generated samplers on the NIPS corpus.

Section 6 asks what this means for the collaboration of humans and agents.
The work of several years, between 2009 and 2012, was reconstructed in one
day, in a few hours of a coding agent's work, from six prompts of about 500
words in total.

## 1 Introduction

The work behind this repository spans several stages:

| year | work | in the repository |
|---|---|---|
| 2005 | LDA Gibbs sampler with the report *Parameter estimation for text analysis* | `topics.lda2005` |
| 2009 | *A generic approach to topic models* (ECML PKDD): NoMMs and the idea of generating samplers | — |
| 2011 | TN2011/1 *"Infinite LDA"*, knowceans-ilda 0.96, and the published output of the meta-sampler (PAM5, HPAM1, HPAM2) with their scripts | `papers/ilda-2011`, `topics.simple`, `topics.paper`, `topics.cgen2011`, `models/` |
| 2012 | Doctoral thesis, Leipzig: theory of NoMMs, generic Gibbs sampling, the meta-sampler (Ch. 4–6, App. C), and a case study on expert finding (Ch. 10) | — |

The revival in 2026 had three goals:

1. Make the 2011 code executable again from its sources, with a 2026 build.
2. Re-create the meta-sampler. The brief was to use the thesis's options but
   not its design: a general AST-based, possibly functional design.
3. Extend it until it generates the models of the thesis, in particular the
   expert–tag–topic (ETT) models of the case study.

## 2 Background

A NoMM node is a set of Dirichlet–multinomial components. For each token, it
receives the values of its input edges, selects a component
$k = g(\text{parents})$, and draws its output from that component. With all
parameters integrated out, the full conditional of a group $H$ of dependent
hidden edges is a product over the nodes $\ell$ it touches (thesis Eq. 6.5):

$$
p(H_i = h \mid \cdot) \propto \prod_\ell
\frac{n^{\neg i}_{k_\ell, t_\ell} + \alpha_{j_\ell, t_\ell}}
     {\sum_t n^{\neg i}_{k_\ell, t} + \sum_t \alpha_{j_\ell, t}}
$$

The denominator drops out when a node's component does not depend on $H$.
For query documents, nodes shared across documents contribute their
estimated parameters instead (6.10). Estimators (6.7)–(6.9) and the held-out
likelihood (6.11) are generic too. The thesis classifies the local structures:

* nodes N1, N2 and N5;
* edges E1–E4;
* component selection C1–C5.

From this typology it derives the dependency groups that are sampled jointly.

## 3 Re-creation

### 3.1 Design

The generator is a chain of pure functions:

```
.mxn text → Script (syntax) → MixNet (semantics) → AST of the sampler class → Java text
```

All data types are Java records and sealed interfaces. The original design
had three features that became explicit values in the re-creation:

* Its *facets* were string templates whose result depended on the caller.
  They became functions that return AST fragments, given an immutable
  context: the phase (training or query), the location, and the bindings of
  edges to candidate values.
* Its structural rules lived in the templates. They moved into the analyser,
  which classifies node kinds, hyperparameter shapes and dependency groups
  (by union-find).
* Pretty-printing and parenthesisation by operator precedence live in one
  renderer. Products are built left-associatively, so the generated code
  evaluates floating-point expressions in the same order as the hand-written
  2011 code.

Details: `docs/IDEA.md`.

### 3.2 Node instances, observed nodes, several sequences

The 2011 generator needed manual adjustments for several structures (thesis
Fig. 6.6 and Fig. 10.5):

* observed parameters (ATM);
* branching (ETT1);
* parameter filtering (ETT2);
* merged inputs (ETT3).

The re-creation covers them with two rules:

1. **Node instances.** Every network line and output of a node is one
   instance, and instances of one parameter share their counts and
   hyperparameter. This covers:
   * E2: one node with outputs for words and tags;
   * E2A: θ used by the word and the tag branch of ETT1;
   * C5: coupled nodes `phi == phi2`;
   * C3: two instances emitting the same word, the C3A approximation (10.14).

   The full conditional stays the product over the touched instances. The
   dependency groups stay a union-find over instances, which reproduces ETT2's
   joint $(x, z, u)$ (10.11) and ETT3's split into $\{x, z^{(x)}\}$ and
   $\{u, z^{(u)}\}$ (10.15).
2. **Observed candidate lists.** A sparse observed node (N2), such as the
   author list $\vec a_m$, has no counts. Its values are the candidates of its
   output edge, with a uniform weight. Next to a Dirichlet parent it acts as a
   filter ($u \in \vec c_m$ in ETT2).

Documents can carry several token sequences, such as words and tags. Their
side data is read from `<corpus>.<suffix>` and aligned with the
training/test split.

A rule for query sampling follows from the model. A hidden edge whose nodes
all keep fixed parameters for query documents carries no query state. When a
whole group is of this kind, as in ATM and ETT, query sampling disappears
and the held-out likelihood is computed directly.

## 4 Experiments

All experiments use the NIPS 0–12 corpus of the repository: 1740 documents,
V = 13649, 2.3 million tokens, 2037 authors and one section label per
document. The documents are split 90/10 into training and test documents,
with seed 4711.

This corpus differs from the one in the thesis's case study. That corpus
had V = 9570 after a document-frequency filter, and 2520 manual tags from a
vocabulary of 165, which are not in the repository. Here the section labels
serve as tags, as the conference tracks did in Heinrich (2011b).

### 4.1 Equivalence with the 2011 samplers

`eval.Compare` generates each 2011 model with the options of a published
sampler and compiles it in memory. It runs both samplers from the same seed
and compares all shared integer state arrays and the query perplexity. The
setting is 500 training and 55 test documents, 10 iterations and K = 5:

<!-- equivalence -->

The parallel variants are not deterministic and are checked for consistency
only.

### 4.2 Defects in the 2011 samplers

The comparison exposed four defects. Each is fixed in a commit after the
verbatim import and marked `2026 fix`:

1. **The hyperparameters were never estimated.** In `run()`, the loop variable
   `iter` shadows the field that `estAlpha()` checks against its burn-in. This
   affects all 10 samplers.
2. **The estimation would have failed.** The maps from components to
   hyperparameter groups were sized by the number of *query* documents, which
   gives an index out of bounds on the first call.
3. **The estimation would have had no effect.** The hyperparameter sums used
   in the denominators were not updated after estimation.
4. **HPAM1's `gammasum` was 0.** The constructor computed `L * gamma` before
   it assigned the constant `L = 3`. This one changed results; the regenerated
   sampler, which declares `L` as a constant, revealed it.

Defects 2 and 3 were latent: they could only show once defect 1 was fixed.

### 4.3 Coverage of the generator

The table lists every model with a script, its size, and the size of the
generated sampler, as non-blank, non-comment lines of Java:

| model | structures | script lines | generated lines | manual code |
|---|---|---|---|---|
| LDA | N1, C1 | 13 | 273 | none |
| PAM4 | C1B, grouped hyperparameters | 16 | 399 | none |
| PAM5 | C1B, grouped hyperparameters | 19 | 442 | none |
| hPAM1 | C2C (custom selector), E3 | 24 | 585 (parallel) | none |
| hPAM2 | C2C, E3 | 22 | 420 | none |
| ATM | N2 | 16 | 236 | none |
| MM-LDA | E2, two sequences | 19 | 349 | none |
| ETT1 | N2, E2A, two sequences | 24 | 337 | none |
| ETT2 | N2, E3, parameter filter | 21 | 295 | none |
| ETT3 | 2 × N2, C3A | 23 | 334 | none |
| SRCM | C5, E2, two sequences | 23 | 377 | none (no data) |
| LDCC, Bi-LDA, sLDA | E1S; several roots; N5/E4 | — | rejected | — |

In the thesis (Fig. 10.5), the generated ATM and ETT samplers needed 85–224
lines of manual modifications. Those lines added parameter filtering (ETT2)
and the retrieval functions. Here the samplers need no manual code. The
retrieval functions are not implemented yet.

The two counts are not directly comparable. The thesis counts commented
lines, and its generated code included document-completion perplexities and
the parallel FSE kernel.

### 4.4 Training runs

`eval.ModelRuns` trains each generated sampler with the parameters of its
script: K = 20 (PAM4: X = Y = 10; hPAM2: 15), α = β = 0.1, hyperparameters
estimated after 15 iterations, 100 iterations. Perplexity is measured on the
174 held-out documents after 20 query iterations, before and after training:

<!-- models -->

PAM5 samples its three topic levels jointly over 20 × 20 × 20 values per
token, which is too slow for the full corpus. It runs on 300 documents and 20
iterations:

<!-- pam5 -->

**Observations.**

* LDA, PAM4, hPAM2 and MM-LDA improve the held-out perplexity substantially.
* MM-LDA is close to LDA, since one label per document adds little.
* The author models (ATM, ETT1–3) improve little, because their query
  likelihood depends only on the trained topics of the test documents'
  authors. Many of these authors have no training document under a random
  document split.

The thesis instead measured document completion and retrieval quality,
which are not implemented here. A split that keeps test authors in training
would make the comparison fairer (GAPS Q10).

### 4.5 Consistency

`GeneratorTest` checks that the count statistics equal a recount from the
Markov state (`checkState`). It checks this after initialisation and after
training through hyperparameter estimation, for every supported model in its
option variants (joint/independent, serial/parallel, with and without
`correctSamples`). It also checks that the committed generated sources are
what the generator produces today. In total, 50+ tests.

## 5 Discussion

* **What carried over from the thesis.** The typology and the generic full
  conditional carried over directly. Being explicit about context made the
  facets testable, and the bitwise comparison made the re-creation
  verifiable against code nobody had run for 15 years.
* **What is approximate.** ETT3 uses the C3A approximation (10.14), while the
  thesis implementation used the exact C3B weight (10.13). The held-out
  likelihood of a C3 output is the geometric mean over the branches (thesis
  Sec. 9.3.2).
* **What is missing.** These are not implemented yet:
  * sub-sequences (E1S, LDCC);
  * several roots (Bi-LDA);
  * aggregation and regression nodes (sLDA);
  * dense observed weights;
  * non-parametric nodes (HDP);
  * `fastSerial` and split-state parallel sampling;
  * the retrieval functions of the case study;
  * a C target (estimated at 4–6 days).

## 6 From years to hours: a human–agent collaboration

The revival was done in one session of a coding agent on 2026-12-06, from
05:40 to <!-- end time --> UTC. The author's prompts are logged in
[`docs/sessions/2026-12-06-revival.md`](../docs/sessions/2026-12-06-revival.md):
six prompts of about 500 words in total, the longest of about 150. The
stages that the original work took several years for, from 2009 to 2012,
map to hours or minutes in the session:

| original work | years | session | elapsed |
|---|---|---|---|
| NoMM representation, generic full conditional, meta-sampler design, typology | 2009–2012 (with the thesis) | read from the thesis and re-created as code (prompt 2) | ≈ 30 min, prompt to commit, including the first bitwise equivalence |
| 2011 samplers and scripts, published as generator output | 2011 | made executable, compared, four defects found and fixed (prompts 1, 4, 5) | < 1 h |
| ETT case study: model design, generated code plus 85–224 lines of manual code per model | 2011–2012 | scripts inferred from the equations of Ch. 10, generated without manual code (prompt 4) | ≈ 20 min, prompt to commit |
| documentation, report | — | README, IDEA, TODO, DONE, GAPS, MODELS, this report: about 11 000 words | spread over the session |

The times are wall-clock times of the session, from the timestamps of the
prompts and commits. They exclude the time the author spent reading the
results.

The comparison is not between two ways of doing the same work. The years
were spent on *invention*: finding the representation, the equations and
the typology, writing them down precisely, and trying them on data. The
session was a *reconstruction* from that record. What the comparison shows
is how much of the remaining effort, the legwork, an agent can now carry.

### 6.1 What the agent did

* **Retrieval and setup.** It found the 2011 sources in the knowceans
  repositories and on arbylon.net, resolved their dependencies, and made the
  samplers run on the NIPS data.
* **Reading.** It read the 288-page thesis and extracted three things: the
  generic full conditional (6.5) and query conditional (6.10), the script
  grammar (Fig. C.2), and the option set. It inferred the ETT scripts from
  the model equations (10.1)–(10.16) and Fig. 10.4.
* **Design and implementation.** The design followed the one constraint the
  author gave: an AST, functional style. Within it, the agent chose the
  details: immutable records for the AST, the facets as pure functions, and
  *node instances* as a single rule for E2, C3A and C5 (IDEA §2.3). About
  2900 lines of generator code and 300 lines of tests.
* **Verification.** The agent built a harness comparing regenerated samplers
  with the published ones bit for bit. The harness found four defects in the
  2011 code (Sec. 4.2).
* **Bookkeeping.** It recorded every open decision as a question in
  `docs/GAPS.md`, with options and a proposal.

### 6.2 What the human contributed

The prompts are short because each relies on context only the author had.
They contain four kinds of input:

1. **Pointers.** These say where the knowledge is: "the knowceans repo",
   "arbylon.net/resources.html", "chapter 4 and an appendix", "in chapters 5
   and 9 there's a more general treatment". Each one replaced a search the
   agent could not have scoped by itself. For example, without the pointer
   to Ch. 4 and App. C, the agent would not have known that a grammar and an
   option list exist.
2. **Design constraints.** "use a general AST-based approach; possibly …
   functional" fixed the architecture in one sentence. That sentence holds
   the author's experience of what made the 2011 generator hard to extend.
3. **Decisions.** The answers to GAPS Q1–Q7 took eight lines (prompt 5).
   Each settled something the agent could not decide on its own:
   priorities (ATM first), policy (fix defects only after committing the
   originals), platform (Java 25), distribution (no committed jar), and
   publication (only after the author's explicit go).
4. **Purpose.** The decisions to write the reports, this section and the
   mixture-networks paper came from the author. None of them follows from
   the code.

### 6.3 Where judgement was needed

* **Oracles.** The decisive factor for trust was the existence of an oracle:
  the published 2011 samplers. Bitwise equivalence turned "the agent says
  it works" into a checkable fact. Where no oracle exists, as for ETT1–3,
  whose thesis implementation is not available, the generated samplers are
  only checked for internal consistency. Their faithfulness to the thesis
  rests on the agent's reading of the equations, and the author should
  review it.
* **Agent errors.** The agent made errors. Two of the generator bugs are an
  edge range declared twice and a variable name clash; the compiler and the
  tests caught both. The agent also attributed the 2011 ECML/PKDD paper to
  the wrong title, which was corrected only by checking the thesis
  bibliography. Errors of this kind do not stop a build. They stand out
  only to a reader who has the context.
* **Missing data.** The 165-tag data of the case study is not in the
  repository. The agent could substitute the conference tracks and say so
  (GAPS Q8), but it could not recover the original data.
* **Ambiguity.** Typos ("olda", "charge 5 and9") were resolved from context
  without asking. Real ambiguity went into GAPS.md instead of being guessed.

### 6.4 What this implies for the collaboration

* **What makes short prompts work.** A prompt of two lines works when the
  human knows (a) that a precise description exists and where it is, and
  (b) what a correct result must satisfy. Both come from having done the
  work. Without the thesis, the same prompts would have produced a plausible
  generator with no way to tell whether it was right.
* **The human's work shifts.** It moves from deriving and coding to
  pointing, constraining, deciding and verifying. The scarce resource is
  judgement about what to check. In this session, that judgement was
  encoded in the oracle and in the GAPS questions.
* **Records of past work gain value.** A thesis with a grammar, numbered
  equations and published reference output was directly executable by an
  agent fifteen years later. Work recorded less precisely would not have
  been.
* **Limits.** This is one session, with the original author as the human,
  on a closed formal domain with a reference implementation. It shows what
  is possible under favourable conditions. It does not measure what to
  expect in general.

### 6.5 Planned: re-deriving the thesis by prompting

A later part will document a prompting session that arrives at the key
inference equations and generalisations of the thesis. The author ran the
first successful re-prompting of this kind in April 2026 with ChatGPT; its
transcript will be added. The aim is to characterise the kinds of
mathematical inference and analogy-finding that language models are capable
of. The planned outline:

1. **Setting.** What the model is given: the NoMM representation and the
   LDA full conditional, without the generic equations.
2. **Targets.** The derivations, with thesis equation numbers:
   * the generic full conditional (6.5) and its count-quotient form (6.6);
   * the query conditional (6.10) and the perplexity (6.11);
   * the q-terms and their composition rule (9.3)–(9.6);
   * the sub-structure table (Fig. 9.2), including the C3B case distinction.
3. **Kinds of inference**, classified per step:
   * *recall* of standard results (Dirichlet–multinomial conjugacy, the
     Pólya urn);
   * *analogy*, transferring the LDA derivation to an arbitrary node;
   * *symbolic manipulation*, from ratios of Δ functions to count
     quotients;
   * *generalisation*, from single structures to the typology;
   * *errors* and how prompting recovered from them.
4. **Comparison** of the two sessions. In the re-derivation, the model
   produces the equations. In this session, the agent consumed them and
   produced code. Together, they cover the path from a model idea to a
   running sampler.

## 7 Reproduction

```sh
./gradlew build                 # tests, including bitwise equivalence and consistency
eval/run.sh 100                 # eval/results/equivalence.md, models.md, models-pam5.md
./gradlew generateSamplers      # models/*.mxn -> src/generated/java
```

## References

* G. Heinrich. *Parameter estimation for text analysis.* Technical report
  09RP008-FIGD, Fraunhofer IGD, 2009 (version 2.9; version 1.0 May 2005).
* G. Heinrich. *A generic approach to topic models.* Proc. ECML/PKDD, Part 1,
  pp. 517–532, 2009.
* G. Heinrich. *"Infinite LDA" – implementing the HDP with minimum code
  complexity.* Technical note TN2011/1, arbylon.net, 2011 (`ilda-2011/`).
* G. Heinrich. *Typology of mixed-membership models: towards a design
  method.* Proc. ECML/PKDD, 2011 (Heinrich 2011b).
* G. Heinrich. *A generic approach to topic models and its application to
  virtual communities.* Dr.-Ing. thesis, Universität Leipzig, 2012.
* G. Heinrich. *Session log of the 2026 revival.*
  `docs/sessions/2026-12-06-revival.md`.
* W. Li and A. McCallum. *Pachinko allocation: DAG-structured mixture models
  of topic correlations.* ICML 2006.
* M. Rosen-Zvi, T. Griffiths, M. Steyvers and P. Smyth. *The author-topic
  model for authors and documents.* UAI 2004.
