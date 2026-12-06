# lda-simple

Gibbs samplers for topic models (LDA and the "infinite LDA", i.e. the HDP),
the technical note they implement, and a **Gibbs meta-sampler**. The
meta-sampler generates the sampler of any *mixture network* from a short
model script. The thesis calls these networks of mixed membership (NoMMs).

## History

**2011: the paper and the generated samplers.** Gregor Heinrich published
*"Infinite LDA" – implementing the HDP with minimum code complexity* (technical
note TN2011/1, [`papers/ilda-2011/`](papers/ilda-2011/)). Its appendix lists a complete
direct-assignment HDP Gibbs sampler, which the `knowceans-ilda` 0.96 package
implements. The same year, the output of the Gibbs meta-sampler went up on
arbylon.net: samplers for PAM5 and hierarchical PAM (HPAM1/2), in serial,
parallel and independent-sampler variants, along with their `.mxn` scripts.
The meta-sampler was introduced in *A generic approach to topic models* (ECML
PKDD 2009). Its full theory and design appear in Heinrich's doctoral thesis
(Universität Leipzig, 2012):

* Ch. 4: mixture networks (networks of mixed membership, NoMMs).
* Ch. 6: Gibbs sampling in mixture networks and the meta-sampler.
* App. C: implementation details and the script language.

The generator itself was never published, only its output.

**2026: the revival.** This repository makes the 2011 code executable again
from the original sources, data and `knowceans-tools` dependencies, with a
2026 build. It also **re-creates the Gibbs meta-sampler** from the thesis, as
a new, AST-based and largely functional design ([docs/IDEA.md](docs/IDEA.md)).
The regenerated samplers reproduce the published 2011 samplers and the
hand-written `LdaGibbs` **bit for bit** ([eval/](eval/)). The re-created
generator also covers the structures the 2011 code needed manual
adjustments for: observed author lists, autonomous branches, merged inputs,
coupled nodes and several token sequences. With these it generates the
author–topic model, MM-LDA and the three expert–tag–topic models (ETT1–3) of
the thesis's case study. [papers/revival-2026.md](papers/revival-2026.md)
reports the revival and its experiments.

## Layout

