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

## 6 Reproduction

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
* W. Li and A. McCallum. *Pachinko allocation: DAG-structured mixture models
  of topic correlations.* ICML 2006.
* M. Rosen-Zvi, T. Griffiths, M. Steyvers and P. Smyth. *The author-topic
  model for authors and documents.* UAI 2004.
