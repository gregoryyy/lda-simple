# LDA kernels on NIPS: seconds per iteration

Collapsed Gibbs sampling for LDA on NIPS (1741 documents, 2,301,375 tokens, V = 13,649), alpha = 50 / K, beta = 0.01; one core of a 4-core Xeon at 2.1 GHz (AVX-512) while three ILDA jobs ran on the others. Median seconds per iteration after the first two (12 iterations at K = 100, 8 at K = 1000; SparseLDA 60). log p(w | z) per token at the end: variants with the same generator run the same chain (Java base, flat, vector: CokusRandom; C and Rust: xoshiro256+). Kernels in `bench/accel/`, discussion in [docs/accel.md](../../docs/accel.md). Produced by `bench/accel` on 2026-12-06.

| kernel | K = 100: s / it | log p(w\|z) / token | K = 1000: s / it | log p(w\|z) / token |
|---|---|---|---|---|
| Java `LdaGibbs` | 0.797 | -8.6168 | 11.317 | -32.4734 |
| Java `IldaGibbs`, K fixed, boxed lists | 1.851 | -7.5079 | 36.589 | -31.8053 |
| Java flat, term-major | 0.397 | -8.6168 | 4.590 | -32.4734 |
| Java Vector API | 0.347 | -8.6168 | 2.083 | -32.4734 |
| Java SparseLDA (60 iterations) | 0.232 | -7.9218 | 0.553 | -31.5845 |
| C flat | 0.445 | -8.6154 | 5.006 | -32.4744 |
| C two-pass | 0.406 | -8.6154 | 4.719 | -32.4744 |
| C two-pass float | 0.340 | -8.6098 | 3.576 | -32.4705 |
| C two-pass, -ffast-math | 0.270 | -8.6154 | 2.528 | -32.4744 |
| C two-pass float, -ffast-math | 0.221 | -8.6131 | 2.024 | -32.4639 |
| Rust flat | 0.445 | -8.6154 | 4.085 | -32.4744 |
| Rust 8 lanes | 0.433 | -8.6154 | 3.689 | -32.4744 |
| Rust 16 lanes float | 0.558 | -8.6060 | 3.847 | -32.4720 |
| Python numba | 0.264 | -8.5988 | 1.688 | -32.4694 |
| Python pure (20 documents) | 0.422 (corpus: 33.6) | | | |
| Python NumPy per token (20 documents) | 0.271 (corpus: 21.6) | | | |

Not in the table: PyTorch blocked Gibbs 4.53 s and batch CVB0 2.86 s per iteration at K = 100
on one CPU thread (different algorithms; convergence below).

## Convergence: collapsed Gibbs, blocked Gibbs and CVB0 (K = 100)

Training perplexity under the point estimates theta = (n_mk + alpha) / (n_m + K alpha) and phi = (n_kt + beta) / (n_k + V beta) from the (expected) counts, every 10 iterations, with the cumulated sampling time (`TRACE=10 python bench/accel/python/lda_accel.py <variant> 100 100`).

| iteration | numba collapsed Gibbs | PyTorch blocked Gibbs | PyTorch CVB0 |
|---|---|---|---|
| 10 | 1828 (3 s) | 2408 (44 s) | 2883 (29 s) |
| 20 | 1611 (7 s) | 1877 (88 s) | 1789 (59 s) |
| 30 | 1541 (10 s) | 1717 (132 s) | 1367 (88 s) |
| 40 | 1503 (12 s) | 1643 (176 s) | 1303 (122 s) |
| 50 | 1476 (15 s) | 1598 (221 s) | 1279 (153 s) |
| 60 | 1456 (19 s) | 1567 (266 s) | 1266 (181 s) |
| 70 | 1440 (22 s) | 1544 (312 s) | 1256 (210 s) |
| 80 | 1428 (26 s) | 1526 (361 s) | 1249 (237 s) |
| 90 | 1418 (28 s) | 1511 (410 s) | 1244 (262 s) |
| 100 | 1408 (31 s) | 1497 (458 s) | 1240 (290 s) |

Training perplexity is not held-out perplexity: CVB0 reaches a lower value partly because
its soft (expected) counts fit the training tokens more closely. Per unit of time, compiled
collapsed Gibbs is ahead on one CPU core (1408 after 31 s; CVB0 needs about 30 iterations,
88 s, to pass it; blocked Gibbs had not reached it after 100 iterations, 458 s).
