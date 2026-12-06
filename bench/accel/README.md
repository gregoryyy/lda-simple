# Acceleration study: LDA kernels in Java, C, Rust and Python

The same collapsed Gibbs kernel for LDA in four languages, plus algorithmic
variants, timed on NIPS (1741 documents, 2,301,375 tokens, V = 13,649),
alpha = 50 / K, beta = 0.01. Results and recommendations:
[docs/accel.md](../../docs/accel.md) and
[eval/results/accel-lda.md](../../eval/results/accel-lda.md).

| file | variants |
|---|---|
| `java/AccelBench.java` | `base` (`topics.simple.LdaGibbs`), `ilda` (`IldaGibbs` with K fixed), `flat`, `vector` (Vector API), `sparse` (SparseLDA) |
| `c/lda.c` | `flat`, `twopass`, `float`; built with and without `-ffast-math` |
| `rust/src/main.rs` | `flat`, `twopass`, `lanes`, `float` |
| `python/lda_accel.py` | `pure`, `numpy`, `numba` (collapsed Gibbs); `blocked` (uncollapsed Gibbs) and `cvb0` in PyTorch, which also run on a GPU (`device` `cuda`) |

Each program reads `data/nips/nips.corpus` (counts expanded into tokens in
file order), runs the given number of iterations and prints the median
seconds per iteration after the first two, and log p(w | z) per token.
Exact variants with the same generator give the same chain: Java `base`,
`flat` and `vector` (CokusRandom) agree bit for bit, as do C and Rust
(xoshiro256+).

```sh
# Java (JDK 25; the Vector API is an incubator module)
./gradlew -q compileJava
javac --add-modules jdk.incubator.vector -cp build/classes/java/main -d build/accel bench/accel/java/AccelBench.java
java --add-modules jdk.incubator.vector -cp build/accel:build/classes/java/main AccelBench flat 100 12

# C
cc -O3 -march=native -ffast-math -o build/accel/lda-fm bench/accel/c/lda.c -lm
build/accel/lda-fm twopass 100 12

# Rust
(cd bench/accel/rust && RUSTFLAGS="-C target-cpu=native" cargo build --release)
bench/accel/rust/target/release/lda-accel lanes 100 12

# Python (numpy, numba, torch)
python bench/accel/python/lda_accel.py numba 100 12
TRACE=10 python bench/accel/python/lda_accel.py cvb0 100 100   # training perplexity every 10 iterations
```
