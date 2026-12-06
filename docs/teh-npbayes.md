# IldaGibbs and Teh's npbayes HDP

A comparison of `topics.simple.IldaGibbs` with the HDP mixture code of Yee
Whye Teh's npbayes package (release r21: C kernels for MATLAB in `hdpmix/`,
the bars demo in `barsdemo/`), the reference implementation of Teh, Jordan,
Beal and Blei (2006). The package was downloaded and read only; it is
released for research use with the copyright retained, and nothing from it
is in this repository. Results of the cross-check on Teh's bars demo:
[eval/results/ilda-tehbars.md](../eval/results/ilda-tehbars.md).

## The same sampler

Both are the direct-assignment sampler of Teh et al. (2006, Sec. 5.3), and
the 2026 fixes of the 2011 ILDA code (see DONE) bring it in line with
Teh's code at each point where they differed:

| step | npbayes (`hdp.c`, `randutils.c`) | IldaGibbs |
|---|---|---|
| topic of a token | class weight (n_jk + alpha beta_k) f_k(x), new class alpha beta_new f_0(x) | the same, with f_0 = 1 / V (2026 fix: the new mass was missing) |
| table counts | `randnumtable`: one Bernoulli per item of a CRP(alpha beta_k) | `randAntoniak`, the same Bernoulli draws (2026 fix: the 2011 version was biased) |
| global weights | `hdp_randbeta`: Dirichlet over the table counts and gamma, once per sweep | `updateTau`: the same, once per sweep |
| new class | `hdp_addclass`: the new mass is split by Gamma(1) / Gamma(gamma), i.e. Beta(1, gamma) | Beta(1, gamma) stick-breaking of `tauNew` (2026 fix) |
| new-class mass | kept apart, `beta[numclass]` | kept apart, `tauNew` (2026 fix: it was mixed with the topic weights) |
| base measure | `hh`, a symmetric Dirichlet, fixed | beta fixed by default (2026 fix, see below); the 2011 MAP estimate is an option |
| concentrations | `randconparam`: Teh's auxiliary variables (Teh et al. 2006, App. A), for every level | alpha: the same; gamma: Escobar and West (1995), which is the one-group case of the same update |

## Differences

- **Empty classes.** npbayes deletes empty classes after the sweep, once the
  table counts and weights are sampled; IldaGibbs deletes a topic as soon as
  its last token leaves and returns its weight to the new-topic mass. Both
  are valid; the order of the random draws differs, so the chains do too.
- **Start.** The bars demo starts with 15 classes and assigns the data at
  random; IldaGibbs starts with none (K0 = 0) and grows topics from the
  first sweep. On the bars both end with the 10 bars.
- **Evaluation.** npbayes reports held-out likelihood with the harmonic mean
  estimator over posterior samples (Kass and Raftery 1995); the runners here
  report held-out perplexity after folding in the test documents (query
  sampling with the topics fixed), as LDA does, so ILDA and LDA can be
  compared directly.
- **Hierarchy.** npbayes builds any tree of DPs (`hdp_adddp`, `ppindex`) with
  shared concentration parameters (`cpindex`), frozen or held-out DPs and
  multiple levels; IldaGibbs has the two levels of topic modelling (corpus,
  document). A tree of DPs is what ROAD D needs for nested or grouped
  corpora; npbayes shows the bookkeeping is small (a parent index per DP and
  the table counts passed up the tree).

## The base measure

Teh et al. (2006) fix the base measure: a symmetric Dirichlet with 0.5 for
the document models (Sec. 6.1), 1 / 5 per pixel in the bars demo. The 2011
ILDA code estimated beta by its MAP fixed point under a Gamma(0.1, 0.1)
prior on every iteration. On the bars this is harmless (beta settles at
about 0.05, and K1% is still 10), but on NIPS the estimate and K feed each
other: a new topic's weight alpha tau_new / V does not depend on beta, while
an existing topic's weight for a term it has not seen falls with beta; a
falling beta thus opens topics, smaller topics lower the estimate further,
and the prior's shape below 1 pulls beta toward 0. On NIPS, K reached 1018
with beta 0.006 after 485 iterations. Beta is therefore fixed by default
(`IldaGibbs.setFixedBeta`, `IldaRuns --estimate-beta` for the 2011
behaviour), as in Teh's code; alpha and gamma are still sampled.

## Priors

| setting | gamma | alpha (document level) | base |
|---|---|---|---|
| Teh et al. 2006, document modelling | Gamma(1, 0.1) | Gamma(1, 1) | Dirichlet 0.5, fixed |
| Teh et al. 2006, NIPS multi-corpus | Gamma(5, 0.1) | Gamma(0.1, 0.1) | Dirichlet 0.5, fixed |
| npbayes bars demo | Gamma(1, 1) | Gamma(1, 1) | 1 / 5 per pixel, fixed |
| ILDA 2011 | Gamma(5, 0.1) | Gamma(5, 0.1) | Gamma(0.1, 0.1) MAP estimate |
| IldaGibbs 2026 default | as 2011 | as 2011 | fixed at the initial beta |

`IldaRuns` sets them with `--alpha-prior=shape,rate`, `--gamma-prior=` and
`--beta-prior=` (the last only with `--estimate-beta`).

## References

- Y. W. Teh, M. I. Jordan, M. J. Beal, D. M. Blei. Hierarchical Dirichlet
  processes. JASA 101(476), 2006.
- Y. W. Teh. npbayes, nonparametric Bayes package, release r21 (MATLAB and C).
- M. D. Escobar, M. West. Bayesian density estimation and inference using
  mixtures. JASA 90(430), 1995.
- R. E. Kass, A. E. Raftery. Bayes factors. JASA 90(430), 1995.
