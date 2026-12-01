#!/usr/bin/env python3
"""Offline provenance check for the pinned ARCSTREAM scene replacement.

This verifies source integrity only, not compilation, preview or broadcasting.
Intentional upstream edits must be reviewed and recorded rather than silently
refreshing hashes. MGS integration belongs outside the pinned file list.
"""
import hashlib
import json
from pathlib import Path
import sys


def verify(root: Path) -> list[str]:
    manifest = json.loads((root / "scene-engine/upstream-manifest.json").read_text())
    errors: list[str] = []
    adaptations = {entry["local"]: entry for entry in manifest.get("adaptations", [])}
    seen: set[str] = set()
    for item in manifest["files"]:
        name = item["local"]
        path = (root / name).resolve()
        if not path.is_relative_to((root / "scene-engine").resolve()):
            errors.append(f"Outside module: {name}")
            continue
        if name in seen:
            errors.append(f"Duplicate: {name}")
        seen.add(name)
        if not path.is_file():
            errors.append(f"Missing: {name}")
        else:
            adaptation = adaptations.get(name)
            if adaptation is not None and not adaptation.get("reason", "").strip():
                errors.append(f"Unexplained adaptation: {name}")
            expected = adaptation["sha256"] if adaptation else item["sha256"]
            if hashlib.sha256(path.read_bytes()).hexdigest() != expected:
                errors.append(f"Changed upstream source: {name}")
    for name in adaptations.keys() - seen:
        errors.append(f"Adaptation has no upstream record: {name}")
    return errors


if __name__ == "__main__":
    root = Path(__file__).resolve().parent.parent
    errors = verify(root)
    if errors:
        print("\n".join(errors), file=sys.stderr)
        sys.exit(1)
    manifest = json.loads((root / "scene-engine/upstream-manifest.json").read_text())
    adapted = len(manifest.get("adaptations", []))
    print(f"Verified {len(manifest['files']) - adapted} exact upstream files and {adapted} documented adaptations at {manifest['commit']}")
    print("Source integrity only; Android compilation and MGS cutover are not validated.")
