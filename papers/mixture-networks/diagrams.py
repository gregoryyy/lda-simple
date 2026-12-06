#!/usr/bin/env python3
"""Fill the diagram blocks of mixture-networks.md from the model scripts.

A block is
    <!-- diagram:lda -->
    ```mermaid
    ...
    ```
    <!-- /diagram -->
and is replaced with the Mermaid diagram that
`MixNetKernelGenerator --diagram mermaid models/lda.mxn` prints.

Usage (from the repository root, after ./gradlew classes):
    python3 papers/mixture-networks/diagrams.py [classpath]
The classpath defaults to build/classes/java/main.
"""
import re
import subprocess
import sys
from pathlib import Path

root = Path(__file__).resolve().parents[2]
paper = Path(__file__).with_name("mixture-networks.md")
cp = sys.argv[1] if len(sys.argv) > 1 else str(root / "build/classes/java/main")


def diagram(name):
    out = subprocess.run(
        ["java", "-cp", cp, "org.knowceans.mixnet.MixNetKernelGenerator", "--diagram", "mermaid",
         str(root / "models" / (name + ".mxn"))],
        check=True, capture_output=True, text=True, encoding="utf-8").stdout
    return out.strip()


block = re.compile(r"<!-- diagram:(\w+) -->\n.*?<!-- /diagram -->", re.S)
text = paper.read_text(encoding="utf-8")
text = block.sub(lambda m: "<!-- diagram:%s -->\n```mermaid\n%s\n```\n<!-- /diagram -->"
                 % (m.group(1), diagram(m.group(1))), text)
paper.write_text(text, encoding="utf-8")
print("updated", paper)
