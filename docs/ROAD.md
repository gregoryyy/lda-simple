# Roadmap

The long-term plan for lda-simple after the 2026 revival, by theme. Each
item says what it builds on in the thesis and what it needs before it can
start (**needs**), and when it counts as done (**done when**). Short-term
tasks are in [TODO.md](TODO.md), finished work in [DONE.md](DONE.md), and
open decisions in [GAPS.md](GAPS.md).

"Thesis" is G. Heinrich, *A generic approach to topic models and its
application to virtual communities*, Universität Leipzig, 2012. Mixture
networks are the NoMMs of the thesis
([papers/mixture-networks](../papers/mixture-networks/mixture-networks.md)).

```
A structures ──► C fast sampling ──► (architecture-aware generation)
     │                 │
     │                 ▼
B ILDA ────────► D HDP kernel ──► D3 complex mixture networks with HDP nodes
     │
     ├──► E collapsed variational Bayes
     │
     └──► F automatic model design ◄──── G structure and LLMs (research)
```

Themes A and B can start now and run in parallel. C, D and E build on them.
F and G are research directions that use the rest.

---

## A Mixture-network structures (thesis Ch. 5 and 9)

The generator supports N1, N2 (sparse), E1, E1S, E2, E3, C1, C2, C3A, C5,
parameter filters and several sequences ([MODELS.md](MODELS.md)).

**A1 Complete the typology.** Generate all structures of thesis Fig. 5.1
with the terms of the sub-structure library (Fig. 9.2). First come all N and
E structures except regression (GAPS Q11; order in TODO.md), with SRCM on
Cora/Citeseer as the first application:

| structure | status | work |
|---|---|---|
| E1S sub-sequences | generated (LDCC, one nesting level) | recursive sub-sequences; the likelihood of a whole sub-sequence as one token; real segmented data (GAPS Q16) |
| several roots, C2B | rejected | sequences indexed by tuples (user, movie), for Bi-LDA and the hidden relational model |
| C3B (exact) | approximated by C3A | the case distinction for x = y (9.3.2) as an option next to C3A |
| N2 dense | rejected | observed weights $a_{m,x}$ instead of uniform lists |
| N5 + E4 aggregation, regression | rejected | regression library (App. C.3), an M-step interleaved with Gibbs sweeps |
| C4 switches | no script | switching edges (multi-grain LDA, Switch-LDA) |
| N3 non-Dirichlet priors | no script | N3A structured Dirichlet (conjugate) first; N3B (logistic normal) needs an M-step or auxiliary variables |
| N4 non-discrete components | no script | Gaussian components with conjugate priors (GM-LDA, Corr-LDA) |

*Done when:* every row has a script that generates a sampler. Every
sampler passes `checkState`, and its full conditional, printed by the LaTeX
renderer, matches the Fig. 9.2 term.

**A2 All model scripts from the thesis.** Write scripts for every model the
thesis gives as a network:
* Ch. 4: Fig. 4.5, 4.6;
* Ch. 5: (5.1)–(5.17), among them CTM, GM-LDA, HRM, Multi-LDA, Switch-LDA,
  DCM-LDA and the topic–tag model;
* Ch. 6: Fig. 6.6;
* Ch. 10: ETT1–3, and the retrieval functions (10.6), (10.7), (10.12),
  (10.16) as generated or library code.

*Needs:* the data for each model, or synthetic data generated from the
network itself (forward sampling from a script is a small addition to the
generator).
*Done when:* `models/` covers the thesis models and the mixture-networks
paper's catalogue lists all of them with diagrams.

**A3 Design support from Ch. 9.** The tool prints the w-term product and the
likelihood of a script before generating code (design step 5). It flags
blow-ups in dimension, such as C2 index products.

---

## B ILDA: convergence, evaluation, visualisation

`topics.simple.IldaGibbs` (knowceans-ilda 0.96) and the paper listing
`topics.paper.IldaGibbs` run, and the synthetic bars corpus exists
(`TopicRun --corpus synthetic`).

**B1 Stable convergence and evaluation runs.** Run ILDA on the bars corpus
and on NIPS with several seeds, long enough to converge. Track the number
of topics K, the perplexity, and the hyperparameters γ and α over the
iterations. Compare with LDA at the K that ILDA finds. Fix whatever these
runs expose, as was done for the 2011 meta-sampler output (Sec. 4.2 of
the revival report). Possible fixes: topic bookkeeping when topics are
removed and re-created, hyperparameter sampling, numerical stability. Fix
the same in the Python port.

*Done when:* the runs are reproducible from `eval/` with tables in
`eval/results/`. K stabilises on bars at the true number of bars, and the
NIPS perplexity is at least that of LDA.

