#!/usr/bin/env python3
"""Remove the legacy third-party Cafe Bazaar action from upload-to-all-stores.yml.

Run from the repository root:  python3 tools/remove_bazaar_action.py
Nothing is written unless both blocks are found exactly once.
"""
import sys
from pathlib import Path

path = Path(".github/workflows/upload-to-all-stores.yml")
lines = path.read_text(encoding="utf-8").split("\n")


def indent(line):
    return len(line) - len(line.lstrip())


def remove_block(start_text):
    """Remove the matching line and every following blank or deeper-indented line."""
    hits = [i for i, x in enumerate(lines) if x.strip().startswith(start_text)]
    if len(hits) != 1:
        sys.exit(f"Nothing written: {len(hits)} matches for {start_text!r}")
    start = hits[0]
    end = start + 1
    while end < len(lines) and (not lines[end].strip() or indent(lines[end]) > indent(lines[start])):
        end += 1
    # the comment line that belongs to the removed step
    if start_text.startswith("- name:") and lines[start - 1].strip().startswith("#"):
        start -= 1
    del lines[start:end]


remove_block("bazaar_mode:")
remove_block('- name: "2b-legacy)')
# Remaining uses of inputs.bazaar_mode evaluate to empty, which selects the direct client
path.write_text("\n".join(lines), encoding="utf-8")
print("legacy Bazaar action removed")
