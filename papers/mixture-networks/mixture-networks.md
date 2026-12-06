# Mixture networks

*A structural overview of topic models, with model scripts and diagrams.*

Draft, 2026-12-06. Consolidates chapters 5 (typology) and 9 (model design)
of the thesis (Heinrich 2012), which extended Heinrich (2009, 2011b). The
model scripts are those of `models/`, and every diagram is generated from
its script. Markdown for now, to become a LaTeX paper.

## Abstract

Most topic models are built from a small set of recurring parts: mixtures
whose components are selected by other mixtures, branches that send one
latent choice to several observations, and merges that combine several
causes into one effect. We describe topic models as **mixture networks**:
directed graphs whose nodes are mixtures and whose edges carry discrete
values along token sequences. In the thesis, these were called *networks of
mixed membership* (NoMMs); the term mixture network is used here because it
is shorter and says what the nodes are.

The paper does three things:
* It gives a typology of node, branch and merge structures, with examples
  from the literature.
* It states the Gibbs sampling weight and the likelihood of each structure
  as products of a single kind of factor, the *q-term*. The full conditional
  of a whole network is then the product of the terms of its parts.
* It describes a design method that composes models from these parts.

Every model is given in two notations: as a script in the mixnet language
(`.mxn`), from which a Gibbs sampler is generated, and as a mixture-network
diagram generated from the same script.

## 1 Introduction

Topic models are usually introduced by their generative process and drawn
as Bayesian networks with plates. Their inference equations are then derived
from scratch, which takes pages per model. Yet models that look different in
plate notation often share the same few building blocks. A word is drawn
from a topic chosen by its document; a tag is drawn from the same topic as
a word; a topic is chosen by an author picked from the document's author
list.

A mixture network makes these blocks explicit. Each node is a *mixture*: a
set of components (multinomial distributions with a Dirichlet prior) from
which one component is selected by the values arriving on the node's input
edges. Each edge is a discrete variable, sampled from the selected
component, that travels to the next node. Observed data enter as terminals.

Two consequences make this view useful:

1. **Structure becomes a vocabulary.** A typology of node, branch and merge
   types (Sec. 3) classifies a wide range of published models. New models
   are combinations of these types.
2. **Inference decomposes along the structure.** In collapsed Gibbs
   sampling, the full conditional of a network is a product of one factor
   per node, which depends only on the node's local structure (Sec. 4). The
   sampler of a new model can therefore be assembled, and generated, from
   its structure. The Gibbs meta-sampler in this repository does this.

## 2 Mixture networks

### 2.1 Definition

A mixture network is a directed acyclic graph with three kinds of elements:

* **Root terminals**: observed sequence indices that provide a context,
  such as the document `m`.
* **Mixture nodes** $(\vec\vartheta_k \mid \alpha)$: a set of components
  $\vec\vartheta_k$, each a multinomial with a Dirichlet prior with
  hyperparameter $\alpha$. A *component selection function*
  $k = g(\uparrow x_i, i)$ picks the component from the values of the input
  edges ($\uparrow x_i$) and the sequence position $i$.
* **Edges**: discrete variables $x_i$ with a range such as $[K]$, drawn from
  the selected component of their parent node, one value per token $i$ of
  a sequence. Edges that end in a leaf terminal are observed. All others are
  hidden.

A node together with its output edges is a *mixture level*. In a Bayesian
network, a mixture level corresponds to the Dirichlet-distributed parameter
nodes and the multinomial variables they generate.

**LDA** in the thesis notation, a node chain with edges written above the
arrows and ranges below:

$$
m \xrightarrow[{[M]}]{m} (\vec\vartheta_m \mid \alpha)
  \xrightarrow[{[K]}]{z_{m,n}=k} (\vec\varphi_k \mid \beta)
  \xrightarrow[{[V]}]{w_{m,n}} t
$$

The document index selects the component $\vec\vartheta_m$ (a *sequence
node*). Its output, the topic $z_{m,n}$, selects the component
$\vec\varphi_k$ of the second node (a *topic node*), which emits the word.

### 2.2 Scripts

The mixnet script language (thesis App. C, Fig. C.2) writes the same
network in a few lines. LDA (`models/lda.mxn`):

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

* `nodes` declares each node's parameter with its component and value
  dimensions and its hyperparameter.
