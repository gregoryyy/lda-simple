Generated samplers on NIPS (all documents, 90/10 split), 100 iterations, 20 query iterations, seed 4711, parameters of the scripts

| sampler | ppx before | ppx after | s / iteration | state after training |
|---|---|---|---|---|
| LdaGibbsSampler | 2991.1 | 2042.2 | 0.30 | M = 1566, Mq = 174, W = 2066456, Wq = 234919, K = 20, V = 13649, alpha = 0.11880, beta = 0.05910 |
| Pam4GibbsSampler | 3004.7 | 2228.2 | 2.45 | M = 1566, Mq = 174, W = 2066456, Wq = 234919, X = 10, Y = 10, V = 13649, alpha[0] = 0.41612, alphax[0][0] = 0.01971, beta = 0.09471 |
| Hpam1ipGibbsSampler | 3002.9 | 2132.0 | 2.48 | M = 1566, Mq = 174, W = 2066456, Wq = 234919, L = 3, X = 20, Y = 20, V = 13649, alpha[0] = 0.18622, alphax[0][0] = 0.04430, gamma = 0.31100, beta = 0.03036 |
| Hpam2iGibbsSampler | 2991.4 | 2146.5 | 0.88 | M = 1566, Mq = 174, W = 2066456, Wq = 234919, X = 15, Y = 15, V = 13649, alpha[0] = 0.29453, alphax[0][0] = 0.17203, beta = 0.04992 |
| AtmGibbsSampler | 3014.6 | 2683.2 | 0.52 | M = 1566, Mq = 174, W = 2066456, Wq = 234919, K = 20, V = 13649, A = 2037, alpha = 0.06601, beta = 0.05288 |
| MmldaGibbsSampler | 2992.0 | 2047.4 | 0.30 | M = 1566, Mq = 174, W = 2066456, Wq = 234919, WT = 1566, WTq = 174, K = 20, V = 13649, T = 51, alpha = 0.12860, beta = 0.05779, gamma = 0.03723 |
| Ett1GibbsSampler | 3014.5 | 2680.2 | 0.55 | M = 1566, Mq = 174, W = 2066456, Wq = 234919, WC = 1566, WCq = 174, K = 20, V = 13649, C = 51, A = 2037, alpha = 0.06677, beta = 0.05236, gamma = 0.02775 |
| Ett2GibbsSampler | 3014.5 | 2802.1 | 1.93 | M = 1566, Mq = 174, W = 2066456, Wq = 234919, K = 20, V = 13649, A = 2037, C = 51, alpha = 0.00138, beta = 0.19932, gamma = 0.00254 |
| Ett3GibbsSampler | 3016.4 | 2648.8 | 0.82 | M = 1566, Mq = 174, W = 2066456, Wq = 234919, K = 20, V = 13649, A = 2037, C = 51, alpha = 0.04939, gamma = 0.27549, beta = 0.06558 |
