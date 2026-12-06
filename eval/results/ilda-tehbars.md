# ILDA on Teh's bars demo

Cross-check of `IldaGibbs` against the HDP of Teh, Jordan, Beal and Blei
(2006) as implemented in Teh's npbayes package (release r21, C/MATLAB). The
package was read, not copied; the comparison of the sampler is in
[docs/teh-npbayes.md](../../docs/teh-npbayes.md).

The corpus follows the package's bars demo (`testbars`/`genbars`): 10 bars
(rows and columns) on a 5 x 5 image, noise 0.01 per pixel, 1-3 distinct bars
per document mixed equally, 50 words per document, 50 documents
(`VisCorpus.generateTehBarsCorpus`). Teh's demo fixes the base measure to a
symmetric Dirichlet with 1/5 per pixel, i.e. beta = 0.2, and puts Gamma(1, 1)
priors on both concentrations; it starts with 15 classes, we start with none.

```sh
java -cp $CP org.knowceans.topics.IldaRuns 1000 5 tehbars 0 1 0 1000 --beta=0.2 --alpha-prior=1,1 --gamma-prior=1,1
java -cp $CP org.knowceans.topics.IldaRuns 1000 5 tehbars 0 1 0 1000 --estimate-beta
java -cp $CP org.knowceans.topics.IldaRuns 1000 5 tehbars 500 1 0 1000 --beta=0.2 --alpha-prior=1,1 --gamma-prior=1,1
```

All three settings find the 10 bars: with Teh's settings in every seed, with
the 2011 settings (beta estimated, it settles at about 0.05) in 49 of 50
bars. K1% is 10 in every run on 50 documents. On 500 documents the bars are
still all found, but K1% rises to 12-15: with ten times the data the
sampler keeps a few mixtures of frequent bar pairs as topics of their own,
which the Dirichlet process allows when the corpus supports them.

## Teh's settings, 50 documents

ILDA (K0 = 0, alpha = 1.0, beta = 0.2, gamma = 1.5, beta fixed, alpha and gamma sampled, alpha ~ Gamma(1.0, 1.0), gamma ~ Gamma(1.0, 1.0)) on Teh's bars demo (50 x 50, 1-3 bars per document, noise 0.01, corpus seed 4711) (90/10 split), 1000 iterations, 20 query iterations; LDA with K = ILDA's K1%, alpha = ILDA's alpha / K and ILDA's beta (fixed)
| seed | K | K1% | bars | ILDA ppx | LDA ppx | alpha | beta | gamma | T | ILDA s / it | LDA s / it |
|---|---|---|---|---|---|---|---|---|---|---|---|
| 1 | 11 | 10 | 10 | 7.62 | 7.62 | 0.32 | 0.200 | 1.79 | 112 | 0.001 | 0.000 |
| 3 | 12 | 10 | 10 | 9.11 | 9.16 | 0.32 | 0.200 | 3.12 | 102 | 0.000 | 0.000 |
| 5 | 10 | 10 | 10 | 8.03 | 7.78 | 0.22 | 0.200 | 3.20 | 102 | 0.000 | 0.000 |
| 7 | 10 | 10 | 10 | 8.33 | 8.33 | 0.26 | 0.200 | 1.89 | 101 | 0.000 | 0.000 |
| 9 | 10 | 10 | 10 | 8.01 | 7.97 | 0.37 | 0.200 | 2.72 | 104 | 0.000 | 0.000 |
| mean | 10.6 | 10.0 | 10.0 | 8.22 | 8.17 | | | | | | |

## 2011 settings (beta estimated), 50 documents

ILDA (K0 = 0, alpha = 1.0, beta = 0.1, gamma = 1.5, all sampled, beta by the 2011 MAP estimate, 2011 hyperpriors of alpha and gamma) on Teh's bars demo (50 x 50, 1-3 bars per document, noise 0.01, corpus seed 4711) (90/10 split), 1000 iterations, 20 query iterations; LDA with K = ILDA's K1%, alpha = ILDA's alpha / K and ILDA's beta (fixed)
| seed | K | K1% | bars | ILDA ppx | LDA ppx | alpha | beta | gamma | T | ILDA s / it | LDA s / it |
|---|---|---|---|---|---|---|---|---|---|---|---|
| 1 | 10 | 10 | 10 | 7.48 | 7.43 | 0.39 | 0.051 | 2.02 | 103 | 0.001 | 0.000 |
| 3 | 10 | 10 | 10 | 9.08 | 8.98 | 0.36 | 0.050 | 5.24 | 102 | 0.000 | 0.000 |
| 5 | 11 | 10 | 9 | 8.01 | 7.43 | 0.36 | 0.041 | 3.49 | 113 | 0.000 | 0.000 |
| 7 | 11 | 10 | 10 | 8.26 | 8.29 | 0.43 | 0.047 | 9.29 | 105 | 0.000 | 0.000 |
| 9 | 11 | 10 | 10 | 7.95 | 7.92 | 0.32 | 0.050 | 4.21 | 105 | 0.000 | 0.000 |
| mean | 10.6 | 10.0 | 9.8 | 8.16 | 8.01 | | | | | | |

## Teh's settings, 500 documents

ILDA (K0 = 0, alpha = 1.0, beta = 0.2, gamma = 1.5, beta fixed, alpha and gamma sampled, alpha ~ Gamma(1.0, 1.0), gamma ~ Gamma(1.0, 1.0)) on Teh's bars demo (500 x 50, 1-3 bars per document, noise 0.01, corpus seed 4711) (90/10 split), 1000 iterations, 20 query iterations; LDA with K = ILDA's K1%, alpha = ILDA's alpha / K and ILDA's beta (fixed)
| seed | K | K1% | bars | ILDA ppx | LDA ppx | alpha | beta | gamma | T | ILDA s / it | LDA s / it |
|---|---|---|---|---|---|---|---|---|---|---|---|
| 1 | 15 | 15 | 10 | 8.33 | 8.31 | 0.37 | 0.200 | 2.83 | 1120 | 0.003 | 0.001 |
| 3 | 16 | 13 | 10 | 8.21 | 8.43 | 0.34 | 0.200 | 2.45 | 1093 | 0.003 | 0.001 |
| 5 | 13 | 12 | 10 | 7.61 | 8.83 | 0.41 | 0.200 | 1.36 | 1150 | 0.002 | 0.001 |
| 7 | 14 | 12 | 10 | 7.49 | 7.47 | 0.39 | 0.200 | 1.18 | 1137 | 0.002 | 0.001 |
| 9 | 13 | 12 | 10 | 8.19 | 8.26 | 0.35 | 0.200 | 1.84 | 1104 | 0.003 | 0.001 |
| mean | 14.2 | 12.8 | 10.0 | 7.97 | 8.26 | | | | | | |