* `sequences` declares the token sequences: indices, ranges, and the total
  number of tokens.
* `edges` declares each variable with its range.
* `network` connects them: `inputs >> param[index] | hyper[group] >> outputs`.

Further syntax:
* a selector block `k : { ... }.` gives the component index by code
  (structure C2C);
* `phi == phi2` couples two nodes (C5);
* the flag `sparse` marks a node with observed parameters, given as a list
  of values per document (N2).

`docs/MODELS.md` documents the language.

### 2.3 Diagrams

The diagrams in this paper are generated from the scripts
(`MixNetKernelGenerator --diagram mermaid`, or `dot` for Graphviz). Their
elements:

| element | drawing |
|---|---|
| root and leaf terminals | circles |
| mixture node (Dirichlet prior) | rounded box, label: parameter[component index] \| hyperparameter[group] |
| node with observed parameters (N2) | hexagon |
| aggregation or regression node (N5) | trapezoid |
| edge | arrow labelled with variable [range] |
| coupled nodes sharing parameters (C5) | dotted line |

LDA:

<!-- diagram:lda -->
```mermaid
flowchart LR
  t_m(("m"))
  theta("θ[m] | α")
  phi("φ[z] | β")
  t_w(("w"))
  t_m -- "m [M]" --> theta
  theta -- "z [K]" --> phi
  phi -- "w [V]" --> t_w
```
<!-- /diagram -->

## 3 Typology

The typology classifies structures by three primitives (thesis Fig. 5.1):
the kind of **node**; how information **branches** from a node to several
children (edge types E); and how information from several parents is
**merged** in a node's component selection (types C).

| | 1 | 2 | 3 | 4 | 5 |
|---|---|---|---|---|---|
| **N: nodes** | Dirichlet–multinomial (A: one hyperparameter, B: grouped) | observed parameters | non-Dirichlet prior (A: conjugate structured, B: any on the simplex) | non-discrete components | aggregation (A: selection, B: regression) |
| **E: branches** | unbranched (`S`: sub-sequence) | autonomous (A: disjoint sequences, B: joint) | coupled | aggregation | |
| **C: components** | single index (A: sequence, B: hidden) | combined (A: sequence + hidden, B: several hidden, C: any function) | interleaved (A: disjoint sequences, B: joint) | switch | shared parameters (A, B as C3) |

### 3.1 Nodes

**N1 Dirichlet–multinomial.** This is the standard node of admixture
models, and the default choice. Hyperparameters can be scalar or vector. If
they are estimated, a vector hyperparameter learns the mean proportions of
the components. *Grouped* hyperparameters (N1B) assign a different vector
$\vec\alpha_j$ to subsets of components, with $j = f(\uparrow x_i, i)$. This
adds a second level of clustering among the components. PAM4 uses it: the
sub-topic distribution of a document and super-topic $x$ has the
hyperparameter $\vec\alpha_x$ (`models/pam4.mxn`):

<!-- diagram:pam4 -->
```mermaid
flowchart LR
  t_m(("m"))
  theta("θ[m] | α")
  thetax("θx[m,x] | αx[x]")
  phi("φ[y] | β")
  t_w(("w"))
  t_m -- "m [M]" --> theta
  t_m -- "m [M]" --> thetax
  theta -- "x [X]" --> thetax
  thetax -- "y [Y]" --> phi
  phi -- "w [V]" --> t_w
```
<!-- /diagram -->

**N2 Observed parameters.** The node's components are known multinomials
with no prior. They introduce observed label distributions, for example the
authors of a document in the author–topic model (ATM), where each word picks
one of the document's authors $\vec a_m$ uniformly (`models/atm.mxn`):

<!-- diagram:atm -->
```mermaid
flowchart LR
  t_m(("m"))
  eta{{"η[m]"}}
  theta("θ[x] | α")
  phi("φ[z] | β")
  t_w(("w"))
  t_m -- "m [M]" --> eta
  eta -- "x [A]" --> theta
  theta -- "z [K]" --> phi
  phi -- "w [V]" --> t_w
```
<!-- /diagram -->

