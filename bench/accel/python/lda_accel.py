"""(C) 2026, lda-simple revival. GPL v3.

LDA kernels in Python for the acceleration study (bench/accel). The same
collapsed Gibbs kernel as AccelBench.java, lda.c and main.rs, plus two
algorithms that suit array hardware (SIMD, GPU) because their updates are
parallel over all tokens:

  pure      collapsed Gibbs, Python loops (time on a few documents)
  numpy     collapsed Gibbs, NumPy over the K topics per token
  numba     collapsed Gibbs, compiled by numba (the flat kernel)
  blocked   uncollapsed ("blocked") Gibbs in PyTorch: theta and phi drawn
            from their Dirichlet conditionals, then all z in parallel
  cvb0      CVB0 (Asuncion et al. 2009), batch form in PyTorch over the
            distinct (document, term) pairs, deterministic

Usage: python lda_accel.py variant K iterations [corpus [docs [device]]]

The torch variants run on a GPU unchanged with device "cuda". Prints the
seconds per iteration (median after the first two) and log p(w | z) per
token (for cvb0, of the expected counts).
"""
import math
import os
import sys
import time

import numpy as np


def read(file, maxdocs=0):
    docs, pairs = [], []
    with open(file) as f:
        for m, line in enumerate(f):
            if maxdocs and m >= maxdocs:
                break
            tt, cc = [], []
            for x in line.split()[1:]:
                t, c = x.split(":")
                tt.append(int(t))
                cc.append(int(c))
            docs.append(np.repeat(np.array(tt, dtype=np.int32), cc))
            pairs.append((m, tt, cc))
    return docs, pairs


def lgamma_arr(x):
    return np.vectorize(math.lgamma, otypes=[float])(x)


def loglik(nwk, beta):
    """log p(w | z) from term-major counts nwk[V, K] (may be expected counts)"""
    V, K = nwk.shape
    nk = nwk.sum(0)
    ll = K * (math.lgamma(V * beta) - V * math.lgamma(beta))
    nz = nwk[nwk > 0]
    ll += lgamma_arr(nz + beta).sum() - nz.size * math.lgamma(beta)
    ll -= lgamma_arr(nk + V * beta).sum()
    return ll


def train_ppx(pairs, nmk, nwk, alpha, beta):
    """perplexity of the training tokens under the point estimates theta and phi
    from the (expected) counts: comparable across collapsed and blocked Gibbs and CVB0"""
    nmk = np.asarray(nmk, float)
    nwk = np.asarray(nwk, float)
    V, K = nwk.shape
    theta = (nmk + alpha) / (nmk.sum(1, keepdims=True) + K * alpha)
    phi = (nwk + beta) / (nwk.sum(0, keepdims=True) + V * beta)
    ll, W = 0.0, 0.0
    for m, tt, cc in pairs:
        cc = np.asarray(cc, float)
        ll += cc @ np.log(phi[tt] @ theta[m])
        W += cc.sum()
    return math.exp(-ll / W)


def init(docs, K, V, rng):
    z = [rng.integers(0, K, len(d)).astype(np.int32) for d in docs]
    nwk = np.zeros((V, K), np.int32)
    nmk = np.zeros((len(docs), K), np.int32)
    for m, (d, zm) in enumerate(zip(docs, z)):
        np.add.at(nwk, (d, zm), 1)
        np.add.at(nmk[m], zm, 1)
    return z, nwk, nmk, nwk.sum(0).astype(np.int32)


def run_pure(docs, K, V, alpha, beta, niter, rng):
    z, nwk, nmk, nk = init(docs, K, V, rng)
    zl = [list(map(int, x)) for x in z]
    nwkl = nwk.tolist()
    nmkl = nmk.tolist()
    nkl = nk.tolist()
    dl = [list(map(int, d)) for d in docs]
    vbeta = V * beta
    rand = rng.random
    p = [0.0] * K
    rk = range(K)

    def it():
        for m, d in enumerate(dl):
            dm, zm = nmkl[m], zl[m]
            for n, t in enumerate(d):
                k = zm[n]
                tk = nwkl[t]
                tk[k] -= 1
                dm[k] -= 1
                nkl[k] -= 1
                s = 0.0
                for i in rk:
                    s += (dm[i] + alpha) * (tk[i] + beta) / (nkl[i] + vbeta)
                    p[i] = s
                u = rand() * s
                k = 0
                while k < K - 1 and p[k] < u:
                    k += 1
                zm[n] = k
                tk[k] += 1
                dm[k] += 1
                nkl[k] += 1

    return it, lambda: (np.array(nmkl), np.array(nwkl))


