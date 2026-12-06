# eval/

Evaluation of the re-created Gibbs meta-sampler.

```sh
eval/run.sh [iterations]      # all of the below; results in eval/results/
./gradlew eval                # equivalence table only (300 documents, 10 iterations)
./gradlew eval -PevalArgs="500 10 4711"
```

## 1 Equivalence with the 2011 samplers: [results/equivalence.md](results/equivalence.md)

`org.knowceans.mixnet.eval.Compare` takes each published 2011 sampler and:

1. generates its model script (`models/*.mxn`) with the same options;
2. compiles the result in memory;
3. constructs both samplers with the same arguments and seed;
4. runs `init`, `run`, `initq`, `runq` and `ppx` on the same NIPS subset;
5. compares every integer state array the two classes share (hidden edges and
   count statistics), and the query perplexity, bit for bit.

Results with 500 training and 55 test documents, 10 iterations, seed 4711:
all six cases are **identical**, LDA against the hand-written `LdaGibbs` and
PAM5, PAM5i, HPAM1, HPAM2 and HPAM2i against the 2011 samplers
([results/equivalence.md](results/equivalence.md)).

**Defects found in the 2011 samplers.** They are fixed in a commit after the
verbatim import, each marked `2026 fix` (GAPS Q3):

1. `run()` loops over a local `iter` that shadows the field, so `estAlpha()`
   always returned before its burn-in, and the hyperparameters were never
   estimated (all 10 samplers).
2. The k→j maps of grouped hyperparameters in `estAlpha()` were sized by the
   query documents `Mq` instead of `M`. This was latent until 1 was fixed.
3. `estAlpha()` did not update the hyperparameter sums. This was also latent.
4. The HPAM1 constructor computed `gammasum = L * gamma` before it assigned
   the constant `L = 3`, so `gammasum` was 0. Before the fix, HPAM1 differed
   from its regeneration; with the fix, the two are identical.

The defects show that the published 2011 code is not the final code of the
thesis experiments, which reported estimated hyperparameters. The owner's
backups of that code are to be compared with the fixed samplers once they
are at hand (TODO).

Runs stay below the hyperparameter burn-in (15 iterations), because the
2011 estimator (damped, `DirichletEstimation`) differs from the regenerated
one (`DirichletMap`). The regenerated samplers can damp like 2011 with
`hyperDamping = 0.5`.

The parallel 2011 variants (`p`, `ip`) are not deterministic and are not
compared. Their generated counterparts are compiled and checked with
`checkState` in `GeneratorTest`.

The `ms` column records single runs and depends on when the JIT compiles the
large kernel methods. In repeated runs, the generated and the 2011 kernels
have the same speed.

## 2 Training runs: [results/models.md](results/models.md)

`org.knowceans.mixnet.eval.ModelRuns` (`./gradlew evalModels`) sets up every
generated sampler with its factory `create`, using the parameters of its
script. The data is all of NIPS with a 90/10 split by documents and seed
4711. Each sampler trains for 100 iterations, estimating hyperparameters
after 15. The table reports the held-out perplexity after 20 query
iterations, before and after training. PAM5, with 20 × 20 × 20 joint values
per token, runs on 300 documents only
([results/models-pam5.md](results/models-pam5.md)).

The author models (ATM, ETT1–3) have no document-level state. Their query
perplexity depends only on the trained topics of the test documents'
authors, many of whom have no training document under a document split
(GAPS Q10).

## 3 Sub-sequences: [results/ldcc-synthetic.md](results/ldcc-synthetic.md)

`org.knowceans.mixnet.eval.SubSequenceRuns` (`./gradlew evalSubSequences`)
generates LDCC (`models/ldcc.mxn`) and LDA with the same number of word
topics (K = 10) in memory and trains both on the synthetic segmented corpus
`data/synthetic/ldcc` (drawn from LDCC by `data/synthetic/ldcc.py`), for
five seeds and 200 iterations. It reports the held-out perplexity of both
and the purity of LDCC's segment topics against the true ones.

LDCC recovers the segment topics (mean purity 0.992) and reaches a
perplexity of 27.0 against 49.9 for LDA, which ignores the segments. One
LDCC iteration costs about 4 LDA iterations here, because the
sub-sequence factor (6.6) takes logarithms over every segment for every
segment topic (TODO).

Seeds are odd and spaced by 2: `CokusRandom` seeds with `seed | 1`, so seeds
2k and 2k + 1 give identical runs (GAPS A18).

NIPS has no paragraphs (GAPS Q16). With `evalArgs="100 1 data/nips/nips 20
10"`, it is cut into segments of 50 shuffled words, which carry no segment
structure; this run measures the cost on a real corpus only
([results/ldcc-nips.md](results/ldcc-nips.md), one seed): LDCC with K = 20,
L = 10 reaches 2036 against 2052 for LDA with K = 20, at 2.0 against 0.35
seconds per iteration. The small gain is plausibly the segment-level
smoothing of the word-topic distributions, not segment structure.
