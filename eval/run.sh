#!/usr/bin/env bash
# Evaluation of the regenerated Gibbs meta-sampler (2026 revival).
#   1. equivalence: regenerated samplers vs. the published 2011 samplers and LdaGibbs, bit for bit
#   2. training runs of generated samplers on NIPS with hyperparameter estimation
# Usage: eval/run.sh [iterations]   (from the repository root; results go to eval/results/)
set -euo pipefail
cd "$(dirname "$0")/.."
ITER=${1:-100}
./gradlew -q classes generatedClasses
CP=build/classes/java/main:build/classes/java/generated
mkdir -p eval/results
echo "== equivalence (eval/results/equivalence.md)"
java -Xmx3g -cp $CP org.knowceans.mixnet.eval.Compare 500 10 4711 | tee eval/results/equivalence.md
for s in LdaGibbsSampler Pam4GibbsSampler; do
  echo "== $s, $ITER iterations (eval/results/$s.txt)"
  java -Xmx3g -cp $CP org.knowceans.topics.cgen.$s nips/nips "$ITER" 4711 \
    | grep -v '^[0-9]*$' | tee "eval/results/$s.txt"
done
