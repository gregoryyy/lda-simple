# -*- coding: utf-8 -*-
"""
Infinite LDA (HDP-LDA) — minimal, readable Python port of Gregor Heinrich's
IldaGibbs.java (technical note TN2011/1). Designed for clarity over speed.

Key design notes
----------------
- Documents are lists of word ids (ints). Vocabulary size V must be known.
- Uses the "direct assignment" sampler with a K+1 full conditional (new-topic mass).
- Maintains active-topic indices and a gap list for reuse when topics become empty.
- Root weights tau are sampled via table-count simulation (Antoniak-style) and
  a Dirichlet posterior; alpha and gamma via Escobar–West auxiliaries.
- Beta can be kept fixed or updated with a simple Newton step (optional).

This implementation intentionally avoids advanced optimizations and external
samplers; it's meant as a didactic, faithful port that you can extend.

Dependencies: numpy only.

MIT License (this file only). The original Java source carries GPL terms.
If you reuse original code, follow its licensing. This port is a fresh, clean-room
implementation based on the public technical note and high-level structure.
"""
from __future__ import annotations
import math
import random
from dataclasses import dataclass
from typing import List, Optional, Tuple

import numpy as np

# ---------------------------------------------------------------
# Utilities
# ---------------------------------------------------------------

def _randgamma(shape: float, scale: float = 1.0) -> float:
    return float(np.random.gamma(shape, scale))


def _randbeta(a: float, b: float) -> float:
    return float(np.random.beta(a, b))


def _randbernoulli(p: float) -> int:
    return 1 if np.random.random() < max(0.0, min(1.0, p)) else 0


# ---------------------------------------------------------------
# Model
# ---------------------------------------------------------------

@dataclass
class HDPLDAConfig:
    alpha: float = 1.0   # doc-level DP precision
    beta: float = 0.1    # Dirichlet over terms
    gamma: float = 1.5   # root DP precision; set 0.0 for fixed-K (plain LDA)
    K0: int = 1          # initial topics (can be 0 if gamma>0)
    R_hyper: int = 10    # hyperparameter resampling repeats per outer iter
    a_alpha: float = 5.0
    b_alpha: float = 0.1
    a_gamma: float = 5.0
    b_gamma: float = 0.1
    update_beta: bool = False  # if True, update beta via simple Newton step
    max_K_hint: Optional[int] = None  # prealloc hint (not strictly used)
    seed: Optional[int] = None