def run_numpy(docs, K, V, alpha, beta, niter, rng):
    z, nwk, nmk, nk = init(docs, K, V, rng)
    vbeta = V * beta

    def it():
        u = rng.random(sum(len(d) for d in docs))
        i = 0
        for m, d in enumerate(docs):
            dm, zm = nmk[m], z[m]
            for n in range(len(d)):
                t, k = d[n], zm[n]
                nwk[t, k] -= 1
                dm[k] -= 1
                nk[k] -= 1
                c = np.cumsum((dm + alpha) * (nwk[t] + beta) / (nk + vbeta))
                k = min(int(np.searchsorted(c, u[i] * c[-1])), K - 1)
                i += 1
                zm[n] = k
                nwk[t, k] += 1
                dm[k] += 1
                nk[k] += 1

    return it, lambda: (nmk, nwk)


def run_numba(docs, K, V, alpha, beta, niter, rng):
    import numba

    z, nwk, nmk, nk = init(docs, K, V, rng)
    w = np.concatenate(docs)
    zz = np.concatenate(z)
    doff = np.zeros(len(docs) + 1, np.int64)
    doff[1:] = np.cumsum([len(d) for d in docs])
    inv = 1.0 / (nk + V * beta)
    p = np.zeros(K)

    @numba.njit(cache=False, fastmath=True)
    def sweep(w, z, doff, nwk, nmk, nk, inv, p, u, alpha, beta, vbeta):
        K = nk.shape[0]
        for m in range(doff.shape[0] - 1):
            for n in range(doff[m], doff[m + 1]):
                t, k = w[n], z[n]
                nwk[t, k] -= 1
                nmk[m, k] -= 1
                nk[k] -= 1
                inv[k] = 1.0 / (nk[k] + vbeta)
                s = 0.0
                for i in range(K):
                    x = (nmk[m, i] + alpha) * (nwk[t, i] + beta) * inv[i]
                    p[i] = x
                    s += x
                r = u[n] * s
                k = 0
                while k < K - 1:
                    r -= p[k]
                    if r <= 0:
                        break
                    k += 1
                z[n] = k
                nwk[t, k] += 1
                nmk[m, k] += 1
                nk[k] += 1
                inv[k] = 1.0 / (nk[k] + vbeta)

    # compile on a tiny state, so that the timed iterations are the chain's
    t0 = time.perf_counter()
    sweep(np.zeros(1, w.dtype), np.zeros(1, zz.dtype), np.array([0, 1]), np.ones((1, K), nwk.dtype),
          np.ones((1, K), nmk.dtype), np.ones(K, nk.dtype), np.ones(K), np.zeros(K), np.zeros(1), alpha, beta, beta)
    print(f"numba compile {time.perf_counter() - t0:.2f} s", file=sys.stderr)

    def it():
        sweep(w, zz, doff, nwk, nmk, nk, inv, p, rng.random(len(w)), alpha, beta, V * beta)

    return it, lambda: (nmk, nwk)


def run_blocked(docs, K, V, alpha, beta, niter, rng, device="cpu", chunk=1 << 18):
    import torch

    torch.manual_seed(4711)
    dev = torch.device(device)
    w = torch.from_numpy(np.concatenate(docs).astype(np.int64)).to(dev)
    doc = torch.from_numpy(np.repeat(np.arange(len(docs)), [len(d) for d in docs])).to(dev)
    M, W = len(docs), w.numel()
    z = torch.randint(0, K, (W,), device=dev)
    state = {}

    def counts():
        nmk = torch.bincount(doc * K + z, minlength=M * K).view(M, K)
        nwk = torch.bincount(w * K + z, minlength=V * K).view(V, K)
        return nmk, nwk

    def it():
        nmk, nwk = counts()
        # Dirichlet draws as normalised gammas
        theta = torch._standard_gamma(nmk.double() + alpha)
        theta /= theta.sum(1, keepdim=True)
        phi = torch._standard_gamma(nwk.double() + beta)  # V x K
        phi /= phi.sum(0, keepdim=True)
        theta, phi = theta.float(), phi.float()
        for a in range(0, W, chunk):
            b = min(W, a + chunk)
            pr = theta[doc[a:b]] * phi[w[a:b]]
            c = pr.cumsum(1)
            u = torch.rand(b - a, 1, device=dev) * c[:, -1:]
            z[a:b] = (c < u).sum(1).clamp_(max=K - 1)
        state["nwk"] = nwk

    def final():
        return tuple(x.cpu().numpy() for x in counts())

    return it, final


