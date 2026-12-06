#!/usr/bin/env python3
"""Synthetic corpus with segment structure, drawn from the LDCC model
(latent Dirichlet co-clustering, Shafiei & Milios 2006; Heinrich 2012,
Fig. 4.5(c)), for testing samplers of models with sub-sequences (E1S).

Usage: python3 data/synthetic/ldcc.py [out base, default data/synthetic/ldcc]

Generative process (fixed seed):
  * K = 10 word topics; topic k is uniform over its own block of V/K = 10 terms
    (V = 100), mixed with 5 % uniform noise over all terms;
  * L = 5 segment topics; segment topic y has the word-topic hyperparameters
    alpha_y = 2 on topics 2y and 2y+1 and 0.05 on all others;
  * M = 400 documents, each with theta_m ~ Dir(0.3) over the segment topics,
    S_m in [3, 8] segments of N in [20, 60] words;
  * per segment: y ~ theta_m, theta_{m,s} ~ Dir(alpha_y), per word
    z ~ theta_{m,s}, w ~ phi_z.

Writes <base>.corpus in the paragraph format of NumCorpus (per document one
line that repeats "nterms term:count ..." per segment) and <base>.segtopics
with the true segment topics, one line per document.
"""
import random
import sys

base = sys.argv[1] if len(sys.argv) > 1 else "data/synthetic/ldcc"
rnd = random.Random(4711)
K, L, V, M = 10, 5, 100, 400
B = V // K


def dirichlet(a):
    g = [rnd.gammavariate(x, 1.0) for x in a]
    s = sum(g)
    return [x / s for x in g]


def draw(p):
    u, c = rnd.random(), 0.0
    for i, x in enumerate(p):
        c += x
        if u <= c:
            return i
    return len(p) - 1


phi = [[0.95 * (1.0 / B if k * B <= v < (k + 1) * B else 0.0) + 0.05 / V for v in range(V)] for k in range(K)]
alpha = [[2.0 if k in (2 * y, 2 * y + 1) else 0.05 for k in range(K)] for y in range(L)]
lines, truth = [], []
for m in range(M):
    theta = dirichlet([0.3] * L)
    segs, ys = [], []
    for s in range(rnd.randint(3, 8)):
        y = draw(theta)
        th = dirichlet(alpha[y])
        counts = {}
        for n in range(rnd.randint(20, 60)):
            w = draw(phi[draw(th)])
            counts[w] = counts.get(w, 0) + 1
        segs.append(f"{len(counts)} " + " ".join(f"{t}:{c}" for t, c in sorted(counts.items())))
        ys.append(str(y))
    lines.append(" ".join(segs))
    truth.append(" ".join(ys))
with open(base + ".corpus", "w") as f:
    f.write("\n".join(lines) + "\n")
with open(base + ".segtopics", "w") as f:
    f.write("\n".join(truth) + "\n")
print(f"{M} documents, {sum(len(t.split()) for t in truth)} segments -> {base}.corpus")
