#!/usr/bin/env python3
"""Report exact Gradle JVM test results by module and test class.

The broad Android runner reads JUnit XML emitted by the real Gradle test tasks.
It does not infer coverage from source counts or from a non-zero global total.
A failed/error/skipped case is counted exactly once, even when a report has
nested testsuite elements. Every module must contain at least one non-skipped,
passing case. Reports older than --since-ns are ignored so stale outputs from an
earlier run cannot make a failed compile appear green.
"""
from __future__ import annotations

import argparse
import collections
import sys
import xml.etree.ElementTree as ET
from dataclasses import dataclass
from pathlib import Path

MODULE_RESULTS = (
    ("app", Path("app/build/test-results/testDebugUnitTest")),
    ("scene-engine", Path("scene-engine/build/test-results/testDebugUnitTest")),
    ("rtmp-transport", Path("rtmp-transport/build/test-results/testDebugUnitTest")),
)


@dataclass
class Counts:
    cases: int = 0
    passed: int = 0
    failed: int = 0
    errors: int = 0
    skipped: int = 0

    def add(self, state: str) -> None:
        self.cases += 1
        setattr(self, state, getattr(self, state) + 1)

    def merge(self, other: "Counts") -> None:
        for name in ("cases", "passed", "failed", "errors", "skipped"):
            setattr(self, name, getattr(self, name) + getattr(other, name))


@dataclass
class ModuleResults:
    counts: Counts
    classes: dict[str, Counts]
    reports: int
    errors: list[str]


def case_state(case: ET.Element) -> str:
    # A failure/error is the primary outcome even if malformed XML also marks
    # the same case skipped. Valid Gradle XML emits one terminal child.
    if case.find("failure") is not None:
        return "failed"
    if case.find("error") is not None:
        return "errors"
    if case.find("skipped") is not None:
        return "skipped"
    return "passed"


def read_module(repo: Path, module: str, rel: Path, since_ns: int | None) -> ModuleResults:
    root = repo / rel
    reports = sorted(root.glob("TEST-*.xml")) if root.is_dir() else []
    if since_ns is not None:
        reports = [p for p in reports if p.stat().st_mtime_ns >= since_ns]
    counts = Counts()
    classes: dict[str, Counts] = collections.defaultdict(Counts)
    errors: list[str] = []
    parsed_reports = 0
    for report in reports:
        try:
            suite = ET.parse(report).getroot()
        except (ET.ParseError, OSError) as exc:
            errors.append(f"{module}: cannot parse {report}: {exc}")
            continue
        parsed_reports += 1
        package = suite.attrib.get("package", "")
        for case in suite.iter("testcase"):
            name = case.attrib.get("classname") or case.attrib.get("name") or report.stem
            if "." not in name and package:
                name = f"{package}.{name}"
            state = case_state(case)
            counts.add(state)
            classes[name].add(state)
    if parsed_reports == 0:
        suffix = f" newer than {since_ns}" if since_ns is not None else ""
        errors.append(f"{module}: no current TEST-*.xml reports under {root}{suffix}")
    if counts.cases == 0:
        errors.append(f"{module}: zero test cases were reported")
    elif counts.passed == 0:
        errors.append(f"{module}: no non-skipped passing test cases were reported")
    return ModuleResults(counts, dict(classes), parsed_reports, errors)


def format_counts(counts: Counts) -> str:
    return (f"cases={counts.cases} passed={counts.passed} failed={counts.failed} "
            f"errors={counts.errors} skipped={counts.skipped}")


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo", type=Path, default=Path.cwd())
    parser.add_argument("--output", type=Path)
    parser.add_argument("--classes-file", type=Path)
    parser.add_argument("--since-ns", type=int)
    args = parser.parse_args(argv)

    repo = args.repo.resolve()
    all_results: dict[str, ModuleResults] = {}
    total = Counts()
    class_count = 0
    errors: list[str] = []
    for module, rel in MODULE_RESULTS:
        result = read_module(repo, module, rel, args.since_ns)
        all_results[module] = result
        total.merge(result.counts)
        class_count += len(result.classes)
        errors.extend(result.errors)
        print(f"{module}: test_classes={len(result.classes)} reports={result.reports} "
              f"{format_counts(result.counts)}")
    print(f"TOTAL: test_classes={class_count} modules={len(MODULE_RESULTS)} {format_counts(total)}")

    lines = [
        "Broad Gradle JVM test results",
        f"TOTAL: test_classes={class_count} modules={len(MODULE_RESULTS)} {format_counts(total)}",
    ]
    class_lines = []
    for module, _ in MODULE_RESULTS:
        result = all_results[module]
        lines.append(f"{module}: test_classes={len(result.classes)} reports={result.reports} {format_counts(result.counts)}")
        for name, counts in sorted(result.classes.items()):
            class_lines.append(f"{module}::{name} {format_counts(counts)}")
    if errors:
        lines.append("\nREPORT ERRORS:")
        lines.extend(errors)
        for error in errors:
            print(f"ERROR: {error}", file=sys.stderr)

    for path, content in ((args.output, "\n".join(lines) + "\n"),
                          (args.classes_file, "\n".join(class_lines) + "\n")):
        if path is not None:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content, encoding="utf-8")

    if errors or total.cases == 0 or total.passed == 0 or total.failed or total.errors:
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