**N3 Non-Dirichlet prior.** The prior is replaced to capture correlation
between components or other structure:
* N3B: the logistic normal of the correlated topic model;
* N3A: structured, still conjugate Dirichlet variants, such as mixtures of
  Dirichlets, Dirichlet trees, and the hierarchical priors of Wallach (2008).

**N4 Non-discrete components.** The components emit non-discrete values,
for example Gaussians for image features (GM-LDA, Corr-LDA) or the
classical Gaussian mixture model.

**N5 Aggregation.** One output is generated from many inputs of a
document. N5A selects one input value at random. N5B regresses on the
empirical topic frequencies, as in supervised LDA (`models/slda.mxn`, with a
Gaussian response):

<!-- diagram:slda -->
```mermaid
flowchart LR
  t_m(("m"))
  t_c(("c"))
  theta("θ[m] | α")
  phi("φ[z] | β")
  eta[/"η[z,c] (Gaussian)"\]
  t_w(("w"))
  t_y(("y"))
  t_m -- "m [M]" --> theta
  theta -- "z [K]" --> phi
  phi -- "w [V]" --> t_w
  theta -- "z [K]" --> eta
  t_c -- "c [C]" --> eta
  eta -- "y [R]" --> t_y
```
<!-- /diagram -->

### 3.2 Branches (edges)

**E1 Unbranched.** One edge from a parent to one child; it chains mixtures.
A *sub-sequence* edge (suffix S) emits a whole sequence of tokens from one
parent value. In latent Dirichlet co-clustering (LDCC), every segment $s$ of
a document draws a segment topic $y$, and the words of the segment draw
their topics from a distribution of the segment $(m, s)$ whose prior is
selected by $y$ (`models/ldcc.mxn`). In the script, $s$ is the segment's
position, so the node has one component per segment:

<!-- diagram:ldcc -->
```mermaid
flowchart LR
  t_m(("m"))
  t_s(("s"))
  theta("θ[m] | δ")
  thetay("θy[s] | α[y]")
  phi("φ[z] | β")
  t_w(("w"))
  t_m -- "m [M]" --> theta
  t_s -- "s [S]" --> thetay
  theta -- "y [L]" --> thetay
  thetay -- "z [K]" --> phi
  phi -- "w [V]" --> t_w
```
<!-- /diagram -->

**E2 Autonomous branches.** A node has several output edges, each drawn
separately. The branches depend on each other only through the node's
parameters. E2A has disjoint sequences, such as the words and the tags of a
document; E2B has one joint sequence. Example: multi-multinomial LDA
(MM-LDA), where the document's topic distribution generates topics for
words and for tags (`models/mmlda.mxn`):

<!-- diagram:mmlda -->
```mermaid
flowchart LR
  t_m(("m"))
  theta("θ[m] | α")
  phi("φ[x] | β")
  psi("ψ[y] | γ")
  t_w(("w"))
  t_t(("t"))
  t_m -- "m [M]" --> theta
  theta -- "x [K]" --> phi
  phi -- "w [V]" --> t_w
  theta -- "y [K]" --> psi
  psi -- "t [T]" --> t_t
```
<!-- /diagram -->

**E3 Coupled branches.** One hidden edge feeds several child nodes, which
are selected by the same value. This models a common cause of several
observations of one token, as in the hidden relational model and Link-LDA.

**E4 Aggregation branches.** One branch collects the values of the other
edges of a document for an N5 node, as in supervised LDA (above).

### 3.3 Merges (component selection)

**C1 Single index.** C1A selects the component by a sequence index (*sequence
node*, such as $\vec\vartheta_m$ in LDA). C1B selects it by a hidden input
edge (*topic node*, such as $\vec\varphi_z$). The distinction also governs
querying: for held-out documents, sequence nodes are re-estimated, while
topic nodes keep their trained parameters.

**C2 Combined indices.** One component per combination of the inputs:
* C2A combines a sequence index and a hidden edge, as $\vec\vartheta_{m,x}$
  in PAM4 above;
* C2B combines several hidden edges, as in the rating model Bi-LDA, a form
  of matrix factorisation;
* C2C allows any selection function. hPAM maps super-topic, sub-topic and a
  level to one of $1 + X + Y$ topics (`models/hpam2.mxn`).

