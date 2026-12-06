# Models and generation

This note gives an overview of the topic models in this repository and of how
their Gibbs samplers are generated from model scripts. The design behind the
generator is in [IDEA.md](IDEA.md). Open points are in [TODO.md](TODO.md),
and questions for the owner in [GAPS.md](GAPS.md).

References are to G. Heinrich, *A generic approach to topic models and its
application to virtual communities*, Dr.-Ing. thesis, Universität Leipzig,
2012 ("thesis").

## 1 The models

Every model is a mixture network (network of mixed membership, NoMM, in
thesis Ch. 4): Dirichlet–
multinomial nodes connected by discrete edges and repeated over token
sequences. A model is written as a script in `models/*.mxn`. The table lists
the models of the thesis's generator results (Fig. 6.6) and of its case study
(Ch. 10).

| model | thesis | structures | script | status | data |
|---|---|---|---|---|---|
| LDA | Fig. 4.1 | N1, E1, C1A | [`lda.mxn`](../models/lda.mxn) | generates; identical bit for bit to the hand-written `LdaGibbs` | NIPS words |
| PAM4 | Fig. 6.6 | C1B (index m,x), grouped hyperparameters | [`pam4.mxn`](../models/pam4.mxn) | generates | NIPS words |
| PAM5 | Fig. 6.6 | C1B, grouped hyperparameters | [`pam.mxn`](../models/pam.mxn) (2011) | generates; identical to `cgen2011.Pam5*` | NIPS words |
| hPAM1 | Fig. 6.6 | C2C (custom selector with `IDLE`), E3 | [`hpam.mxn`](../models/hpam.mxn) (2011) | generates; identical to `cgen2011.Hpam1GibbsSampler` | NIPS words |
| hPAM2 | Fig. 6.6 | C2C, E3 | [`hpam2.mxn`](../models/hpam2.mxn) (2011) | generates; identical to `cgen2011.Hpam2*` | NIPS words |
| ATM, author–topic model | Fig. 4.5(b), 6.6 | N2 (observed authors) | [`atm.mxn`](../models/atm.mxn) | generates and runs | NIPS words, `nips.authors` |
| MM-LDA | Eq. (5.11), Fig. 6.6 | E2 (two branches of θ), two sequences | [`mmlda.mxn`](../models/mmlda.mxn) | generates and runs | NIPS words, `nips.labels` as tags |
| ETT1, expert–tag–topic | Fig. 10.4(a), Eq. (10.5) | N2, E2A, two sequences | [`ett1.mxn`](../models/ett1.mxn) | generates and runs | NIPS words, authors, labels as tags |
| ETT2 | Fig. 10.4(b), Eqs. (10.10), (10.11) | N2, E3, filtered parameters | [`ett2.mxn`](../models/ett2.mxn) | generates and runs | NIPS words, authors, labels as tags |
| ETT3 | Fig. 10.4(c), Eqs. (10.14), (10.15) | 2 × N2, C3 (C3A approximation) | [`ett3.mxn`](../models/ett3.mxn) | generates and runs | NIPS words, authors, labels as tags |
| SRCM | Eq. (5.17), Fig. 6.6 | C5 (coupled nodes), E2, two sequences | [`srcm.mxn`](../models/srcm.mxn) | generates and compiles; data: Cora/Citeseer in `data/linqs/` (GAPS Q9); the faithful script needs E1S and several observed leaves | none |
| LDCC | Fig. 4.5(c), Fig. 6.6 | N1B, E1S (sub-sequences) | [`ldcc.mxn`](../models/ldcc.mxn) | generates and runs; recovers the segment topics of synthetic data ([results](../eval/results/ldcc-synthetic.md)) | synthetic segmented corpus `data/synthetic/ldcc`; NIPS has no paragraphs, so it is cut into segments of 50 words (GAPS Q16) |
| Bi-LDA | Eq. (5.14), Fig. 6.6 | C2B over two roots | [`bilda.mxn`](../models/bilda.mxn) | rejected: several roots | none |
| sLDA | Fig. 6.6 | N5, E4 (aggregation, regression) | [`slda.mxn`](../models/slda.mxn) | rejected: N5 | none |

