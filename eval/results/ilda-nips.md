# ILDA on NIPS

`IldaRuns` (`./gradlew evalIlda`) on all of NIPS (1741 documents, V =
13,649) with a 90/10 split by documents, 1000 iterations from K0 = 0, three
seeds, β fixed (the 2026 default; see [docs/teh-npbayes.md](../../docs/teh-npbayes.md)),
α and γ sampled under the 2011 hyperpriors (both Gamma(5, 0.1)). LDA
(`LdaGibbs`) runs on the same split with ILDA's K1% (topics with at least
1 % of the tokens), α / K and β, as for the bars; a second LDA reference
uses ILDA's full K. Perplexity is held out after 20 query iterations.

```sh
for b in 0.5 0.1; do for s in 1 3 5; do
  ./gradlew -q evalIlda -PevalArgs="1000 1 data/nips/nips 0 $s 0 10 --beta=$b"
done; done
```

## Summary

| β | K | K1% | ILDA ppx | LDA ppx at K1% | LDA ppx at K | α | γ | ILDA s / it |
|---|---|---|---|---|---|---|---|---|
| 0.5 | 20.0 | 11.7 | 2096.95 | 2107.00 | 1983.33 | 1.03 | 3.18 | 0.28 |
| 0.1 | 94.3 | 28.7 | 1788.55 | 1875.13 | 1651.74 | 2.36 | 13.09 | 0.65 |

With β = 0.5, the value of Teh et al. (2006) for text, K settles at 18–22
(11–12 above 1 %), and ILDA's perplexity equals that of LDA with that
number of large topics. β = 0.5 smooths each topic with half a count per term
over 13,649 terms, so the topics are broad. With β = 0.1, the topics are
narrower: K1% is 27–30 and the perplexity about 15 % lower, below LDA at
K1% (but not at K, below). K itself is still growing at iteration 1000 (94–95, about 10 more per
200 iterations, down from 20–30 per 200 at iterations 200–600), with the
added topics small; the chain has not converged in K, but K1%, α, γ and the
perplexity have levelled off.

**LDA at ILDA's full K is better.** With all K topics (α = ILDA's α / K,
the same β), LDA reaches 1983 for β = 0.5 and 1652 for β = 0.1, 5 % and 8 %
below ILDA. ILDA beats LDA only at K1%. Teh et al. (2006, Fig. 3) report
the HDP at the perplexity of the best LDA, so this is a gap to explain, not
an expected result. Candidates: ILDA puts most tokens into K1% topics and
leaves the rest small (γ about 3 and 13), while symmetric LDA spreads the
tokens over all K, so the models differ even at the same K; the query
sampler folds in with the prior α τ_k, which is narrow for the small
topics; and for β = 0.1 the chain is not converged in K (TODO, B1).

LDA at ILDA's K (`LdaGibbs` on the same split, the seed's generator,
1000 iterations, 20 query iterations; a scratch driver, not in the
repository):

| β | seed | K | α (total) | LDA ppx | LDA s / it |
|---|---|---|---|---|---|
| 0.5 | 1 | 22 | 1.06 | 1928.72 | 0.299 |
| 0.5 | 3 | 20 | 1.00 | 2005.98 | 0.295 |
| 0.5 | 5 | 18 | 1.03 | 2015.30 | 0.279 |
| 0.1 | 1 | 94 | 2.36 | 1622.57 | 0.744 |
| 0.1 | 3 | 94 | 2.36 | 1671.37 | 0.730 |
| 0.1 | 5 | 95 | 2.37 | 1661.28 | 0.748 |

## The 2011 setting: K runs away

With β estimated by the 2011 MAP fixed point under a Gamma(0.1, 0.1)
prior (seed 1, otherwise the same; the same chain before and after the
array version of `IldaGibbs`):

| iteration | K | K1% | α | β | γ | ppx |
|---|---|---|---|---|---|---|
| 50 | 20 | 6 | 2.30 | 0.0860 | 2.6 | |
| 100 | 35 | 6 | 1.83 | 0.0681 | 4.6 | |
| 200 | 89 | 13 | 2.04 | 0.0343 | 14.2 | 1958.8 |
| 300 | 227 | 20 | 3.28 | 0.0174 | 30.4 | |
| 400 | 542 | 20 | 4.65 | 0.0092 | 86.9 | 1572.8 |
| 450 | 817 | 17 | 5.04 | 0.0070 | 139.6 | |
| 485 | 1018 | | | 0.0059 | 180 | |

