#!/usr/bin/env python3
"""Emit ::error annotations for failing Gradle unit tests (message +
first stack line per failure) so failures are diagnosable without
downloading logs. Standard library only. Usage:
emit_test_failure_annotations.py [test-results-dir] [max-annotations]
"""
import sys
import xml.etree.ElementTree as ET
from pathlib import Path


def escape(text: str) -> str:
    return (text.replace("%", "%25").replace("\r", "%0D")
            .replace("\n", "%0A").replace(":", "%3A"))


def main() -> int:
    try:
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    except Exception:
        pass
    root = Path(sys.argv[1] if len(sys.argv) > 1 else
                "app/build/test-results/testDebugUnitTest")
    cap = int(sys.argv[2]) if len(sys.argv) > 2 else 15
    xmls = sorted(root.glob("TEST-*.xml")) if root.is_dir() else []
    print(f"::notice::emitter scanning {len(xmls)} xml files under {root}")
    shown = 0
    for path in xmls:
        try:
            tree = ET.parse(path)
        except Exception as err:
            print(f"::notice::emitter skipping {path.name}: {type(err).__name__}")
            continue
        try:
            shown = emit_failures(tree, path, shown, cap)
        except Exception as err:
            print(f"::notice::emitter row failed in {path.name}: {type(err).__name__}")
            continue
        if shown >= cap:
            print(f"::notice::…capped at {cap} failure annotations")
            return 0
    if shown == 0:
        print("::notice::no failing testcases found in JUnit XML")
    return 0


def emit_failures(tree: ET.ElementTree, path: Path, shown: int, cap: int) -> int:
    for case in tree.getroot().iter("testcase"):
        for tag in ("failure", "error"):
            node = case.find(tag)
            if node is None:
                continue
            name = f"{case.get('classname', '?')}.{case.get('name', '?')}"
            msg = (node.get("message") or "").strip().splitlines()
            trace = (node.text or "").strip().splitlines()
            head = msg[0] if msg else (trace[0] if trace else tag)
            stack = next((l.strip() for l in trace[1:8]
                          if l.strip().startswith("at ")), "")
            line = f"{name}: {head[:300]}"
            if stack:
                line += f" <-- {stack[:200]}"
            print("::warning::" + escape(path.name + " " + line))
            relevant = [line.strip() for line in trace if "com.jubersaleem." in line or "Idle Conditions" in line]
            for detail in relevant[:8]:
                print("::warning::" + escape(path.name + " " + detail[:1200]))
            shown += 1
            if shown >= cap:
                return shown
    return shown


if __name__ == "__main__":
    try:
        sys.exit(main())
    except Exception as err:
        safe = str(err).encode("ascii", "replace").decode()
        print(f"::warning::emitter crashed: {type(err).__name__}: {safe[:200]}")
        sys.exit(0)