Rejected scripts parse; the analyser names the structure they lack
(`UnsupportedStructureException`), and `./gradlew generateSamplers` skips
them with a note.

The **ETT models** come from the thesis's case study on expert finding. ETT1
and ETT3 were published in 2011 (Heinrich 2011b). In the study, the tags are
165 manually assigned tags. These are not in the repository, so the scripts
use the NIPS section labels: one label per document (GAPS Q8). With one tag
per document, ETT2's filter and ETT3's tag branch have a single candidate.

Besides the generated samplers, the repository keeps the hand-written ones:

* `topics.lda2005.LdaGibbsSampler`: the original single-class LDA sampler of 2005.
* `topics.simple.LdaGibbs` and `IldaGibbs`: knowceans-ilda 0.96, 2011.
* `topics.paper.IldaGibbs`: the HDP sampler listed in TN2011/1 ([papers/](../papers/)).

The HDP is a non-parametric model, outside what the meta-sampler generates
(TODO: non-parametric nodes).

## 2 Structures and how the generator handles them

The typology is that of thesis Ch. 5. "Node" is a mixture node with
components `k = g(parents)` and hyperparameter groups `j = f(parents)`.

| code | structure | generated code |
|---|---|---|
| N1 | node with a Dirichlet prior | counts `n[k][t]`, sums `nsum[k]`, factor `(n + α) / (nsum + Σα)` |
| N2 | observed parameters (sparse: a list of values per document, e.g. the authors a_m) | no counts; the output edge loops over the list (`for ix < eta[m].length: hx = eta[m][ix]`); uniform weight, dropped in the kernel and `1/|a_m|` in the likelihood |
| E1 | edge to one child | value per token `x[m][n]` |
| E2 | autonomous branches: one node, several outputs drawn separately | one **node instance** per output; the instances share their counts |
| E3 | coupled children: one edge feeds several nodes | the edge's group contains all nodes it touches |
| C1A/C1B | component selected by one parent | `k = x` |
| C2A/C2B | component from several parents | flattened index `k = m·X + x` (`mxsel`) |
| C2C | user-defined selector, e.g. hPAM's levels | the selector block's Java code, rewritten per context; `IDLE` skips a node |
| C3 | merged inputs: an edge generated through one node by several parents | several instances of the node emit the edge; the C3A approximation (10.14): each instance contributes its own factor and counts; likelihood = geometric mean over the branches |
| filter | an edge with a Dirichlet parent and an observed parent (ETT2: `u ∈ c_m`) | candidates from the observed list, weight from the Dirichlet node |
| C5 | coupled nodes `phi == phi2`: two nodes share their parameters | the coupled node becomes an instance of the primary node |
| several sequences | e.g. words and tags of a document | one token loop per sequence inside the document loop; side data from `<corpus>.<suffix>` |
| E1S | sub-sequences: a whole sequence of tokens per token of a super-sequence (LDCC: the words of a segment, `z_{m,s,n}` under `y_{m,s}`) | words `w[m][s][n]` from paragraphs or fixed-length segments (`corpus.Segments`); the segment `s` is a position edge with one component per segment (`thetay[soff[m] + s]`); the segment topic is sampled with the sub-sequence factor (6.6), computed in log space before the weight loop; the word topic sees the segment topic as its hyperparameter group (`alpha[y[m][s]]`) |
| several roots, N5/E4 | independent sequences, aggregation | not supported (rejected with the code) |