def run_cvb0(docs, pairs, K, V, alpha, beta, niter, rng, device="cpu"):
    import torch

    torch.manual_seed(4711)
    dev = torch.device(device)
    dm = torch.tensor(np.concatenate([np.full(len(tt), m, np.int64) for m, tt, _ in pairs]), device=dev)
    tm = torch.tensor(np.concatenate([np.asarray(tt, np.int64) for _, tt, _ in pairs]), device=dev)
    cm = torch.tensor(np.concatenate([np.asarray(cc, np.float32) for _, _, cc in pairs]), device=dev)
    M, P = len(pairs), dm.numel()
    g = torch.rand(P, K, device=dev)
    g /= g.sum(1, keepdim=True)
    vbeta = V * beta
    state = {}

    def it():
        cg = g * cm[:, None]
        nmk = torch.zeros(M, K, device=dev).index_add_(0, dm, cg)
        nwk = torch.zeros(V, K, device=dev).index_add_(0, tm, cg)
        nk = nwk.sum(0)
        # batch CVB0: all pairs from the last counts, the own contribution removed
        g.copy_((nmk[dm] - g + alpha) * (nwk[tm] - g + beta) / (nk - g + vbeta))
        g.clamp_(min=1e-30)
        g.div_(g.sum(1, keepdim=True))
        state["nwk"] = nwk

    def final():
        cg = g * cm[:, None]
        nmk = torch.zeros(M, K, device=dev).index_add_(0, dm, cg)
        nwk = torch.zeros(V, K, device=dev).index_add_(0, tm, cg)
        return nmk.cpu().numpy(), nwk.cpu().numpy()

    return it, final


def main():
    variant, K, niter = sys.argv[1], int(sys.argv[2]), int(sys.argv[3])
    file = sys.argv[4] if len(sys.argv) > 4 else "data/nips/nips.corpus"
    maxdocs = int(sys.argv[5]) if len(sys.argv) > 5 else 0
    device = sys.argv[6] if len(sys.argv) > 6 else "cpu"
    docs, pairs = read(file, maxdocs)
    V = max(int(d.max()) for d in docs if len(d)) + 1
    if maxdocs:
        # the vocabulary of the whole corpus, for comparable denominators
        V = 13649 if "nips" in file else V
    W = sum(len(d) for d in docs)
    alpha, beta = 50.0 / K, 0.01
    rng = np.random.default_rng(4711)
    if variant == "pure":
        it, final = run_pure(docs, K, V, alpha, beta, niter, rng)
    elif variant == "numpy":
        it, final = run_numpy(docs, K, V, alpha, beta, niter, rng)
    elif variant == "numba":
        it, final = run_numba(docs, K, V, alpha, beta, niter, rng)
    elif variant == "blocked":
        it, final = run_blocked(docs, K, V, alpha, beta, niter, rng, device)
    elif variant == "cvb0":
        it, final = run_cvb0(docs, pairs, K, V, alpha, beta, niter, rng, device)
    else:
        raise SystemExit("variant " + variant)
    # TRACE=n: the training perplexity every n iterations, with the elapsed sampling time
    trace = int(os.environ.get("TRACE", "0"))
    secs = []
    for i in range(niter):
        t0 = time.perf_counter()
        it()
        secs.append(time.perf_counter() - t0)
        print(f"python-{variant} K={K} iteration {i + 1}: {secs[-1]:.3f} s", file=sys.stderr)
        if trace and (i + 1) % trace == 0:
            nmk, nwk = final()
            print(f"trace python-{variant} K={K} iteration {i + 1}: {sum(secs):.1f} s, "
                  f"training perplexity {train_ppx(pairs, nmk, nwk, alpha, beta):.1f}", flush=True)
    skip = 2 if niter > 2 else niter - 1
    tail = sorted(secs[skip:])
    nmk, nwk = final()
    ll = loglik(np.asarray(nwk, dtype=float), beta)
    print(f"python-{variant} K={K} M={len(docs)} W={W} V={V}: {tail[len(tail) // 2]:.4f} s/iteration, "
          f"loglik/token {ll / W:.4f}")


if __name__ == "__main__":
    main()
