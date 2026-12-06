# ILDA split–merge (ROAD B2, first results)

`IldaGibbs.splitMerge` proposes splits and merges of topics on the tables of
the Chinese restaurant franchise, with the root weights τ integrated out
(Javadoc of `splitMerge()`): the tokens of the topics involved are seated
by a CRP(α τ_k) per document, whole tables are allocated sequentially from
two anchor tables (Dahl 2005), and the move is accepted by
Metropolis–Hastings.

## Correctness

On a tiny bars corpus (4 bars, V = 4, 30 documents of 15 words) with fixed
α = 1, β = 0.5, γ = 1, the posterior of the number of topics K must be the
same with and without the move:

| chain | iterations | mean K |
|---|---|---|
| Gibbs, seeds 1, 3 | 10^5 | 6.649, 6.592 |
| Gibbs, seeds 5, 7 | 4 · 10^5 | 6.499, 6.536 |
| Gibbs + split–merge (5 / iteration), seeds 5, 7 | 2 · 10^5 | 6.559, 6.560 |

The split–merge chains agree with each other far more closely than the
Gibbs chains, and about 78 000 splits and as many merges were accepted
in each. `IldaTest.splitMergeKeepsThePosteriorOfK` checks this.

## Bars (10 bars, 1000 × 200, hyperparameters sampled)

Five seeds, 500 iterations, 20 proposals per iteration
([ilda-bars-splitmerge.md](ilda-bars-splitmerge.md)) against Gibbs alone
([ilda-bars.md](ilda-bars.md)):

| | K | K1% | bars recovered | ILDA ppx | LDA ppx | γ | s / iteration |
|---|---|---|---|---|---|---|---|
| Gibbs | 20.4 | 11.0 | 10.0 | 20.63 | 20.68 | 1.6–4.7 | 0.04–0.07 |
| Gibbs + split–merge | 43.6 | 21.6 | 10.0 | 20.65 | 20.68 | 4.7–6.0 | 0.11 |

About 20 splits are accepted per run, nearly all in the first iterations,
when topics are mixtures of bars; merges are accepted 0–1 times in about
9500 proposals. The topics fragment: twice as many topics hold 1 % of the
tokens, at the same held-out perplexity. The split bar of the Gibbs runs
is not merged: the duplicate topic has also taken up tokens of another
bar, and the likelihood rejects the merge.

The animations show this: [Gibbs](ilda-bars-gibbs.gif),
[Gibbs + split–merge](ilda-bars-splitmerge.gif) (seed 1, 300 iterations,
`./gradlew ildaMovie -PevalArgs="300 10 0 1"` and `"300 10 20 1"`; green:
born in the sweep, orange: born by a split).

## What the move taught

* **Token-level proposals cannot merge duplicates.** In the direct
  assignment, the two copies of a bar divide the documents between them
  (the document weights reinforce whichever copy a document uses). A merge
  must be reversible by a split that reproduces this division token by
  token, which is improbable. Moving whole tables solves this, and the
  root factor Γ(m₀)Γ(m₁)/Γ(m₀ + m₁) balances the cost of allocating
  exchangeable tables at random.
* **A random launch state cannot reach lopsided splits.** Restricted Gibbs
  from a random half-and-half allocation reproduces a split of one table
  against 107 with probability about 2^-107. Sequential allocation from the
  two anchors behaves like a Pólya urn and reaches all split sizes.
* **On bars, the move reveals a broad posterior rather than fixing K.**
  The hypothesis (TODO): the posterior of K under the 2011 hyperpriors
  (α, γ ~ Gamma(5, 0.1), mean 50) favours many topics, and Gibbs alone
  looks cleaner because it mixes poorly in K. Next: weaker hyperpriors and
  fixed hyperparameters over seeds, merge proposals aimed at similar
  topics, and a merge followed by restricted Gibbs over the absorbed tokens.
