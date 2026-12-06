#!/usr/bin/env bash
# Build the Java sources into build/classes and build/lda-simple.jar.
# Needs only a JDK (8 or newer); no Maven/Gradle/Ant required.
set -euo pipefail
cd "$(dirname "$0")"
rm -rf build/classes
mkdir -p build/classes
find src/main/java -name '*.java' > build/sources.txt
javac -nowarn -encoding UTF-8 -d build/classes @build/sources.txt
jar --create --file build/lda-simple.jar \
    --main-class org.knowceans.topics.simple.TopicRun -C build/classes . 2>/dev/null \
  || jar cfe build/lda-simple.jar org.knowceans.topics.simple.TopicRun -C build/classes .
echo "built build/lda-simple.jar"