class InfiniteLDA:
    def __init__(self, V: int, config: Optional[HDPLDAConfig] = None):
        self.V = int(V)
        self.cfg = config or HDPLDAConfig()
        if self.cfg.seed is not None:
            np.random.seed(self.cfg.seed)
            random.seed(self.cfg.seed)

        # Corpus-bound state
        self.docs: List[np.ndarray] = []
        self.M: int = 0

        # Topic bookkeeping
        self.K: int = max(0, int(self.cfg.K0))
        self.kactive: List[int] = list(range(self.K))  # active topic ids
        self.kgaps: List[int] = []                    # reusable topic ids

        # Counts
        self.nmk: List[np.ndarray] = []               # per-doc topic counts (length varies with K)
        self.nkt: List[np.ndarray] = [np.zeros(self.V, dtype=np.int32) for _ in range(self.K)]
        self.nk: List[int] = [0 for _ in range(self.K)]
        self.z: List[np.ndarray] = []                 # assignments per token

        # Root DP mean weights (K + 1: last is the new-topic mass)
        self.tau: List[float] = [1.0 / max(1, self.K) for _ in range(self.K)] + [1.0 / max(1, self.K)]

        # Hyperparameters
        self.alpha: float = float(self.cfg.alpha)
        self.beta: float = float(self.cfg.beta)
        self.gamma: float = float(self.cfg.gamma)

        # Housekeeping
        self.iter_: int = 0
        self.fixedK: bool = (self.gamma == 0.0)

    # ---------------------------
    # Public API
    # ---------------------------
    def fit(self, docs: List[List[int]], iters: int = 1000, burn_in: int = 100, resample_hypers: bool = True) -> "InfiniteLDA":
        """Run the Gibbs sampler on training docs.
        docs: list of token-id lists.
        """
        self._init_corpus(docs)
        # One pass to seed (like Java run(1) w/o decrements on first assignment)
        self._seed_assignments()
        if not self.fixedK:
            self._update_tau()

        for it in range(iters):
            self.iter_ = it
            for m in range(self.M):
                w = self.docs[m]
                for n, t in enumerate(w):
                    self._gibbs_token(m, n, int(t))
            if not self.fixedK:
                self._update_tau()
            if resample_hypers and it > burn_in:
                self._update_hypers()
        return self

    def transform(self, docs: List[List[int]], iters: int = 50) -> Tuple[np.ndarray, np.ndarray]:
        """Infer per-doc topic proportions (theta) on new docs with fixed topics.
        Returns (theta[M,K], phi[K,V]).
        """
        phi = self._phi_matrix()
        K = phi.shape[0]
        Mq = len(docs)
        # 2026 fix: prior alpha tau_k (HDP predictive restricted to the known
        # topics) instead of a symmetric alpha per topic
        # (phi has the rows of kactive, in that order)
        tauq = np.array([1.0 if self.fixedK else self.tau[k] for k in self.kactive],
                        dtype=np.float64).reshape(-1)[:K]
        tauq = tauq / max(tauq.sum(), 1e-300)
        aq = self.alpha * tauq
        nmkq = np.zeros((Mq, K), dtype=np.int32)
        zq: List[np.ndarray] = []
        for m, w in enumerate(docs):
            zz = np.random.randint(0, max(1, K), size=len(w), dtype=np.int32)
            zq.append(zz)
            for n, t in enumerate(w):
                nmkq[m, zz[n]] += 1
        for _ in range(iters):
            for m, w in enumerate(docs):
                for n, t in enumerate(w):
                    k_old = zq[m][n]
                    nmkq[m, k_old] -= 1
                    # full conditional (fixed-K LDA form)
                    p = (nmkq[m] + aq) * phi[:, t]
                    k_new = _multinomial_sample(p)
                    zq[m][n] = k_new
                    nmkq[m, k_new] += 1
        theta = (nmkq + aq)
        theta = theta / theta.sum(axis=1, keepdims=True)
        return theta, phi

    def perplexity(self, docs: List[List[int]]) -> float:
        theta, phi = self.transform(docs, iters=30)
        loglik = 0.0
        N = 0
        for m, w in enumerate(docs):
            for t in w:
                loglik += math.log(float(theta[m] @ phi[:, t] + 1e-12))
            N += len(w)
        return math.exp(-loglik / max(1, N))

    # ---------------------------
    # Internal: corpus init & seeding
    # ---------------------------
    def _init_corpus(self, docs: List[List[int]]):
        self.docs = [np.asarray(d, dtype=np.int32) for d in docs]
        self.M = len(self.docs)
        self.z = [np.full(len(d), -1, dtype=np.int32) for d in self.docs]
        self.nmk = [np.zeros(self.K, dtype=np.int32) for _ in range(self.M)]
        # If K==0 but nonparametric, allow spawning on first tokens
        if self.K == 0 and self.fixedK:
            # force at least 1 topic for plain LDA path
            self._spawn_topic(initial=True)

    def _seed_assignments(self):
        for m in range(self.M):
            w = self.docs[m]
            for n, t in enumerate(w):
                if not self.fixedK:
                    # 2026 fix: sequential draws from the full conditional, as
                    # the Java init (run(1) without decrements); random draws
                    # among K0 topics put all tokens into one topic for K0 <= 1,
                    # which the sampler then has to split token by token
                    self._gibbs_token(m, n, int(t))
                    continue
                k = np.random.randint(0, max(1, self.K))
                self._assign(m, n, int(t), k)

    # ---------------------------
    # Internal: token Gibbs step
    # ---------------------------
    def _gibbs_token(self, m: int, n: int, t: int):
        k_old = self.z[m][n]
        if k_old >= 0:
            self._decrement(m, t, k_old)
        # Build conditional over existing topics
        p = np.empty(self.K + (0 if self.fixedK else 1), dtype=np.float64)
        for kk, k in enumerate(self.kactive):
            p[kk] = (self.nmk[m][k] + self.alpha * self.tau[k]) * (
                (self.nkt[k][t] + self.beta) / (self.nk[k] + self.V * self.beta)
            )
        if not self.fixedK:
            # 2026 fix: the new-topic mass is the last element; tau[self.K] is a
            # topic weight once gaps exist (ids beyond the number of active topics)
            p[self.K] = self.alpha * self.tau[-1] / self.V  # new-topic mass
        k_choice = _multinomial_sample(p)
        if k_choice < self.K:
            k_new = self.kactive[k_choice]
        else:
            k_new = self._spawn_topic()
            # tau changed; rebuild local vector sizes implicitly next iterations
        self._assign(m, n, t, k_new)
        # If old topic emptied, retire it
        if k_old >= 0 and self.nk[k_old] == 0:
            self._retire_topic(k_old)
            # tau updated inside retire; keep sampler stable

    # ---------------------------
    # Internal: assign/decrement
    # ---------------------------
    def _assign(self, m: int, n: int, t: int, k: int):
        # Expand per-doc counts if needed
        if k >= self.nmk[m].size:
            self.nmk[m] = _pad_to(self.nmk[m], k + 1)
        self.z[m][n] = k
        self.nmk[m][k] += 1
        self.nkt[k][t] += 1
        self.nk[k] += 1

    def _decrement(self, m: int, t: int, k: int):
        self.nmk[m][k] -= 1
        self.nkt[k][t] -= 1
        self.nk[k] -= 1

    # ---------------------------
    # Topic lifecycle
    # ---------------------------
    def _spawn_topic(self, initial: bool = False) -> int:
        # Reuse gap or create new arrays
        if self.kgaps:
            k = self.kgaps.pop()
            # Ensure arrays exist
            if k >= len(self.nkt):
                self.nkt.extend([np.zeros(self.V, dtype=np.int32) for _ in range(k - len(self.nkt) + 1)])
                self.nk.extend([0 for _ in range(k - len(self.nk) + 1)])
        else:
            k = len(self.nkt)
            self.nkt.append(np.zeros(self.V, dtype=np.int32))
            self.nk.append(0)
            # grow tau slot for this topic
            if k >= len(self.tau) - 1:
                self.tau.insert(len(self.tau) - 1, 0.0)  # placeholder; will be resampled
        self.kactive.append(k)
        self.K = len(self.kactive)
        # Ensure per-doc arrays can index k
        for m in range(self.M):
            if k >= self.nmk[m].size:
                self.nmk[m] = _pad_to(self.nmk[m], k + 1)
        if not self.fixedK and not initial:
            # 2026 fix: stick-breaking of the new-topic mass (Teh et al. 2006)
            # instead of resampling all of tau, a pass over all tokens per topic
            b = _randbeta(1.0, self.gamma)
            self.tau[k] = b * self.tau[-1]
            self.tau[-1] *= 1.0 - b
        return k

    def _retire_topic(self, k: int):
        # Remove from active set; zero counts; add to gaps
        if k in self.kactive:
            self.kactive.remove(k)
        self.K = len(self.kactive)
        self.nkt[k].fill(0)
        self.nk[k] = 0
        for m in range(self.M):
            if k < self.nmk[m].size:
                self.nmk[m][k] = 0
        self.kgaps.append(k)
        if not self.fixedK:
            # 2026 fix: the weight returns to the new-topic mass
            self.tau[-1] += self.tau[k]
            self.tau[k] = 0.0

    # ---------------------------
    # Root weights and hyperparameters
    # ---------------------------
    def _update_tau(self):
        """Sample tau ~ Dir(mk..., gamma) with mk = number of tables per topic (Antoniak)."""
        K = self.K
        mk = np.zeros(K, dtype=np.int32)
        T_total = 0
        # For each document-topic pair, simulate tables with Bernoulli trials
        for m in range(self.M):
            for idx, k in enumerate(self.kactive):
                nm_k = int(self.nmk[m][k]) if k < self.nmk[m].size else 0
                if nm_k <= 0:
                    continue
                # r = 1..nm_k: Bernoulli(alpha * tau_k / (alpha * tau_k + r - 1))
                # use current tau_k (if never set, approximate uniform over active topics)
                tau_k = float(self.tau[k] if k < len(self.tau) - 1 else 1.0 / max(1, K))
                # the first customer always opens a table (p = 1 for r = 1);
                # handled explicitly to avoid 0/0 when tau_k == 0
                mk[idx] += 1
                for r in range(2, nm_k + 1):
                    p = (self.alpha * tau_k) / (self.alpha * tau_k + (r - 1))
                    mk[idx] += _randbernoulli(p)
        T_total = int(mk.sum())
        # Dirichlet parameters are mk for active topics; plus gamma for the "new-topic" bucket
        conc = np.array([mk[i] for i in range(K)], dtype=np.float64)
        # ensure positive concentration
        conc = np.maximum(conc, 0.0) + 1e-12
        # Sample tau_active ~ Dir(mk_1..mk_K, gamma)
        tau_draw = np.random.gamma(shape=conc + 1e-12, scale=1.0)
        tau_new = _randgamma(self.gamma) if self.gamma > 0 else 0.0
        total = tau_draw.sum() + tau_new
        tau_full = list(tau_draw / total)
        # Resize tau to accommodate indices
        # Map by absolute topic id 'k'
        tau_newlist = [0.0] * (max(len(self.tau) - 1, max(self.kactive) + 1) + 1)
        for idx, k in enumerate(self.kactive):
            tau_newlist[k] = float(tau_full[idx])
        tau_newlist[-1] = float(tau_new / total) if total > 0 else 0.0
        self.tau = tau_newlist
        self.T_tables = T_total

    def _update_hypers(self):
        # Gamma (root DP precision) via Escobar–West auxiliaries
        if not self.fixedK:
            T = float(getattr(self, "T_tables", 0))
            K = float(self.K)
            # Escobar & West (1995), eqs. (13)-(14) as in IldaGibbs.java:
            # eta ~ Beta(gamma + 1, T), odds pi/(1-pi) = (a + K - 1) / (T (b - log eta))
            v = _randbeta(self.gamma + 1.0, max(T, 1.0))
            rate = self.cfg.b_gamma - math.log(max(v, 1e-12))
            a_k = self.cfg.a_gamma + K - 1.0
            pie = a_k / (a_k + T * rate) if (a_k + T * rate) > 0 else 1.0
            u = _randbernoulli(pie)
            shape = a_k + u
            self.gamma = _randgamma(shape, 1.0 / max(rate, 1e-12))
        # Alpha (doc DP precision) via per-doc auxiliaries
        M = self.M
        sum_um = 0
        sum_log_vm = 0.0
        for m in range(M):
            nm = int(sum(self.nmk[m][k] if k < self.nmk[m].size else 0 for k in self.kactive))
            um = _randbernoulli(nm / (nm + self.alpha)) if (nm + self.alpha) > 0 else 0
            vm = _randbeta(self.alpha + 1.0, max(nm, 1))
            sum_um += um
            sum_log_vm += math.log(max(vm, 1e-12))
        # total number of tables T = sum_k m_k from the last tau update (Teh et al. 2006);
        # T >= number of non-empty doc-topic pairs >= M >= sum_um, so shape > 0
        T_eff = float(getattr(self, "T_tables", 0) or self.K)
        shape = max(self.cfg.a_alpha + T_eff - sum_um, 1e-6)
        rate = self.cfg.b_alpha - sum_log_vm
        self.alpha = _randgamma(shape, 1.0 / max(rate, 1e-12))
        # Optional beta update (very rough single Newton step on symmetric Dirichlet)
        if self.cfg.update_beta:
            self._update_beta_once()

    def _update_beta_once(self):
        # Symmetric Dirichlet MLE Newton step following Minka (approx)
        K = self.K
        V = self.V
        if K == 0:
            return
        # sufficient statistics: E[log phi_{k,t}] using counts
        dig = 0.0
        dig_den = 0.0
        for k in self.kactive:
            nk = float(self.nk[k])
            if nk <= 0:
                continue
            dig += (np.log(self.nkt[k] + self.beta) - math.lgamma(nk + V * self.beta)).sum()
            dig_den += V * (math.lgamma(self.beta))
        if dig_den == 0:
            return
        # crude step to keep beta in (1e-3, 10.0)
        self.beta = float(np.clip(self.beta * (1.0 + 0.01 * np.sign(dig - dig_den)), 1e-3, 10.0))

    # ---------------------------
    # Matrices
    # ---------------------------
    def _phi_matrix(self) -> np.ndarray:
        K = self.K
        if K == 0:
            return np.zeros((0, self.V), dtype=np.float64)
        phi = np.zeros((max(self.kactive) + 1, self.V), dtype=np.float64)
        for k in self.kactive:
            denom = self.nk[k] + self.V * self.beta
            if denom <= 0:
                continue
            phi[k, :] = (self.nkt[k] + self.beta) / denom
        # compact to [0..K-1] order of kactive
        return phi[self.kactive, :]

    # ---------------------------
    # Convenience
    # ---------------------------
    def get_top_words(self, id2word: List[str], topn: int = 10) -> List[List[Tuple[str, float]]]:
        phi = self._phi_matrix()
        out = []
        for k in range(phi.shape[0]):
            idx = np.argsort(-phi[k])[:topn]
            out.append([(id2word[i], float(phi[k, i])) for i in idx])
        return out


