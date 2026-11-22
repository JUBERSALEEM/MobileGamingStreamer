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
    root = Path(sys.argv[1] if len(sys.argv) > 1 else
                "app/build/test-results/testDebugUnitTest")
    cap = int(sys.argv[2]) if len(sys.argv) > 2 else 15
    xmls = sorted(root.glob("TEST-*.xml")) if root.is_dir() else []
    shown = 0
    for path in xmls:
        try:
            tree = ET.parse(path)
        except ET.ParseError:
            continue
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
                print(f"::error::{escape(path.name + " " + line)}")
                shown += 1
                if shown >= cap:
                    print(f"::notice::…capped at {cap} failure annotations")
                    return 0
    if shown == 0:
        print("::notice::no failing testcases found in JUnit XML")
    return 0


if __name__ == "__main__":
    sys.exit(main())
