# Cora and Citeseer (LINQS)

The citation graphs used by Sinkkonen, Parkkinen, Aukia and Kaski (2008),
*A simple infinite topic mixture for rich graphs and relational data*, NIPS
workshop "Analyzing graphs", for the simple relational component model
(SRCM, `models/srcm.mxn`). Both are from P. Sen and L. Getoor,
*Link-based classification*, TR CS-TR-4858, University of Maryland, 2007.

Source: `https://linqs-data.soe.ucsc.edu/public/lbc/cora.tgz` and
`citeseer.tgz`, dated 2007-02-18. The paper cites the former location
`http://www.cs.umd.edu/~sen/lbc-proj/LBC.html`. The original READMEs are
`cora.README` and `citeseer.README`. No licence is stated; the data are
distributed for research and widely mirrored. Check the terms before the
repository becomes public (GAPS A14).

The sizes match the paper:

| data set | papers | links | words | classes |
|---|---|---|---|---|
| Cora | 2708 | 5429 | 1433 | 7 |
| Citeseer | 3312 | 4732, of which 4715 are between papers in the set | 3703 | 6 |

The files were converted with `convert.py`. Line numbers are 0-based
indices.

| file | content |
|---|---|
| `<d>.nodes` | one line per paper: paper id and class label; the line number is the vertex index |
| `<d>.words` | one line per paper: the indices of the words it contains (binary indicators) |
| `<d>.links` | one line per citation: citing vertex, cited vertex |
| `<d>.classes` | the class labels |

The paper evaluates the perplexity of held-out links and attributes, and how
well the components recover the subject classes. It compares three models:
links only, attributes only, and both combined (SRCM).