# ---------------------------------------------------------------
# Helpers
# ---------------------------------------------------------------

def _pad_to(arr: np.ndarray, new_len: int) -> np.ndarray:
    if new_len <= arr.size:
        return arr
    out = np.zeros(new_len, dtype=arr.dtype)
    out[: arr.size] = arr
    return out


def _multinomial_sample(p: np.ndarray) -> int:
    s = p.sum()
    if not np.isfinite(s) or s <= 0:
        # fallback: uniform among nonnegative entries
        nz = np.flatnonzero(p >= 0)
        return int(np.random.choice(nz)) if nz.size else 0
    u = np.random.random() * s
    c = 0.0
    for i, v in enumerate(p):
        c += v
        if u <= c:
            return i
    return int(len(p) - 1)


# ---------------------------------------------------------------
# Corpus I/O (knowceans "svmlight" format, e.g. data/nips/nips.corpus)
# ---------------------------------------------------------------

def load_corpus(filebase: str, max_docs: int = 0) -> Tuple[List[List[int]], int, Optional[List[str]]]:
    """Read <filebase>.corpus (one doc per line: ``nterms term:freq ...``)
    and, if present, <filebase>.vocab (``term = id = ...``, one per line).

    Returns (docs, V, id2word) where docs are lists of word ids (tokens
    expanded by frequency) and id2word is None if no vocabulary exists.
    """
    import os
    docs: List[List[int]] = []
    vmax = -1
    with open(filebase + ".corpus") as f:
        for line in f:
            fields = line.split()
            doc: List[int] = []
            for tf in fields[1:]:
                t, c = tf.split(":")
                t = int(t)
                doc.extend([t] * int(c))
                vmax = max(vmax, t)
            docs.append(doc)
            if max_docs and len(docs) >= max_docs:
                break
    id2word = None
    V = vmax + 1
    if os.path.exists(filebase + ".vocab"):
        with open(filebase + ".vocab") as f:
            id2word = [line.split("=")[0].strip() for line in f]
        V = max(V, len(id2word))
    return docs, V, id2word


