#!/usr/bin/env bash
# Evaluation of the regenerated Gibbs meta-sampler (2026 revival).
#   1. equivalence: regenerated samplers vs. the 2011 samplers and LdaGibbs, bit for bit
#   2. training runs of the generated samplers on NIPS (all documents; PAM5 on a subset)
#   3. sub-sequences: LDCC against LDA on the synthetic segmented corpus
# Usage: eval/run.sh [iterations]   (from the repository root; results go to eval/results/)
# Runs through Gradle, so that the Java 25 toolchain is used.
set -euo pipefail
cd "$(dirname "$0")/.."
ITER=${1:-100}
mkdir -p eval/results
echo "== equivalence (eval/results/equivalence.md)"
./gradlew -q eval -PevalArgs="500 10 4711" | tee eval/results/equivalence.md
echo "== training runs, $ITER iterations (eval/results/models.md)"
./gradlew -q evalModels -PevalArgs="$ITER 0 4711 LdaGibbsSampler Pam4GibbsSampler Hpam1ipGibbsSampler \
Hpam2iGibbsSampler AtmGibbsSampler MmldaGibbsSampler Ett1GibbsSampler Ett2GibbsSampler Ett3GibbsSampler" \
  | tee eval/results/models.md
# PAM5 samples (x, y, z) jointly over 20 x 20 x 20 values per token: a subset only
./gradlew -q evalModels -PevalArgs="20 300 4711 Pam5GibbsSampler" | tee eval/results/models-pam5.md
echo "== sub-sequences (eval/results/ldcc-synthetic.md)"
./gradlew -q evalSubSequences -PevalArgs="200 5" | tee eval/results/ldcc-synthetic.md
echo "== ILDA on bars (eval/results/ilda-bars.md)"
./gradlew -q evalIlda -PevalArgs="500 5" | tee eval/results/ilda-bars.md
echo "== ILDA on Teh's bars demo (eval/results/ilda-tehbars.md, three tables)"
./gradlew -q evalIlda -PevalArgs="1000 5 tehbars 0 1 0 1000 --beta=0.2 --alpha-prior=1,1 --gamma-prior=1,1"
# ILDA on NIPS (eval/results/ilda-nips.md): 5-10 minutes per run with beta fixed;
# the tables there were assembled from these six runs
# for b in 0.5 0.1; do for s in 1 3 5; do
#   ./gradlew -q evalIlda -PevalArgs="1000 1 data/nips/nips 0 $s 0 10 --beta=$b"
# done; done