<!-- diagram:bilda -->
```mermaid
flowchart LR
  t_m(("m"))
  t_u(("u"))
  theta("θ[m] | α")
  zeta("ζ[u] | αu")
  phi("φ[x,y] | β")
  t_r(("r"))
  t_m -- "m [M]" --> theta
  t_u -- "u [U]" --> zeta
  theta -- "x [K]" --> phi
  zeta -- "y [L]" --> phi
  phi -- "r [R]" --> t_r
```
<!-- /diagram -->

<!-- diagram:hpam2 -->
```mermaid
flowchart LR
  t_m(("m"))
  theta("θ[m] | α")
  thetax("θx[m,x] | αx[x]")
  phi("φ[k] | β (k = g(x,y))")
  t_w(("w"))
  t_m -- "m [M]" --> theta
  t_m -- "m [M]" --> thetax
  theta -- "x [X]" --> thetax
  theta -- "x [X]" --> phi
  thetax -- "y [Y]" --> phi
  phi -- "w [V]" --> t_w
```
<!-- /diagram -->

**C3 Interleaved indices.** Several parents emit the *same* edge through one
node, whose components they index alternately. Unlike C2, the number of
components does not grow, and both parents learn one shared set of
components. This structure was proposed in the thesis. ETT3 interleaves
author topics and tag topics in one topic–word node (`models/ett3.mxn`):

<!-- diagram:ett3 -->
```mermaid
flowchart LR
  t_m(("m"))
  eta{{"η[m]"}}
  tagset{{"tagset[m]"}}
  theta("θ[x] | α")
  zeta("ζ[u] | γ")
  phi("φ[zx] | β")
  t_w(("w"))
  t_m -- "m [M]" --> eta
  t_m -- "m [M]" --> tagset
  eta -- "x [A]" --> theta
  tagset -- "u [C]" --> zeta
  theta -- "zx [K]" --> phi
  phi -- "w [V]" --> t_w
  zeta -- "zu [K]" --> phi
```
<!-- /diagram -->

**C4 Switches.** A parent value selects which *edge* indexes the component,
switching between submodels. Examples are the global and local topics of
multi-grain LDA, and the word/entity switch of Switch-LDA.

**C5 Shared parameters.** Several nodes with their own input and output
edges share one parameter set. They are coupled without an edge between
them. In the simple relational component model (SRCM), link ends and
attributed nodes are drawn from the same node distributions
(`models/srcm.mxn`):

<!-- diagram:srcm -->
```mermaid
flowchart LR
  t_g(("g"))
  theta("θ[g] | α")
  phi("φ[z] | β")
  phi2("φ2[y] | β2")
  psi("ψ[y] | γ")
  t_n(("n"))
  t_v(("v"))
  t_a(("a"))
  t_g -- "g [G]" --> theta
  theta -- "z [K]" --> phi
  phi -- "n [V]" --> t_n
  theta -- "y [K]" --> phi2
  phi2 -- "v [V]" --> t_v
  theta -- "y [K]" --> psi
  psi -- "a [A]" --> t_a
  phi -. shared .- phi2
```
<!-- /diagram -->

### 3.4 Non-parametric extensions

Most structures have a non-parametric counterpart, obtained by replacing
the Dirichlet with a Dirichlet process (stick-breaking representation). A
mixture network then describes both the finite and the infinite model, as
LDA "overloads" the HDP. There are restrictions (thesis Sec. 5.5.3):
* all infinite edges must be part of one HDP hierarchy;
* grouped hyperparameters (N1B) have no direct counterpart;
* merges (C types) have no direct counterpart, because the atoms of
  independent DPs are disjoint with probability 1;
* sub-sequences require DP extensions.

## 4 Inference by composition

### 4.1 The generic full conditional

For a network with Dirichlet–multinomial and observed-parameter nodes,
collapsed Gibbs sampling draws the dependent hidden values $h_i^d$ of a token
from the full conditional (thesis (6.5), (9.1)):

$$
p(h_i^d \mid V, H_{\neg i}^d, A) \propto
  \prod_\ell \prod_k \left[ \frac{\Delta(\vec n_k + \vec\alpha)}{\Delta(\vec n_{k,\neg i} + \vec\alpha)} \right]^{[\ell]}
$$

The symbols:
* $\vec n_k^{\ell}$ counts the co-occurrences of component $k$ of level
  $\ell$ with its output values;
