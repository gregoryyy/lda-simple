#!/usr/bin/env bash
# Run a sampler, e.g.:  ./run.sh --model ilda --iter 100
#                       ./run.sh --model lda --K 20 --corpus synthetic
# See ./run.sh --help for all options.
set -euo pipefail
cd "$(dirname "$0")"
[ -f build/lda-simple.jar ] || ./build.sh
exec java -Xmx2g -Djava.awt.headless=true -jar build/lda-simple.jar "$@"
