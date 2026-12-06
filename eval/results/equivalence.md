Equivalence of regenerated and 2011 samplers: NIPS, 500 training / 55 test documents, 10 iterations, seed 4711

| model | generated | reference | state arrays | ppx generated | ppx reference | bitwise | ms gen / ref |
|---|---|---|---|---|---|---|---|
| lda.mxn | LdaGibbsSampler | LdaGibbs | z, zq | 2779.9266734501 | 2779.9266734501 | **identical** | 614 / 660 |
| pam.mxn | Pam5GibbsSampler | Pam5GibbsSampler | x, xq, y, yq, z, zq, nmx, nmxq, nmxy, nmxysum, nmxyq, nmxysumq, nmyz, nmyzsum, nmyzq, nmyzsumq, nzw, nzwsum | 2759.7542096196 | 2759.7542096196 | **identical** | 22154 / 9488 |
| pam.mxn | Pam5iGibbsSampler | Pam5iGibbsSampler | x, xq, y, yq, z, zq, nmx, nmxq, nmxy, nmxysum, nmxyq, nmxysumq, nmyz, nmyzsum, nmyzq, nmyzsumq, nzw, nzwsum | 2758.1581874295 | 2758.1581874295 | **identical** | 1757 / 1819 |
| hpam.mxn | Hpam1GibbsSampler | Hpam1GibbsSampler | ~~x~~, ~~xq~~, ~~y~~, ~~yq~~, ~~l~~, ~~nmx~~, ~~nmxq~~, ~~nmxy~~, ~~nmxysum~~, ~~nmxyq~~, ~~nmxysumq~~, ~~nxyl~~, ~~nxylsum~~, ~~nkw~~, ~~nkwsum~~ | 2870.6385755387 | 2875.8130893668 | DIFFERENT | 14083 / 5551 |
| hpam.mxn | Hpam1GibbsSampler | Hpam1GibbsSampler + fix [gammasum] | x, xq, y, yq, l, nmx, nmxq, nmxy, nmxysum, nmxyq, nmxysumq, nxyl, nxylsum, nkw, nkwsum | 2870.6385755387 | 2870.6385755387 | **identical** | 5659 / 5664 |
| hpam2.mxn | Hpam2GibbsSampler | Hpam2GibbsSampler | x, xq, y, yq, nmx, nmxq, nmxy, nmxysum, nmxyq, nmxysumq, nkw, nkwsum | 2652.5439064245 | 2652.5439064245 | **identical** | 3552 / 3265 |
| hpam2.mxn | Hpam2iGibbsSampler | Hpam2iGibbsSampler | x, xq, y, yq, nmx, nmxq, nmxy, nmxysum, nmxyq, nmxysumq, nkw, nkwsum | 2787.7185671922 | 2787.7185671922 | **identical** | 1449 / 1603 |
