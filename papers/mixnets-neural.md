# Mixture networks and neural embedding and attention models: a position note

ROAD G asks whether the structured modelling of topic models can inform
transformer models. This note settles that question for embedding and
attention models. It deals with the system of mixture networks, not with
their Dirichlet count models. That system has four parts:

1. a vocabulary of component selections;
2. rules for composing them;
3. a design method that gives each level a meaning;
4. a generator that derives inference from the structure.

The question is what each part offers when the models are continuous and
trained by gradient descent. Nothing here proposes constraining neural
embeddings to simplices or to count data.

Verdict: keep the typology as a design space (1), and keep the lessons
on the dynamics of selection (2). Drop the generator for neural models
(3). Treat specific embeddings as an application of the design method (4).
These verdicts are hypotheses until the experiment in Sec. 5 has run.

## 1 The typology as a design space (keep)

Attention over positions, parallel heads, mixture-of-experts gates,
keys and values shared across heads (multi-query and grouped-query
attention), cross-attention, retrieval and embeddings conditioned on an
author, domain or time all select, weight or share components given a
context. The typology names these patterns as combined, interleaved,
switched and shared selections with one or several parents
([mixture-networks.md](mixture-networks/mixture-networks.md), Sec. 3.3).

Today each pattern comes from a separate paper. A grammar over the patterns
makes them a design space that can be enumerated, where every variant
carries a stated meaning, for example "this level selects the expert given
the domain". Neural architecture search also explores a space of
variants, but its variants carry no meaning. The value is in design and
explanation: variants become easier to find, compare and explain. Speed
is not the point.

## 2 The dynamics of selection (keep)

Discrete mixtures have failure modes that are well understood. Several of
them appeared in this repository's own runs. Each has a neural
counterpart, though not an identical one:

| mixture models | attention and experts | what carries over |
|---|---|---|
| rich-get-richer in the Chinese restaurant process; topics die | router collapse; dead experts or heads | Dirichlet smoothing explains why load-balancing losses work and how strong they should be; a prior on usage instead of a tuned loss weight |
| a sampler that moves one token at a time does not merge a bar split over two topics (`eval/results/ilda-bars.md`) | duplicate heads or experts that gradient steps do not merge | split and merge as explicit operations on experts and heads, as in upcycling or pruning, decided by an acceptance criterion rather than a heuristic |
| the HDP keeps mass for a new topic | capacity added during training | a principled rule for when to create an expert |
| β and K fed each other until K ran away (`eval/results/ilda-nips.md`) | a temperature or regulariser adapted together with the number of active components | settings adapted jointly can run away; fix one, or give it a safe prior |

## 3 Generated inference (drop for neural models)

For topic models, the hard part was deriving the sampler from the
structure, and the generator automates it. For neural models, automatic
differentiation already derives the gradients of any composition, so the
generator has no advantage there. It remains the right tool for discrete
models, and it is ROAD F's route: an LLM proposes a structure, and a
generated, exact sampler does the inference.

## 4 Specific embeddings (moderate)

The design method carries over to embeddings of heterogeneous entities in
one space. In the expert–tag–topic example, it fixes what each level means
and how the levels interact (mixture-networks.md, Sec. 5). Documents,
authors, tags and venues can be embedded the same way, and each part of
the architecture then has a stated reason. Heterogeneous graph neural
networks and knowledge-graph embeddings already cover this ground, so the
gain is a design discipline rather than a new capability.

## 5 The experiment that decides

The experiment uses a small open mixture-of-experts language model, or a
small one trained here. It compares three setups at the same budget:

1. the standard load-balancing loss;
2. a Dirichlet prior on expert usage in place of that loss;
3. the prior together with merge moves for duplicate experts, where a
   merge is accepted if the held-out loss does not rise.

It measures dead and duplicate experts (the cosine similarity of their
weights and the overlap of their routing), the entropy of expert usage, and
perplexity. If neither change has an effect, the dynamics angle (Sec. 2)
is weak, and only the typology as vocabulary (Sec. 1) remains.

## Related work

- R. A. Jacobs, M. I. Jordan, S. J. Nowlan, G. E. Hinton. Adaptive mixtures
  of local experts. Neural Computation 3(1), 1991.
- N. Shazeer et al. Outrageously large neural networks: the sparsely-gated
  mixture-of-experts layer. ICLR 2017.
- W. Fedus, B. Zoph, N. Shazeer. Switch Transformers. JMLR 23, 2022
  (the load-balancing loss).
- H. Ramsauer et al. Hopfield networks is all you need. ICLR 2021
  (attention as an update of an associative memory).
- C. E. Rasmussen, Z. Ghahramani. Infinite mixtures of Gaussian process
  experts. NIPS 2001 (a nonparametric number of experts).
- Y. W. Teh, M. I. Jordan, M. J. Beal, D. M. Blei. Hierarchical Dirichlet
  processes. JASA 101(476), 2006.