*Status 2026-12-06:* the defects are fixed (library Antoniak sampler,
`IldaGibbs` bookkeeping, Python port). On bars, every seed recovers all 10
bars, with one or two split over two topics (K1% 10–12), at the perplexity
of LDA with the same K and hyperparameters (`eval/results/ilda-bars.md`).
On NIPS, K ran away with the 2011 estimate of β (β and K feed each other);
with β fixed, as in Teh et al. (2006) and Teh's npbayes code
(`docs/teh-npbayes.md`), K settles at 18–22 for β = 0.5 at the perplexity of
LDA with K1% topics, and for β = 0.1 K1% is 27–30 at a 15 % lower
perplexity, with K still growing slowly after 1000 iterations
(`eval/results/ilda-nips.md`). LDA with ILDA's full K is 5–8 % better than
ILDA, so the done criterion holds at K1% only. Open: that gap, β 0.1 to
convergence, and a stable way to learn β (TODO).

**B2 Visual convergence runs.** Render the topic–word matrices of the bars
corpus as images per iteration (`TopicMatrixPanel`, headless, to PNG and an
animation). Show:
* topics being *born* from the mass of γ;
* topics *dying* when they lose their last token (merged into the
  unknown-component mass);
* **split and merge moves** (Jain & Neal; Wang's HDP implementation), which
  would be added to ILDA as an optional Metropolis–Hastings step. Their
  effect on mixing is visible on bars: two bars stuck in one topic, or one
  bar spread over two.

*Done when:* the animations are in `eval/results/`, and split–merge is an
option with a measured effect on the convergence speed of K.

*Status 2026-12-06 (started):* headless animations (`topics.IldaMovie`) and
a split–merge move on the tables of the franchise, verified against long
Gibbs chains on a tiny corpus. On bars, it fragments the topics instead of
merging the split bar; the open questions are in TODO.

**B3 Alternative HDP formulations.** ILDA implements the direct-assignment
sampler of Teh et al. (2006). Implement the other formulations of that
paper and of later work, as samplers beside `IldaGibbs`, with the same
interfaces:
* the **Chinese restaurant franchise** with explicit table and dish
  assignments, and the **augmented representation** (Teh et al. 2006);
* **table indicators** instead of table counts (Chen, Du & Buntine 2011),
  which also cover the Pitman–Yor case;
* **split–merge** for the HDP (Wang & Blei 2012), shared with B2;
* a truncated or **weak-limit** version (finite Dirichlet with K_max,
  Ishwaran & James 2001; Fox et al. 2011), the bridge to finite LDA;
* the variational ones: **collapsed variational HDP** (Teh, Kurihara &
  Welling 2007) and **online variational HDP** (Wang, Paisley & Blei 2011),
  which belong to theme E.

Compare them on bars and NIPS (the B1 runs): K and K1%, perplexity, the
mixing of K (autocorrelation, effective sample size) and time per
iteration.
*Needs:* B1.
*Done when:* the comparison is in `eval/results/` and says which
formulation the HDP kernel (D1) should generate.

---

## C Scalable sampling (thesis Ch. 8)

The generator today has independent sampling (`indepSamplers`, Sec. 8.4)
and parallel sampling with synchronised topic rows or without
synchronisation (syncMode 0, 2). `fastSerial` only leaves a marker
comment.

**C1 Serial fast sampling.** Bound-based sampling (8.2.1): FastLDA-style
norms bound the remaining mass and stop the cumulative sum early. Then the
generic scalable serial sampler (8.2.2) for several dependent variables,
which the thesis found works best together with independent sampling (e.g.
PAM4). Generated from the same AST, as an alternative kernel facet.
*Done when:* the fast kernels give the same samples as the plain kernels
for a fixed seed (exact methods) and the speed-ups of Sec. 8.5 are
reproduced on NIPS.

**C2 Parallel sampling.** Approximate sampling with full state (8.3.2) and
with split state (8.3.3, syncMode 1), and the generic parallel sampler
(8.3.4). They are evaluated statistically over seeds, since they are not
deterministic.

**C3 Later: architecture-aware generation** (thesis Sec. 11.3). GPU kernels
from the same AST, after the C target (TODO, estimated at 4–6 days).

**Acceleration study (2026-12-06, [accel.md](accel.md)).** The same LDA
kernel in Java, C, Rust and Python on NIPS: tuned Java (term-major counts,
Vector API) is within 1.0–1.6× of C, Rust is as fast as C, numba matches
both; SparseLDA is 20× faster than the plain Java kernel at K = 1000.
Consequences for C: the generator should first emit term-major layouts and
sparse buckets (C1; the w-term product determines the buckets), and treat the
Vector API as an option. A C target pays off for interoperability, not for
speed. GPUs serve the batch algorithms (blocked Gibbs, CVB of theme E) via
PyTorch or JAX before generated CUDA kernels.

---

## D Non-parametric nodes: the HDP as a kernel (thesis Sec. 5.5)

**D1 The ILDA/HDP kernel.** Make the direct-assignment HDP sampler of
TN2011/1 a node type of the generator: a Dirichlet-process node with a
root distribution $\vec\tau$, table counts and the γ mass. Then the script
of LDA with an `infinite` flag on its topic edge generates ILDA. This is the
polymorphism of thesis Sec. 5.5: one network describes both the finite and
the infinite model.
*Needs:* B1, so that there is a stable reference to compare against.
*Done when:* the generated ILDA reproduces `topics.simple.IldaGibbs` bit for
bit, as the generated LDA reproduces `LdaGibbs`.

**D2 HDP in other structures.** Extend the kernel within the restrictions
of Sec. 5.5.3:
* all infinite edges lie in one HDP hierarchy;
* N1B has no direct counterpart;
* merges (C types) are not possible directly.

First targets: the topic edge of ATM, PAM and the ETT models. Consider
Pitman–Yor nodes (thesis Sec. 11.3).

**D3 Evaluate complex mixture networks with HDP nodes.** Compare the
generated non-parametric ATM, PAM and ETT models with their finite versions.
Measure perplexity, the K found, and the retrieval quality of the ETT
models.

**D4 The infinite Gaussian mixture model** (Rasmussen, NIPS 2000). First a
hand-written Gibbs sampler as the reference, as `IldaGibbs` is for ILDA:
* a Dirichlet process over the components (CRP indicators, α sampled);
* Gaussian components with Rasmussen's hierarchical priors on the means
  and precisions, and the collapsed conjugate variant
  (normal–inverse-Wishart, Neal 2000, Algorithm 3) for comparison (Görür &
  Rasmussen 2010 compare the two base distributions);
* synthetic data with a known number of clusters first, then a real data
  set.

Then write it as a mixture-network script and generate it: one DP node over
a Gaussian (N4) leaf.
*Needs:* N4 non-discrete components (A1, TODO) and the DP node (D1).
*Done when:* the generated sampler reproduces the hand-written one bit for
bit (collapsed variant) and finds the true number of clusters on the
synthetic data.

---

## E Collapsed variational Bayes

Thesis Ch. 7 derived generic variational inference for mixture networks
(the "topic field"; Heinrich & Goesele 2009). Empirically it stayed behind
Gibbs sampling in perplexity and speed, possibly because the factorisation
breaks the correlation between parameters and hidden variables. Its outlook
proposes **collapsed variational Bayes** (CVB, Teh et al. 2007) instead. Its
updates have the same structure as the Gibbs full conditionals, with counts
replaced by expected counts (CVB0: no variance correction). Unlike Gibbs
sampling, it is deterministic, so convergence can be monitored exactly.

**E0 Derivation for the basic structures.** Derive collapsed variational
updates for the mixture-network structures the way thesis Ch. 4 derives the
Gibbs full conditionals: per structure (N1, N2, C, E, ...), the
variational distribution of the hidden edges with the parameters
integrated out, its update as expected counts (CVB0) and with the
second-order correction (CVB), and the lower bound. Check against the
literature:
* Teh, Newman & Welling, *A collapsed variational Bayesian inference
  algorithm for LDA*, NIPS 2006, the original CVB;
* Asuncion, Welling, Smyth & Teh, *On smoothing and inference for topic
  models*, UAI 2009, CVB0 and its relation to Gibbs sampling and MAP;
* Sato & Nakagawa, *Rethinking collapsed variational Bayes inference for
  LDA*, ICML 2012, why CVB0 works;
* Teh, Kurihara & Welling, *Collapsed variational inference for HDP*,
  NIPS 2007, and Kurihara, Welling & Teh, *Collapsed variational Dirichlet
  process mixture models*, IJCAI 2007, for theme D;
* Sung, Ghahramani & Bang, *Latent-space variational Bayes*, TPAMI 2008,
  and Hensman, Rattray & Lawrence, *Fast variational inference in the
  conjugate exponential family*, NIPS 2012: collapsing as a general
  method;
* Foulds et al., *Stochastic collapsed variational Bayesian inference for
  LDA*, KDD 2013, for scale;
* the author's own paper on collapsed variational inference for generic
  topic models, which the author is locating.

**Can the topic field be reused?** To be checked against Ch. 7, which
the revival has not yet re-read: if the topic field holds, as mean-field VB
for LDA does, a variational distribution per token over the values of its
hidden edges, with updates that read expected log parameters, then CVB keeps the
per-token distributions but replaces the expected log parameters by expected
counts (CVB0) or by a Gaussian approximation of the counts (CVB). The
hypothesis to check: the field and its bookkeeping (expected counts per
node and group) carry over; only the update formula per node changes,
and the parameter factors of Ch. 7 drop out. E0 decides this, structure by
structure.

**E1 Modular CVB from the same AST.** The hypothesis: the CVB updates
modularise like the Gibbs full conditionals, as one factor per node and
edge that the generator assembles (the facets of the Gibbs kernel). The
full conditional facet becomes an expected-count update; the state is a
distribution per token instead of a sample, as in the topic field. Start
with LDA and PAM4, then the structures as E0 derives them.
**E2** CVB with the second-order (variance) correction, for comparison.
**E3** Compare with the generated Gibbs samplers on NIPS: perplexity,
convergence time, determinism.

*Needs:* E0 for E1–E3; the author's paper as a reference for E0.
*Done when:* E0's derivations are in `papers/` and checked against the
literature, and the generated CVB0 for LDA matches a hand-written CVB0
update for update.

---

## F Automatic model design (thesis Ch. 9 and outlook)

The design process of Ch. 9 composes a mixture network from the evidence,
the task and assumptions, and predicts its behaviour from the product of
q-terms. The thesis outlook (Sec. 11.3) went further: construct the model
automatically from high-level criteria, namely the available data, the
expected co-occurrences and the desired outputs, instead of from a
hand-written network. In 2026 this is realistic. An agent can read a data
schema and a task, write a script, generate and run the sampler, evaluate,
and iterate. The 2026 revival session did the generation and evaluation
part of this loop by hand.

**F1 Data and task to script.** A schema for steps 1–4 of the design
process:
* data modalities and their groupings, such as documents, authors, tags,
  ratings and links;
* the task as a target distribution or metric;
* assumptions as named structure choices.

An agent (or a rule base) maps it to a script using the library of Fig. 9.2
and the mixture-networks paper as its reference.
**F2 Closed loop.** script → generate → evaluate → revise, with A3's
predictions as a check before code is generated. Candidate networks are
compared on the target metric.
**F3 Benchmark.** Data sets with known generating networks (forward-sampled
from scripts) to test whether the loop recovers the structure.

Topic models may be only the structural paragon here. The same loop applies
to any model family whose inference can be generated from a structural
description. That is a possible model paradigm in which models are
generated on the fly for the data and task at hand, rather than chosen from
a fixed catalogue.

---

## G Structured modelling and LLM / transformer inference (research)

**The question:** can the structured modelling of topic models inform how
LLM and transformer inference is improved? The author looked at
constraining embedding spaces (in FESA), which appears to be a dead end.
Other angles, as hypotheses to test, not results:

* **Mixture networks for embedding and attention models** (position
  note [papers/mixnets-neural.md](../papers/mixnets-neural.md),
  2026-12-06). Keep the typology as a design space of selection patterns
  (attention, heads, experts, shared keys and values, conditioned
  embeddings) and the lessons on the dynamics of selection (rich-get-richer,
  split and merge, new components, runaway joint adaptation). Drop
  generated inference for neural models: automatic differentiation already
  does it. Decided by one experiment: a Dirichlet prior on expert usage and
  merge moves against the load-balancing loss in a small
  mixture-of-experts model.
* **Mixture levels as readable latent structure.** Probing or distilling a
  transformer layer into a small mixture network would give a
  topic-model-like, interpretable summary of what the layer separates.
* **Models generated for the task.** F, with an LLM as the designer. The
  LLM proposes the structure; the generated, exact sampler does the
  inference. Structure becomes the interface between the language model and
  the statistical model.
* **Derivation by prompting** (revival report Sec. 6.5). How far LLMs can
  re-derive and generalise the inference equations, as a measure of the
  mathematical and analogical inference they can contribute to such a loop.

*Done when:* a short position note in `papers/` keeps or drops each angle,
with a small experiment for any angle it keeps.

---

## Cross-cutting

* **Equivalence as the standard of trust.** Every new kernel is checked
  against a reference implementation bit for bit where one exists (ILDA,
  thesis code), and statistically otherwise.
* **Session logs.** Prompting sessions that shape the work are logged in
  `docs/sessions/`.
* **Publication.** The repository becomes public only after the owner's
  explicit go (GAPS Q7). Papers are converted to LaTeX once their
  experiments are settled.
