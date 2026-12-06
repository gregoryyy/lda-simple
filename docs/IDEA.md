# IDEA: the Gibbs meta-sampler, re-created

This note gives the ideas behind `org.knowceans.mixnet`. Section 1 covers the
thesis, section 2 the re-creation and why it departs from the original
design, and section 3 the results.

Source: G. Heinrich, *A generic approach to topic models and its application
to virtual communities*, Dr.-Ing. thesis, Universität Leipzig, 2012. Ch. 4
covers mixture networks (networks of mixed membership, NoMMs), Ch. 6 Gibbs
sampling in mixture networks, and App. C
implementation details. Earlier version: *A generic approach to topic models*,
ECML PKDD 2009.

## 1 The idea in the thesis

### 1.1 Networks of mixed membership (Ch. 4)

Most discrete topic models share one building block: a **mixture node**, a
set of Dirichlet–multinomial components. For every token, a node

1. receives the values of its **input edges**, the parents, such as the document `m` or a topic `x`,
2. selects a **component** `k = g(parents)`, and
3. draws the value of its **output edge** from that component.

The output is a hidden variable (a topic) or the observed word. A model is a
directed network of such nodes. Each node `θ_k ~ Dir(α_j)` can group its
hyperparameters, `j = f(parents)`. The nodes are connected by discrete edges
and repeated over a **token sequence** (`m, n`). This is a *mixture network*
(the thesis's *network of mixed membership*, NoMM). LDA is the two-node
chain `m → θ → z → φ → w`. PAM, hPAM, the author-topic model and LDCC are
small variations.

The thesis classifies the local structures:

* nodes N1/N2: Dirichlet prior or observed parameters
* edges E1–E3: single, independent branches, coupled children
* component selection C1–C5: by one parent, by several parents, merged inputs,
  user-defined selectors, coupled nodes

### 1.2 Generic Gibbs sampling (Ch. 6)

Every node is Dirichlet–multinomial, so all parameters can be integrated out.
The **full conditional** of a hidden edge (or of a group of dependent hidden
edges sampled together) is a product over the nodes it touches (6.5):

```
p(h_i = h | rest)  ∝  ∏_{nodes ℓ}  (n_{k,t}^{¬i} + α_{j,t}) / (Σ_t n_{k,t}^{¬i} + Σ_t α_{j,t})
```

Here `k`, `j` and `t` are the node's component, hyperparameter group and
output value, evaluated for the candidate value `h`. A denominator is dropped
when its component does not depend on the edge being sampled. In query mode
(6.10), nodes shared across documents (*topic nodes*) contribute their fixed
estimated parameters `φ_{k,t}` instead of counts. The rest is also generic:

* parameter estimates (6.9)
* hyperparameter estimates (6.7/6.8), by Minka's fixed point
* the likelihood of test data, marginalised over all hidden edges (6.11)

Fig. 6.1 is the generic algorithm:

1. Initialise randomly.
2. Per token, decrement the counts, compute the weights, sample, assign and
   increment.
3. Estimate hyperparameters.
4. Repeat.

### 1.3 The meta-sampler (Ch. 6.3, App. C)

The thesis implemented this as a **code generator**, the "Gibbs meta-sampler"
`MixNetKernelGenerator`. Its pipeline:

1. Parse a mixture-network script (`.mxn`, grammar in Fig. C.2): preferences, nodes,
   sequences, edges, network lines, and custom selector code.
2. Build a mixture-network object model (Fig. 6.4), classify every structure after the
   typology, and form the dependency groups (rules of Sec. 4.5.1).
3. Ask **facets** for code fragments for every element in its context. In the
   original, facets are string templates whose result depends on where they
   are called from ("function contextualisation", App. C.2.1).
4. Emit one Java class with a fixed set of functions (Fig. 6.5): main,
   constructor, init, initq, run, runq, estAlpha, ppx, plus optional
   checkState.

The preferences (App. C.2.2) select variants:

* `indepSamplers`: one Gibbs step per hidden edge instead of joint blocks
* `fastParallel` / `syncMode`: a document-parallel kernel
* `directAssign`, `correctSamples`, `checkState`, `makeLatex`
* naming: `nameSuffix`
* `runModel`: compile and run immediately
* `code@location` sections: inject user code into the generated class

## 2 The re-creation (2026)

The user's brief: use the options of the thesis, but do not be bound by its
design. Use a general **AST-based** approach, possibly functional.

### 2.1 Pipeline of pure functions

```
text ──ScriptParser──▶ Script ──Analyzer──▶ MixNet ──SamplerGenerator──▶ Decl.Unit ──JavaRenderer──▶ Java
        (syntax)              (semantics)          (inference engine)        (target AST)
```

Every stage is a function from immutable values to immutable values. All
data types are Java 21 **records** and **sealed interfaces**, so the
compiler checks that every transformation is total (pattern-matching
`switch`).

| package | role | key types |
|---|---|---|
| `spec` | syntax: parser of the `.mxn` language and of index expressions | `Script`, `ExprParser`, `ScriptParser` |
| `model` | semantics: name resolution, typology classification, structural checks, dependency groups (union-find) | `MixNet`, `Analyzer` |
| `ir` | target language: expression and statement AST, combinators, renderer | `Expr`, `Stmt`, `Decl`, `Build`, `JavaRenderer` |
| `gen` | inference engine: facets, context, sampler assembly | `Facets`, `Ctx`, `SelectorCode`, `SamplerGenerator`, `Latex` |
| `eval` | equivalence checks against reference samplers | `Compare` |

### 2.2 Departures from the original design

* **The AST replaces string templates.** Facets return `Expr`/`Stmt` trees,
  not text, so code fragments compose without breaking syntax:
  * `Facets.factor` gives the numerator and denominator of one node's factor.
  * `Facets.weight` folds the factors into a left-associative product.
  * `Facets.update` gives the count increments and decrements.
  * `Facets.select` gives the component and group selectors.
  * `Facets.estimate` gives the parameter estimate loops.

  Pretty-printing, parenthesisation by operator precedence and line wrapping
  live in one place, the renderer. Left associativity keeps the
  floating-point evaluation order of hand-written samplers, so results are
  identical bit for bit.
* **Context is an explicit value.** The thesis's "function
  contextualisation" (facet results depend on the caller) becomes an
  immutable record, `Ctx(phase, location, bound, parallel)`.
  * `phase`: training or query data. It decides `nmz` vs. `nmzq`, and counts
    vs. fixed `φ` for topic nodes.
  * `location`: the function being generated.
  * `bound`: an environment of edge → value bindings.

  Inside the weight loop an edge `z` is bound to the candidate `hz`.
  Elsewhere it reads the token `z[m][n]`. Binding is a pure `Ctx.bind`. Loops
  over edge values are a higher-order function: `Facets.forAll(edges, ctx,
  body: Ctx → List<Stmt>)`.
* **Selector code is a token stream.** User-defined component selectors stay
  Java snippets, as in the thesis, but they are tokenised. Edge names are
  rewritten per context (`x` → `hx` or `x[m][n]`) by identifier token, never
  inside strings or comments. `IDLE` and the `[x,y]` shorthand are expanded
  the same way.
* **Structural rules live in the analyser, not in the templates.**
  * The component index of a node determines its kind: sequence (document)
    node or topic node.
  * Its hyperparameter shape is scalar, vector or grouped.
  * Union-find over "a node selects with one hidden edge and emits another,
    or selects with several" gives the jointly sampled dependency groups
    (Sec. 4.5.1).
  * Structures not supported yet (several roots, N5) are rejected with
    their code instead of producing wrong code.
* **Query-stateless edges, derived as a rule.** The 2011 query samplers never
  stored HPAM1's level edge `l`. The generalisation: in query mode, an edge
  touched only by topic nodes (fixed parameters), which touch no edge outside
  its group, is sampled jointly but neither initialised nor stored.
* **The hyperparameter estimator is a runtime library.** `DirichletMap`
  provides the symmetric, vector and grouped fixed-point estimators (6.7/6.8)
  instead of inlined code. The generated `estAlpha` only builds the grouping
  map `k → j` with the node's selectors.
* **In-memory compilation.** `runModel` and the tests compile generated
  classes with `javax.tools` into a private class loader, without touching
  disk.

### 2.3 One rule for E2, C3 and C5: node instances

The 2011 generator needed manual adjustments for observed parameters,
branching and merged inputs (Fig. 6.6, column "Man. adjustment"). The
re-creation covers them with one rule. A **node instance** is one network
line with one output. Instances of the same parameter share their count
statistics and hyperparameter:

* E2, autonomous branches: `m >> theta | alpha >> x, y` gives two
  instances of θ, one per output.
* E2A: `x >> theta | alpha >> z` and `xc >> theta | alpha >> y` (ETT1) are
  two instances of θ with different inputs.
* C5, coupled nodes: with `phi == phi2`, the instances of `phi2` become
  instances of `phi`.
* C3, merged inputs: `zx >> phi | beta >> w` and `zu >> phi | beta >> w`
  (ETT3) are two instances that emit the same edge. Each contributes its
  factor and its counts. This is the C3A approximation (10.14), and it lets
  the sampler split into `{x, zx}` and `{u, zu}` (10.15).

Everything else follows from the existing machinery:

* The full conditional of a group is the product over the instances it
  touches.
* The dependency groups come from union-find over instances.
* Updates and recounts are per instance; declarations, estimation and
  `estAlpha` are per primary instance.

An **observed node** (N2) has no prior and no counts. Its sparse values,
such as the authors a_m of a document, are the candidate list of its output
edge. The kernel loops `for ix < eta[m].length: hx = eta[m][ix]`, and the
uniform weight 1/|a_m| cancels. If the edge also has a Dirichlet parent, the
observed node acts as a **filter**: ETT2's tag `u ∈ c_m` is weighted by
`ψ_{z,u}`. **Several sequences** (words and tags) share the document loop,
and their side data is read from `<corpus>.<suffix>` and aligned with the
training/test split.

### 2.4 What a generated sampler looks like

For PAM5 (`models/pam.mxn`), `x`, `y` and `z` form one dependency group, and
the generated kernel is:

```java
// decrement counts
nmx[m][hx]--; nmxsum[m]--; mxsel = m * K + hx; nmxy[mxsel][hy]--; ...
// compute weights   (+ LaTeX of the full conditional as a comment)
for (hx = 0; hx < K; hx++) for (hy = 0; hy < L; hy++) for (hz = 0; hz < J; hz++) {
    mxsel = m * K + hx; mysel = m * L + hy;
    pp[hx][hy][hz] = (nmx[m][hx] + alpha) * (nmxy[mxsel][hy] + gamma[hx][hy]) / (nmxysum[mxsel] + gammasum[hx])
        * (nmyz[mysel][hz] + delta[hy][hz]) / (nmyzsum[mysel] + deltasum[hy]) * (nzw[hz][tw] + beta) / (nzwsum[hz] + betasum);
    psum += pp[hx][hy][hz];
}
// sample (labelled break out of the joint loops), assign, increment
```

This is the same code the 2011 generator produced, which is why the two are
identical bit for bit.

## 3 Results

* The five serial 2011 samplers, PAM5, PAM5i, HPAM1, HPAM2 and HPAM2i, are
  regenerated from their published scripts and identical bit for bit. HPAM1
  needs a fix to a 2011 constructor defect (`gammasum` computed before the
  constant `L`).
* The hand-written `LdaGibbs` is reproduced bit for bit from a script of
  about 15 lines (`models/lda.mxn`).
* New models need only a script. `pam4.mxn` (PAM4 with grouped
  hyperparameters) is an example.
* For all 5 models × {joint, independent} × {serial, parallel} × {plain,
  correctSamples}, the generated samplers compile, keep their counts
  consistent with the Markov state through hyperparameter estimation
  (`checkState`), and give finite perplexities (`GeneratorTest`).
* With node instances, observed nodes and several sequences, ATM, MM-LDA,
  ETT1, ETT2, ETT3 and SRCM generate from scripts alone, with no manual
  adjustment. With sub-sequences, so does LDCC (the thesis needed 151 lines
  of manual "sequence nesting" for it, Fig. 6.6). The first five run on NIPS with its author and label data;
  [MODELS.md](MODELS.md) lists all models.
* The comparison exposed defects in the 2011 samplers: a shadowed iteration
  counter, so hyperparameters were never estimated, and the latent errors
  behind it. They are fixed in a separate commit after the verbatim
  originals.

See `eval/results/` for numbers and [TODO.md](TODO.md) for what is missing.