**Dependency groups.** Hidden edges that a node connects (one selects the
node's component, the other is its output, or both select it) are sampled
jointly, if they lie in the same sequence. Edges of different sequences are
never joint (thesis Sec. 6.2): LDCC's segment topic `y` and word topic `z`
are linked through the hyperparameters only. The groups come from union-find over the node instances (thesis
Sec. 4.5.1); `indepSamplers = 1` makes every hidden edge its own group. For
ETT2 this gives the joint conditional of `(x, z, u)` of (10.11). For ETT3 it
gives the split into `{x, zx}` and `{u, zu}` that the C3A approximation allows
(10.15).

**Query sampling.** For held-out documents, nodes shared across documents
(topic nodes, observed nodes) keep their trained parameters (6.10). A hidden
edge that only such nodes touch carries no state for queries: it is neither
initialised nor stored. If a whole group is of this kind, as in ATM and the
ETT models, nothing is sampled and the likelihood (6.11) follows directly
from the trained parameters.

## 3 The script language

A script has sections (grammar: thesis Fig. C.2). ETT2 as an example:

```
mixnet = ETT2                          # class Ett2GibbsSampler

description:
	free text, copied into the class comment

preferences:
	K = 20                             # ranges of hidden edges, by name; default K
	alpha = 0.1                        # hyperparameters, by name; default alpha
	corpus = nips/nips                 # data/nips/nips.corpus
	data.eta = authors                 # observed node eta: data/nips/nips.authors
	data.tagset = labels               # observed node tagset: data/nips/nips.labels
	iter = 100                         # iterations of the generated main
	iterq = 20

nodes:                                 # label = param : components..., range | hyper : dims
	doc-author =	eta : M, A : sparse        # no hyperparameter: observed (N2)
	author-topic =	theta : A, K | alpha : 1   # scalar (symmetric) hyperparameter
	topic-word =	phi : K, V | beta : 1
	topic-tag =		psi : K, C | gamma : 1
	doc-tags =		tagset : M, C : sparse

sequences:                             # label = var : indices : ranges : total
	words =			w : m, n : M, w[m].length : W

edges:
words = w ::                           # edges of the sequence w
	document =		m : M                  # root (sequence index)
	author =		x : A
	topic =			z : K
	tag =			u : C
	word =			w : V                  # visible (named like the sequence)

network:                               # inputs >> param[index] | hyper[group] >> outputs
	m >> eta >> x
	x >> theta | alpha >> z
	z >> phi | beta >> w
	z >> psi | gamma >> u
	m >> tagset >> u                   # second parent of u: the filter
```

Further elements:

* Hyperparameters: `alpha : K` is a vector; `alphax : X, Y` with
  `alphax[x]` in the network line is one vector per group `x`. The flag
  `: fixed` excludes a hyperparameter from estimation.
* Constants: `L = 3` inside a node's dimensions.
* Custom selectors: `x,y,l >> phi[k] >> w` with a block
  `k : { if (l==0) k = 0; else ... }.` (hPAM). `[x,y]` is shorthand for the
  flattened index, and `IDLE` skips the node.
* Couplings: `phi == phi2` (C5).
* Several sequences: one `sequences:` line and one `edges:` section each. All
  sequences share the root `m`. A sequence after the first one reads its
  values from `<corpus>.<suffix>` (`data.<var> = suffix`, default: the
  variable name).
* Sub-sequences (E1S), as in LDCC:

  ```
  nodes:
  	segment-wordtopic =	thetay : S, K | alpha : L, K   # one component per segment
  sequences:
  	segments =	y : m, s : M, w[m].length : S        # latent super-sequence
  	words =		w : m, n in s : M, w[m][s].length : W
  edges:
  segments = y ::
  	document =	m : M
  	segment =	s : S                                # position: the flat segment index
  	segtopic =	y : L
  network:
  	s,y >> thetay[s] | alpha[y] >> z                 # group index y outside the component index
  ```

  The super-sequence has no data of its own: its tokens are the sub-sequences
  and its variable is a hidden edge. The corpus is read in paragraphs, or cut
  into segments of `segmentLength` words if it has none. One level of nesting
  is supported (GAPS A16, A17).
* Code sections `code@location:` add user code to the generated class (thesis
  App. C.2.2).

Options (preferences) that select the generated code:

| option | default | effect |
|---|---|---|
| `indepSamplers` | 0 | one Gibbs step per hidden edge instead of joint groups |
| `fastParallel`, `syncMode` | 0, 0 | document-parallel kernel (`ParallelFor`); syncMode 0 synchronises topic-node rows, 2 does not synchronise |
| `directAssign` | 1 | 0: read the visible token into a local first |
| `correctSamples` | 0 | restore the old value if sampling runs out of range (rounding) |
| `checkState` | 0 | generate `checkState()`, which recounts all statistics from the state |
| `makeLatex` | 1 | LaTeX of each full conditional as a comment |
| `hyperBurnIn` | 15 | iterations before hyperparameter estimation |
| `hyperDamping` | 0 | weight of the old value in the hyperparameter update; 0.5 = the 2011 averaging |
| `nameSuffix`, `syncSuffix` | 0 | class name suffixes `i`, `p`, `s`, `a/b/c` |
| `package` | `org.knowceans.topics.cgen` | package of the generated class |
| `runModel` | 0 | compile in memory and run after generation |
| `seed` | none | default seed of the generated `main` |

## 4 Generation

```
text ──ScriptParser──▶ Script ──Analyzer──▶ MixNet ──SamplerGenerator──▶ AST ──JavaRenderer──▶ Java
```

* **ScriptParser** (`mixnet.spec`): syntax.
* **Analyzer** (`mixnet.model`) resolves names and creates one node instance
  per network line and output. It classifies the structures, checks them and
  forms the dependency groups.
* **SamplerGenerator** (`mixnet.gen`) asks the facets for AST fragments: the
  factors of the full conditional, count updates, selectors, estimators and
  loops. It assembles the class from them.
* **JavaRenderer** (`mixnet.ir`) prints the AST.

Every stage is a pure function; see [IDEA.md](IDEA.md).

A generated class has the functions of thesis Fig. 6.5:

* `main(args)`, args `[corpus [iterations [seed [documents]]]]`;
* `create(filebase, ndocs, rand)`: loads the corpus and side data, splits
  90/10 and passes the script's parameters to the constructor;
* the constructor;
* `init`/`initq`, random initial state;
* `run`/`runq`, the Gibbs kernels (6.5)/(6.10);
* `estAlpha`, Minka's fixed point (6.7)/(6.8) via `util.DirichletMap`;
* `ppx`, the held-out perplexity (6.11);
* `checkState` (option) and `toString`.

The class comment records the network, the structure of every node and edge,
the dependency groups and the script it came from.

```sh
./gradlew generateSamplers        # models/*.mxn -> src/generated/java (+ package-info.java)
java -cp dist/lda-simple.jar org.knowceans.mixnet.MixNetKernelGenerator --print models/ett2.mxn
java -cp dist/lda-simple.jar org.knowceans.mixnet.MixNetKernelGenerator --run --args "nips/nips 50 4711 300" models/atm.mxn
java -cp dist/lda-simple.jar org.knowceans.topics.cgen.Ett1GibbsSampler nips/nips 100 4711
java -cp dist/lda-simple.jar org.knowceans.mixnet.MixNetKernelGenerator --diagram mermaid models/ett3.mxn
```

`--diagram mermaid` (or `dot`) draws the mixture-network diagram of a script
(`gen.Diagram`). It works on the script alone, so it also draws the models
that the generator rejects. `papers/mixture-networks/` shows all of them.

The generated sources in `src/generated/java` are committed (GAPS Q5).
Regenerate them after changing a script or the generator.

### Adding a model

1. Write `models/<name>.mxn`. Start from the closest existing script.
2. Generate it: `MixNetKernelGenerator --print models/<name>.mxn`. If the
   analyser rejects a structure, the message names it (section 2).
3. Run it on a subset with `checkState = 1`:
   `--run --args "nips/nips 20 4711 200"`.
4. Add it to `GeneratorTest` (all option variants, `checkState` after `init`
   and `run`, finite perplexity) and to `eval.ModelRuns`.
5. Run `./gradlew generateSamplers build`.

### Validation

* **Bitwise equivalence** (`eval.Compare`, `./gradlew eval`). Regenerated
  LDA, PAM5, PAM5i, HPAM1, HPAM2 and HPAM2i are run against the hand-written
  and the 2011 samplers from the same seed, and must agree bit for bit in
  every state array and in the perplexity
  ([eval/results/equivalence.md](../eval/results/equivalence.md)).
* **Consistency** (`GeneratorTest`). Every supported model, in its option
  variants, keeps its counts equal to a recount from the Markov state
  (`checkState`) through `init`, `run` and hyperparameter estimation.
* **Training runs** (`eval.ModelRuns`, `./gradlew evalModels`). Held-out
  perplexity before and after training on NIPS
  ([eval/results/models.md](../eval/results/models.md)).