| folder | content |
|---|---|
| `papers/` | TN2011/1 "Infinite LDA" (`ilda-2011/`, LaTeX source and PDF) and the report of the 2026 revival (`revival-2026.md`) |
| `src/main/java/org/knowceans/` | Java sources by package (table below) |
| `src/main/python/` | Python/numpy port of the ILDA sampler |
| `src/generated/java/` | samplers generated from `models/` by `./gradlew generateSamplers` |
| `src/test/java/` | JUnit 5 tests: parser, analyser, every model × option variant, bitwise equivalence |
| `models/` | mixture-network scripts (`.mxn`): the 11 models of the thesis's generator results (Fig. 6.6) and ETT1–3 of its case study (Ch. 10). 12 generate; `bilda` and `slda` need structures not generated yet ([docs/MODELS.md](docs/MODELS.md)) |
| `lib/` | binary libraries without a Maven coordinate (currently none, see `lib/README.md`) |
| `data/` | NIPS 0–12 corpus with metadata, the Cora and Citeseer citation graphs (`linqs/`), a synthetic segmented corpus (`synthetic/`), and a toy corpus (berry95) |
| `eval/` | evaluation script and results (equivalence, training runs) |
| `dist/` | runnable `lda-simple.jar`, built locally by `./gradlew dist` (not committed) |
| `docs/` | [MODELS.md](docs/MODELS.md) (models and generation), [IDEA.md](docs/IDEA.md) (design), [ROAD.md](docs/ROAD.md) (long-term roadmap), [TODO.md](docs/TODO.md), [DONE.md](docs/DONE.md), [GAPS.md](docs/GAPS.md) (questions for the owner, assumptions), [sessions/](docs/sessions/) (logs of the author's prompts) |

All packages are below `org.knowceans`. Each has a `package-info.java` that
says what it is and how it was created; `./gradlew javadoc` builds the API
documentation, including the generated samplers.

| package | content | how it was created |
|---|---|---|
| `topics` | `TopicRun`, the command-line runner of the hand-written samplers | 2026 |
| `topics.lda2005` | the original single-class `LdaGibbsSampler` | hand-written, 2005 (was `gibbstest`) |
| `topics.simple` | `IldaGibbs` v0.95, `LdaGibbs`, interfaces, topic display | hand-written, knowceans-ilda 0.96 (2011) |
| `topics.paper` | `IldaGibbs` v0.9, verbatim from the paper's appendix | hand-written, TN2011/1 |
| `topics.cgen2011` | the 10 published PAM5/HPAM samplers | generated 2011 by the original meta-sampler; defects fixed 2026 (`2026 fix`) |
| `topics.cgen` | samplers of all supported `models/*.mxn` (in `src/generated/java`) | generated 2026 by `mixnet` |
| `mixnet` | the Gibbs meta-sampler: `spec`, `model`, `ir`, `gen`, `eval` | written 2026 from the thesis |
| `corpus`, `util` | knowceans-tools classes | 2005–2011, plus `SideData` and `DirichletMap` from 2026 |

## Quick start

Requires a JDK to run Gradle. The Gradle wrapper downloads Gradle, and the
build provisions its Java 25 toolchain if it is not installed. The jar needs
Java 25.

```sh
./gradlew build                     # compile and test
./gradlew dist                      # -> dist/lda-simple.jar (built locally)

java -jar dist/lda-simple.jar --help
java -jar dist/lda-simple.jar --model ilda --corpus synthetic --iter 100 --eval 25   # bars data, ~5 s
java -jar dist/lda-simple.jar --model lda  --K 20 --docs 300 --iter 50               # NIPS subset
java -jar dist/lda-simple.jar --model ilda-paper --docs 300 --iter 50                # paper listing
./gradlew run --args="--model ilda --iter 500"                                        # full NIPS (slow)
```

`TopicRun` reports held-out perplexity (10 % of the documents by default) and
the top terms of every topic.

## The Gibbs meta-sampler

A model is a mixture-network script. LDA is [`models/lda.mxn`](models/lda.mxn):

```
nodes:
	doc-topic =		theta : M, K | alpha : 1
	topic-word =	phi : K, V | beta : 1
sequences:
	words =			w : m, n : M, w[m].length : W
edges:
words = w ::
	document =		m : M
	topic =			z : K
	word =			w : V
network:
	m >> theta | alpha >> z
	z >> phi | beta >> w
```

```sh
./gradlew generateSamplers                                   # models/*.mxn -> src/generated/java
java -cp dist/lda-simple.jar org.knowceans.mixnet.MixNetKernelGenerator --print models/pam4.mxn
java -cp dist/lda-simple.jar org.knowceans.mixnet.MixNetKernelGenerator --run --args "nips/nips 50" models/lda.mxn
java -cp dist/lda-simple.jar org.knowceans.topics.cgen.Pam4GibbsSampler nips/nips 100 4711
java -cp dist/lda-simple.jar org.knowceans.topics.cgen.AtmGibbsSampler nips/nips 50 4711 300   # 300 documents
```

Every generated class has the functions of the thesis (Fig. 6.5):

* `main`, a factory `create(filebase, ndocs, rand)` that loads the corpus and
  side data such as authors, the constructor, `init`/`initq` and `run`/`runq`
* `estAlpha` (Minka fixed point via `DirichletMap`, after `hyperBurnIn`
  iterations, optionally damped with `hyperDamping`)
* `ppx`, plus `checkState` (option) and `toString`

The kernel instantiates the generic full conditional (6.5), whose LaTeX
appears as a comment (`makeLatex`). Dependent hidden edges are sampled
jointly (block Gibbs). The script options are those of thesis App. C:
`indepSamplers`, `fastParallel` with `syncMode`, `directAssign`,
`correctSamples`, `checkState`, `nameSuffix`, `package`, `runModel` and
`code@` hooks. User-defined component selectors with `IDLE` and the `[x,y]`
shorthand cover the C2 structures.

The generator handles these structures:

* N1 nodes and sparse observed nodes (N2, e.g. the authors of a document)
* edges E1, E2 (autonomous branches) and E3 (coupled children)
* component selection C1, C2 (also user-defined), merged inputs (C3, in the
  C3A approximation) and coupled nodes (C5)
* parameter filtering, e.g. a tag drawn from the document's tags
* several token sequences per document
* sub-sequences (E1S), e.g. the words of a document's segments in LDCC

Instances of one node, one per network line and output, share their counts.
A script that needs another structure (several roots, aggregation N5) parses, and the analyser rejects it with the code of that
structure. When `models/` is processed as a directory, such scripts are
skipped with a note. [docs/MODELS.md](docs/MODELS.md) gives the models, the
structures and the script language in full.

**Validation.** `./gradlew eval`, or `eval/run.sh`, generates each 2011
model with the options of a published sampler, compiles it in memory and runs
both from the same seed. The Markov state and the query perplexity must agree
bit for bit:

* LDA (against `LdaGibbs`), PAM5, PAM5i, HPAM1, HPAM2 and HPAM2i are identical.
* The comparison found defects in the 2011 samplers. They are fixed in a
  separate commit after the verbatim originals, each marked `2026 fix`. The
  defects: a shadowed iteration counter, so hyperparameters were never
  estimated; latent errors in that estimation; and HPAM1's `gammasum`
  computed before the constant `L`.

`./gradlew evalModels` trains all generated samplers on NIPS and reports
held-out perplexities ([eval/results/models.md](eval/results/models.md)).

## Build tool (2026)

**Gradle 9 with the Kotlin DSL**, used here as follows:

* the wrapper (`./gradlew`), pinned by SHA-256 in `gradle/wrapper/gradle-wrapper.properties`
* a version catalog (`gradle/libs.versions.toml`)
* a Java toolchain (25, the current LTS), provisioned by the foojay resolver
* the configuration cache

It fits this repo because the project is more than a library:

* a source set for generated code
* a code-generation task, `generateSamplers`
* an evaluation task, `eval`
* a runnable fat jar in `dist/`
* JUnit 5 tests

Maven 4 would be just as good for a plain library. Ant scripts and ad-hoc
shell builds (the 2011 state) are not recommended any more. For the Python
port, use [uv](https://docs.astral.sh/uv/):

```sh
uv run --with numpy src/main/python/ilda_gibbs.py --corpus data/nips/nips --docs 30 --iters 20
```

## Data

* `data/nips/`: the NIPS 0–12 corpus (1740 documents, V = 13649) in
  knowceans "svmlight" format (`nterms term:freq ...`). It comes with
  vocabulary, titles, authors, labels, volumes and citations (see
  `data/nips/readme.txt`).
* `data/synthetic/`: a corpus with segments drawn from LDCC, with its true
  segment topics (`ldcc.py`), for models with sub-sequences.
* `data/berry95/`: a tiny toy corpus.
* `data/linqs/`: the Cora and Citeseer citation graphs with word attributes
  (Sen & Getoor 2007). These are the data of the SRCM paper (Sinkkonen et
  al. 2008), converted to sparse form (`data/linqs/README.md`).
* `--corpus synthetic`: the "bars" data of Griffiths & Steyvers (`VisCorpus`).

## Python port

`src/main/python/ilda_gibbs.py` is a clean-room numpy port of the ILDA
sampler. The original port had two crash bugs, both fixed:

* 0/0 in the table simulation when τ_k = 0.
* A negative gamma shape in the α update, which used K instead of the table count.

The port samples per token in pure Python, so it suits small corpora only.

## License

Gregor Heinrich's Java code is GPL v3 ([LICENSE-GPL-3.0.txt](LICENSE-GPL-3.0.txt)),
as is the 2026 code. The NIPS data is described in `data/nips/readme.txt` and
`data/nips/sources.txt`.