β and K feed each other (docs/teh-npbayes.md): K grows geometrically, K1%
does not, and the time per iteration grows with K. The perplexity falls,
because a smaller β fits the training documents' rare terms with many small
topics; it is not the model of the 2011 report. The original jobs were
stopped after about 4 hours with 1250–1660 topic ids.

## Screening of the priors (300 iterations, seed 1)

| setting | K | K1% | ILDA ppx | LDA ppx at K1% |
|---|---|---|---|---|
| β 0.5 fixed, 2011 priors of α and γ | 19 | 8 | 2178 | 2173 |
| β 0.5 fixed, α ~ Gamma(1, 1), γ ~ Gamma(1, 0.1) (Teh et al., document modelling) | 13 | 8 | 2183 | 2170 |
| β 0.1 fixed, 2011 priors | 61 | 17 | 1963 | 1953 |

The priors of α and γ change K by a few topics; β decides the scale.

## Runs

seed 1: 200: 22 / 8 / 2221.18; 400: 21 / 9 / 2151.79; 600: 20 / 9 / 2116.61; 800: 21 / 12 / 2057.20; 1000: 22 / 12 / 2042.79
| seed | K | K1% | ILDA ppx | LDA ppx | alpha | beta | gamma | T | ILDA s / it | LDA s / it |
|---|---|---|---|---|---|---|---|---|---|---|
| 1 | 22 | 12 | 2042.86 | 2059.46 | 1.06 | 0.500 | 3.15 | 12584 | 0.298 | 0.216 |

seed 3: 200: 17 / 9 / 2257.01; 400: 21 / 10 / 2194.72; 600: 21 / 10 / 2153.83; 800: 20 / 11 / 2138.88; 1000: 20 / 11 / 2119.01
| seed | K | K1% | ILDA ppx | LDA ppx | alpha | beta | gamma | T | ILDA s / it | LDA s / it |
|---|---|---|---|---|---|---|---|---|---|---|
| 3 | 20 | 11 | 2118.59 | 2147.81 | 1.00 | 0.500 | 2.82 | 12419 | 0.276 | 0.217 |

seed 5: 200: 18 / 9 / 2235.93; 400: 16 / 9 / 2232.21; 600: 18 / 9 / 2213.30; 800: 18 / 10 / 2182.07; 1000: 18 / 12 / 2129.34
| seed | K | K1% | ILDA ppx | LDA ppx | alpha | beta | gamma | T | ILDA s / it | LDA s / it |
|---|---|---|---|---|---|---|---|---|---|---|
| 5 | 18 | 12 | 2129.40 | 2113.73 | 1.03 | 0.500 | 3.58 | 12355 | 0.274 | 0.223 |

seed 1: 200: 38 / 13 / 2078.51; 400: 68 / 22 / 1873.79; 600: 75 / 27 / 1805.58; 800: 87 / 29 / 1776.03; 1000: 94 / 27 / 1746.98
| seed | K | K1% | ILDA ppx | LDA ppx | alpha | beta | gamma | T | ILDA s / it | LDA s / it |
|---|---|---|---|---|---|---|---|---|---|---|
| 1 | 94 | 27 | 1745.98 | 1857.55 | 2.36 | 0.100 | 12.69 | 23749 | 0.763 | 0.211 |

seed 3: 200: 26 / 13 / 2112.85; 400: 47 / 19 / 1979.24; 600: 68 / 23 / 1902.58; 800: 86 / 27 / 1855.67; 1000: 94 / 29 / 1816.38
| seed | K | K1% | ILDA ppx | LDA ppx | alpha | beta | gamma | T | ILDA s / it | LDA s / it |
|---|---|---|---|---|---|---|---|---|---|---|
| 3 | 94 | 29 | 1815.34 | 1893.25 | 2.36 | 0.100 | 11.90 | 24068 | 0.590 | 0.228 |

seed 5: 200: 29 / 14 / 2060.87; 400: 50 / 20 / 1973.67; 600: 71 / 22 / 1872.78; 800: 82 / 25 / 1819.02; 1000: 95 / 30 / 1804.21
| seed | K | K1% | ILDA ppx | LDA ppx | alpha | beta | gamma | T | ILDA s / it | LDA s / it |
|---|---|---|---|---|---|---|---|---|---|---|
| 5 | 95 | 30 | 1804.34 | 1874.60 | 2.37 | 0.100 | 14.68 | 24218 | 0.612 | 0.230 |

