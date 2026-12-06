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

| generated from | reference | result |
|---|---|---|
| `lda.mxn` | `topics.simple.LdaGibbs` (hand-written) | identical |
| `pam.mxn` | `cgen2011.Pam5GibbsSampler` | identical |
| `pam.mxn`, indepSamplers | `cgen2011.Pam5iGibbsSampler` | identical |
| `hpam.mxn` | `cgen2011.Hpam1GibbsSampler` | different: 2011 defect, see below |
| `hpam.mxn` | `cgen2011.Hpam1GibbsSampler` with `gammasum` corrected | identical |
| `hpam2.mxn` | `cgen2011.Hpam2GibbsSampler` | identical |
| `hpam2.mxn`, indepSamplers | `cgen2011.Hpam2iGibbsSampler` | identical |

**The 2011 HPAM1 defect.** The constructor computes `gammasum = L * gamma`
before it assigns the constant `L = 3`, so `gammasum` is 0. The regenerated
sampler declares `L` as a `final` constant and is correct. Once `gammasum` is
set to `3 * gamma` on the 2011 object, the two are identical.

Runs stay below the hyperparameter burn-in (15 iterations). The 2011
samplers never estimated hyperparameters: `run()` loops over a local `iter`
that shadows the field, so `estAlpha()` always returns early. The
regenerated samplers increment the field, so estimation starts after the
burn-in.

The parallel 2011 variants (`p`, `ip`) are not deterministic and are not
compared. Their generated counterparts are compiled and checked with
`checkState` in `GeneratorTest`.

The `ms` column records single runs and depends on when the JIT compiles the
large kernel methods. In repeated runs, the generated and the 2011 kernels
have the same speed.

## 2 Training runs: [results/](results/)

Generated samplers run from their own `main` on all of NIPS, with a 90/10
split by documents, seed 4711, hyperparameter estimation after 15
iterations, and a final `checkState`:

| sampler | setting | perplexity before → after | time | estimated hyperparameters | checkState |
|---|---|---|---|---|---|
| [LDA](results/LdaGibbsSampler.txt) | K = 20, 100 iterations | 2991 → 2042 | 58 s | α = 0.119, β = 0.059 | true |
| [PAM4](results/Pam4GibbsSampler.txt) | X = Y = 10, 100 iterations | 3005 → 2228 | 7 min | α₀ = 0.416, αˣ₀₀ = 0.020, β = 0.095 | true |

PAM4 samples super- and sub-topic jointly over X·Y = 100 values per token,
which is why it is about 7 times slower than LDA.