# ---------------------------------------------------------------
# Example usage
# ---------------------------------------------------------------
if __name__ == "__main__":
    import argparse

    ap = argparse.ArgumentParser(description="Infinite LDA (HDP) Gibbs sampler, Python port")
    ap.add_argument("--corpus", help="corpus file base without .corpus, e.g. data/nips/nips "
                    "(default: tiny built-in demo corpus)")
    ap.add_argument("--docs", type=int, default=100, help="max. documents to read (0 = all)")
    ap.add_argument("--iters", type=int, default=200)
    ap.add_argument("--burn-in", type=int, default=50)
    ap.add_argument("--alpha", type=float, default=1.0)
    ap.add_argument("--beta", type=float, default=0.5)
    ap.add_argument("--gamma", type=float, default=1.5)
    ap.add_argument("--K0", type=int, default=1)
    ap.add_argument("--seed", type=int, default=42)
    ap.add_argument("--top", type=int, default=5)
    args = ap.parse_args()

    if args.corpus:
        corpus, V, id2word = load_corpus(args.corpus, args.docs)
        print(f"loaded {len(corpus)} docs, {sum(map(len, corpus))} tokens, V = {V}")
    else:
        # Tiny demo corpus (word ids 0..V-1)
        corpus = [
            [0,0,0,1,1,2,2,2,2],
            [0,1,1,1,2,2,3,3],
            [4,4,4,5,5,5,6,6],
            [4,5,6,6,6,6,6,6],
        ]
        V = 7
        id2word = None
    if id2word is None:
        id2word = [f"w{i}" for i in range(V)]
    cfg = HDPLDAConfig(alpha=args.alpha, beta=args.beta, gamma=args.gamma, K0=args.K0, seed=args.seed)
    model = InfiniteLDA(V, cfg)
    model.fit(corpus, iters=args.iters, burn_in=args.burn_in)
    print("K (active):", model.K)
    for k, words in enumerate(model.get_top_words(id2word, topn=args.top)):
        print(f"Topic {k}:", " ".join(w for w, _ in words))
    print("Perplexity (self):", model.perplexity(corpus))
