#!/usr/bin/env python3
"""Convert the LINQS Cora and Citeseer data (Sen & Getoor 2007) to sparse form.

Source: https://linqs-data.soe.ucsc.edu/public/lbc/{cora,citeseer}.tgz
(formerly http://www.cs.umd.edu/~sen/lbc-proj/LBC.html, as cited by
Sinkkonen et al. 2008 for the SRCM experiments).

Usage: python3 data/linqs/convert.py <extracted dir> <out dir>
where <extracted dir> holds cora/ and citeseer/ from the archives.

Writes, per data set <d>:
  <d>.nodes   one line per paper: <paper id> <class label>, line number = vertex index
  <d>.words   one line per paper: the 0-based indices of its words (binary indicators)
  <d>.links   one line per citation: <citing vertex> <cited vertex> (vertex indices);
              links to papers missing from .content are dropped and counted
  <d>.classes the class labels, line number = class index
"""
import sys
from pathlib import Path

src, out = Path(sys.argv[1]), Path(sys.argv[2])
out.mkdir(parents=True, exist_ok=True)
for d in ("cora", "citeseer"):
    ids, labels, words = [], [], []
    for line in (src / d / (d + ".content")).read_text(encoding="utf-8").splitlines():
        f = line.split()
        ids.append(f[0])
        labels.append(f[-1])
        words.append([i for i, v in enumerate(f[1:-1]) if v == "1"])
    nvocab = len(line.split()) - 2
    index = {p: i for i, p in enumerate(ids)}
    links, dropped = [], 0
    for line in (src / d / (d + ".cites")).read_text(encoding="utf-8").splitlines():
        cited, citing = line.split()
        if cited in index and citing in index:
            links.append((index[citing], index[cited]))
        else:
            dropped += 1
    classes = sorted(set(labels))
    (out / (d + ".nodes")).write_text("".join(f"{p} {c}\n" for p, c in zip(ids, labels)))
    (out / (d + ".words")).write_text("".join(" ".join(map(str, w)) + "\n" for w in words))
    (out / (d + ".links")).write_text("".join(f"{a} {b}\n" for a, b in links))
    (out / (d + ".classes")).write_text("".join(c + "\n" for c in classes))
    print(f"{d}: {len(ids)} vertices, {len(links)} links ({dropped} dropped), V = {nvocab}, "
          f"{sum(map(len, words))} word indicators, {len(classes)} classes")