* $\Delta$ is the Dirichlet normaliser;
* $\neg i$ excludes the current token.

Levels not touched by the token cancel. When excluding the token changes a
count vector by one, each factor reduces to a smoothed count ratio:

$$
q(k, t) \triangleq \left[\frac{\Delta(\vec n_k + \vec\alpha)}{\Delta(\vec n_{k,\neg i} + \vec\alpha)}\right]
  = \frac{n_{k,t,\neg i} + \alpha_t}{\sum_{t'} n_{k,t',\neg i} + \alpha_{t'}} .
$$

This is the *q-term* of the node (9.3). It is the Pólya-urn
"rich get richer" factor: a component that has often produced value $t$ is
likely to produce it again.

**Several values at once.** When a node emits several values for one token,
the counts are added with the operator $\oplus$. A tilde marks a variable
that is not excluded for the current token. For two values $t$ and $u$ the
term expands to two factors (9.4):

$$
q(k, t \oplus u) =
  \frac{n^{(t)}_{k,t,\neg i} + n^{(u)}_{k,t} + \alpha}{n^{(t)}_{k,\neg i} + n^{(u)}_{k} + \textstyle\sum\alpha}
  \cdot
  \frac{n^{(t)}_{k,u} + n^{(u)}_{k,u,\neg i} + \alpha + \delta(t-u)}{n^{(t)}_{k} + n^{(u)}_{k,\neg i} + \textstyle\sum\alpha + 1} .
$$

### 4.2 Composition

The full conditional is a product of the q-terms of the levels (9.5). Groups
of levels form sub-structures with *w-terms* that multiply (9.6):

$$
p(h_i \mid \cdot) \propto \prod_\ell q^\ell(k, t), \qquad
p(h_i \mid \cdot) \propto \prod_c w(h_i^c \mid \cdot) = \prod_c \prod_{\ell \in c} q^\ell(k, t).
$$

The likelihood of an observation, used for perplexity, has the same shape
with trained parameters $\vartheta^\ell_{k,t}$ in place of q-terms, summed
over the hidden configurations (9.7):

$$ p(v_i \mid \Theta) = \sum_{h_i} \prod_\ell \vartheta^\ell_{k,t} . $$

So the inference equations of a model can be read off its network. This is
what the Gibbs meta-sampler does: it groups the hidden edges into dependency
groups, takes for each group the product of the q-terms of the nodes it
touches, and generates code that evaluates it.

### 4.3 Sub-structure library

The terms of each structure (thesis Fig. 9.2). Every row lists the w-term
for the hidden values of one token, then the likelihood, then example
models.

| structure | Gibbs weight $w$ | likelihood | examples |
|---|---|---|---|
| N1, E1, C1 | $q(a,z)\,q(z,b)$; E1S: $q(a,z)\,q(z, b_1 \oplus \dots \oplus b_{N_i})$ | $\sum_z \vartheta_{a,z}\vartheta_{z,b}$ | LDA, PAM, LDCC (E1S) |
| N2 | $\vartheta^c_{a,z}\,q(z,b)$ | $\sum_z \vartheta^c_{a,z}\vartheta_{z,b}$ | ATM |
| N3 | $p(z_i \mid a_i, \vec\vartheta_a)\,q(z,b)$; M-step for $\vec\vartheta_a$ | $\sum_z \vartheta_{a,z}\vartheta_{z,b}$ | CTM, TLM |
| N4 | $q(a,z)\,p(v_i \mid \theta_z)$; M-step for $\theta_z$ | $\sum_z \vartheta_{a,z}\,p(v \mid \theta_z)$ | Corr-LDA, GMM |
| N5 + E4 | $q(a,z)\,q(z,w)\,\mathcal N(v_m \mid \vec\eta^\top \vec\zeta_m, \sigma^2)$; M-step for $\vec\eta, \sigma^2$ | prediction $v_m = \vec\eta^\top\vec\zeta_m$ | sLDA, relational topic model |
| E2 | $q(a, x \oplus y)\,q(x,b)\,q(y,c)$; E2A: $q(a_i, x_i \oplus \tilde y_j)\,q(a_j, \tilde x_i \oplus y_j)$ | $\sum_x \vartheta_{a,x}\vartheta_{x,b} \sum_y \vartheta_{a,y}\vartheta_{y,c}$ | MM-LDA |
| E3 | $q(a,z)\,q(z,b)\,q(z,c)$ | $\sum_z \vartheta_{a,z}\vartheta_{z,b}\vartheta_{z,c}$ | HRM, Link-LDA |
| C2 | $q(a,x)\,q(b,y)\,q(k,c)$, $k = g(x, y, i, j)$ | $\sum_x \vartheta_{a,x} \sum_y \vartheta_{b,y}\vartheta_{k,c}$ | PAM4 (C2A), Bi-LDA (C2B), hPAM (C2C) |
| C3A | $q(a_i,x_i)\,q(b_j,y_j)\,q(x_i, c_i \oplus \tilde c_j)\,q(y_j, \tilde c_i \oplus c_j)$ | $\sum_x \vartheta_{a,x}\vartheta_{x,c}$ per branch | ETT3 |
| C3B | $q(a,x)\,q(b,y)\,[q(x, c \oplus c)]^{\delta(x-y)}\,[q(x, c \oplus \tilde c)\,q(y, \tilde c \oplus c)]^{1-\delta(x-y)}$ | $\sqrt{\sum_x \vartheta_{a,x}\vartheta_{x,c} \sum_y \vartheta_{b,y}\vartheta_{y,c}}$ | ETT3 (thesis) |
| C4 | $q(a,z)\,[q(b,1)\,q(z,c)]^{\delta(s-1)}\,[q(b,2)\,q(z,d)]^{\delta(s-2)}$ | $\sum_z \vartheta_{a,z}[\vartheta_{b,1}\vartheta_{z,c} + \vartheta_{b,2}\vartheta_{z,d}]$ | multi-grain LDA, Switch-LDA |
| C5A | $q(a_i,x_i)\,q(b_j,y_j)\,q(x_i, c_i \oplus \tilde d_j)\,q(y_j, \tilde c_i \oplus d_j)$ | $\sum_x \vartheta_{a,x}\vartheta_{x,c} \sum_y \vartheta_{b,y}\vartheta_{y,d}$ | SRCM |
| C5B | as C3B, with $c \oplus d$ | as C5A | SRCM, relational topic model |

**Merges: C2 versus C3.** C2 behaves like an intersection. It needs the
input values to co-occur on a token, $w_{C2} = q((k_1, k_2), t)$. C3 behaves
like a union. Each input needs only to co-occur with the output,
$w_{C3} \approx q(k_1, t \oplus \tilde t)\,q(k_2, \tilde t \oplus t)$, and
the weights stabilise where both branches agree. C3B samples both branches
jointly, with a case distinction for $x = y$. C3A samples them in separate
sequences and is asymptotically equal for large counts. The likelihood of
C3B is the geometric mean of the branch likelihoods, which may make it weak
in perplexity.

**Branches: E2 versus E3.** E2 with disjoint sequences (E2A) makes the
branches conditionally independent given the node. With a joint sequence
(E2B), the branches slightly favour drawing the same component. E3 forces
the same value.

### 4.4 Evidence

Observed data enter a mixture network in four ways (thesis Sec. 9.3.3):
* output terminals: the observed tokens;
* nodes with observed parameters (N2): label sets or known distributions,
  "upstream" evidence;
* hyperparameters (N1B) and structured priors (N3): a weaker influence;
* aggregation outputs (N5 + E4): responses and class labels, "downstream"
  evidence.

## 5 Designing a model

### 5.1 What a mixture level means

A mixture level can be read in several ways, and in design it helps to pick
the reading that fits the data:

* **Several causes of an effect.** Each component is a submodel, and the
  component selection decides which one applies.
* **Co-occurrence.** Values emitted by the same component co-occur. The
  input of a node defines the context of co-occurrence, such as the
  document for $\vec\vartheta_m$.
* **Exchangeable samples.** Given the parameters, the outputs are
  conditionally independent and exchangeable, as in the plates of a
  Bayesian network.
* **A probabilistic matrix.** A node is a $K \times T$ stochastic matrix.
  Chains of nodes multiply matrices, so inference performs a matrix
  factorisation.

### 5.2 How levels interact

Between the terminals, a model is built with three instruments:
1. **Grouping and contexts.** Choose the root terminals and the groupings
   (documents, segments, users) whose co-occurrences the model learns from.
2. **Latent variables.** Add hidden edges with intermediate N1 levels.
3. **Chaining, branching and merging.** The branch and merge types decide
   how strongly sub-models depend on each other (Sec. 4.3).

### 5.3 The design process

The thesis proposes a process in which the q-terms serve as predictors of
model behaviour (Fig. 9.5):

1. Define the evidence: the data modalities and their groupings.
2. Define the modelling task and its metric, as a probability distribution
   or a quantity derived from one.
3. Create the model terminals: map evidence to inputs and outputs.
4. Formulate assumptions about how the modalities relate.
5. Compose the model from the library (Fig. 9.2) and predict its behaviour
   from the product of its terms.
6. Write and adapt the mixnet script.
7. Generate the Gibbs sampler.
8. Implement the target metric.
9. Evaluate on a test corpus.
10. Optimise and integrate for the target platform.

Steps 6, 7 and the likelihood part of step 9 are automated in this
repository: `models/*.mxn` → `./gradlew generateSamplers` →
`./gradlew evalModels`. Steps 1–5 and 8 remain design work.

### 5.4 Example: expert–tag–topic models

The case study of the thesis (Ch. 10) designs models that find experts from
documents with authors and tags. The design passes through three
structures.

**ETT1** extends ATM by an autonomous branch (E2A). The author's topic
distribution also generates topics for the document's tags
(`models/ett1.mxn`):

<!-- diagram:ett1 -->
```mermaid
flowchart LR
  t_m(("m"))
  eta{{"η[m]"}}
  theta("θ[x] | α")
  phi("φ[z] | β")
  psi("ψ[y] | γ")
  t_w(("w"))
  t_c(("c"))
  t_m -- "m [M]" --> eta
  eta -- "x [A]" --> theta
  eta -- "xc [A]" --> theta
  theta -- "z [K]" --> phi
  phi -- "w [V]" --> t_w
  theta -- "y [K]" --> psi
  psi -- "c [C]" --> t_c
```
<!-- /diagram -->

**ETT2** couples the tag to the word's topic (E3). It also confines the tag
to the tags of the document, with an observed node as a second parent of
the tag edge, a *parameter filter* (`models/ett2.mxn`):

<!-- diagram:ett2 -->
```mermaid
flowchart LR
  t_m(("m"))
  eta{{"η[m]"}}
  theta("θ[x] | α")
  phi("φ[z] | β")
  psi("ψ[z] | γ")
  tagset{{"tagset[m]"}}
  t_w(("w"))
  t_u(("u"))
  t_m -- "m [M]" --> eta
  eta -- "x [A]" --> theta
  theta -- "z [K]" --> phi
  phi -- "w [V]" --> t_w
  theta -- "z [K]" --> psi
  psi -- "u [C]" --> t_u
  t_m -- "m [M]" --> tagset
  tagset -- "u [C]" --> t_u
```
<!-- /diagram -->

**ETT3** treats authors and tags symmetrically, as two observed inputs whose
topics are interleaved in one topic–word node (C3); its diagram is in
Sec. 3.3.

In the thesis, the generated samplers for these models needed 85–224 lines
of manual code each. With node instances and observed candidate lists, the
re-created generator produces them from the scripts alone
(`papers/revival-2026.md`, Sec. 4.3).

## 6 Catalogue

All model scripts in `models/`, with the structures they use and whether
the generator supports them today.

| script | model | structures | sampler |
|---|---|---|---|
| `lda.mxn` | LDA (Blei et al. 2003) | N1, E1, C1A, C1B | generated |
| `pam4.mxn` | PAM, 4 levels (Li & McCallum 2006) | N1B, C2A | generated |
| `pam.mxn` | PAM, 5 levels | N1B, C2A | generated (2011 script) |
| `hpam.mxn`, `hpam2.mxn` | hierarchical PAM (Li et al. 2007) | C2C, E3 | generated (2011 scripts) |
| `atm.mxn` | author–topic model (Rosen-Zvi et al. 2004) | N2 | generated |
| `mmlda.mxn` | MM-LDA (Ramage et al. 2009) | E2A, two sequences | generated |
| `ett1.mxn` | expert–tag–topic 1 | N2, E2A | generated |
| `ett2.mxn` | expert–tag–topic 2 | N2, E3, filter | generated |
| `ett3.mxn` | expert–tag–topic 3 | N2, C3A | generated |
| `srcm.mxn` | simple relational component model (Sinkkonen et al. 2008) | E2, E3, C5 | generated (no data) |
| `ldcc.mxn` | latent Dirichlet co-clustering (Shafiei & Milios 2006) | N1B, E1S | generated |
| `bilda.mxn` | Bi-LDA (Porteous et al. 2008) | C2B, two roots | not yet |
| `slda.mxn` | supervised LDA (Blei & McAuliffe 2007) | N5B, E4 | not yet |

Diagrams of the remaining scripts:

<!-- diagram:pam -->
```mermaid
flowchart LR
  t_m(("m"))
  theta("θ[m] | α")
  thetax("θx[m,x] | γ[x]")
  thetay("θy[m,y] | δ[y]")
  phi("φ[z] | β")
  t_w(("w"))
  t_m -- "m [M]" --> theta
  t_m -- "m [M]" --> thetax
  theta -- "x [K]" --> thetax
  t_m -- "m [M]" --> thetay
  thetax -- "y [L]" --> thetay
  thetay -- "z [J]" --> phi
  phi -- "w [V]" --> t_w
```
<!-- /diagram -->

<!-- diagram:hpam -->
```mermaid
flowchart LR
  t_m(("m"))
  theta("θ[m] | α")
  thetax("θx[m,x] | αx[x]")
  zeta("ζ[x,y] | γ")
  phi("φ[k] | β (k = g(x,y,l))")
  t_w(("w"))
  t_m -- "m [M]" --> theta
  t_m -- "m [M]" --> thetax
  theta -- "x [X]" --> thetax
  theta -- "x [X]" --> zeta
  thetax -- "y [Y]" --> zeta
  theta -- "x [X]" --> phi
  thetax -- "y [Y]" --> phi
  zeta -- "l [L]" --> phi
  phi -- "w [V]" --> t_w
```
<!-- /diagram -->

## 7 Outlook

* **Coverage.** Scripts and generator support for N3, N4 and C4, which have
  no script yet, and for several roots and N5/E4, which have scripts.
* **The exact C3B weight** next to the C3A approximation.
* **Non-parametric nodes**, so that the ILDA sampler of TN2011/1 becomes a
  generated model.
* **Design support.** A tool that prints the w-term product and the
  likelihood of a script before generating code (step 5). The LaTeX renderer
  of the generator already prints the full conditional of each dependency
  group.

## References

* D. Blei, A. Ng and M. Jordan. Latent Dirichlet allocation. *JMLR* 3, 2003.
* D. Blei and J. McAuliffe. Supervised topic models. *NIPS* 2007.
* G. Heinrich. A generic approach to topic models. *ECML/PKDD* 2009.
* G. Heinrich. Typology of mixed-membership models: towards a design
  method. *ECML/PKDD* 2011 (Heinrich 2011b).
* G. Heinrich. *A generic approach to topic models and its application to
  virtual communities.* Dr.-Ing. thesis, Universität Leipzig, 2012. Ch. 4, 5,
  6, 9, App. C.
* W. Li and A. McCallum. Pachinko allocation. *ICML* 2006.
* W. Li, D. Blei and A. McCallum. Nonparametric Bayes pachinko allocation.
  *UAI* 2007.
* I. Porteous, E. Bart and M. Welling. Multi-HDP: a non-parametric Bayesian
  model for tensor factorization. *AAAI* 2008.
* D. Ramage, P. Heymann, C. Manning and H. Garcia-Molina. Clustering the
  tagged web. *WSDM* 2009.
* M. Rosen-Zvi, T. Griffiths, M. Steyvers and P. Smyth. The author-topic
  model for authors and documents. *UAI* 2004.
* M. Shafiei and E. Milios. Latent Dirichlet co-clustering. *ICDM* 2006.
* J. Sinkkonen, J. Parkkinen, J. Aukia and S. Kaski. A simple infinite topic
  mixture for rich graphs and relational data. *NIPS Workshop on Analyzing
  Graphs*, 2008.
* H. Wallach. *Structured topic models for language.* PhD thesis,
  University of Cambridge, 2008.
