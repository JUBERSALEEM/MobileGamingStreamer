#!/usr/bin/env python3
"""Fail on duplicate Kotlin import lines (repo-wide).

Catches the CI-only failure class that split the K1 (c6fa87e) and K2
(e057ce0) releases: kotlinc rejects ambiguous duplicate imports, but the
JVM unit-test harness excludes Compose UI sources, so only Android CI
sees them. This scan runs in both pipelines with a clear message.

Exit 0 when clean, 1 with file:line details on any duplicate.
"""

import os
import sys
import itertools

ROOT = os.path.join(
    os.path.dirname(os.path.abspath(__file__)), "..", "app", "src"
)


def main() -> int:
    bad = 0
    checked = 0
    scene_root = os.path.join(os.path.dirname(ROOT), "..", "scene-engine", "src")
    for dirpath, _, filenames in itertools.chain(os.walk(ROOT), os.walk(scene_root)):
        for name in sorted(filenames):
            if not name.endswith(".kt"):
                continue
            path = os.path.join(dirpath, name)
            checked += 1
            seen = {}
            with open(path, encoding="utf-8") as handle:
                for lineno, line in enumerate(handle, start=1):
                    stripped = line.strip()
                    if not stripped.startswith("import "):
                        continue
                    if stripped in seen:
                        rel = os.path.relpath(path)
                        print(
                            "::error file=%s,line=%d::Duplicate import "
                            "(first at line %d): %s"
                            % (rel, lineno, seen[stripped], stripped)
                        )
                        bad += 1
                    else:
                        seen[stripped] = lineno
    print("checked %d Kotlin files, %d duplicate imports" % (checked, bad))
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())


def _check_import_syntax(paths):
    """Catch imports that cannot possibly resolve.

    A rewrite that turns a fully-qualified call into a short name has more
    than once produced a line like `import Foo` with no package. That is a
    compile error CI catches minutes later; it costs nothing to catch it
    here instead.
    """
    bad = []
    for path in paths:
        try:
            with open(path, encoding="utf-8") as handle:
                for number, line in enumerate(handle, 1):
                    text = line.strip()
                    if not text.startswith("import "):
                        continue
                    target = text[len("import "):]
                    if target.startswith("static "):
                        continue
                    if " as " in target:
                        target = target.split(" as ")[0]
                    target = target.rstrip(";").strip()
                    # A resolvable import names a package: at least one dot,
                    # unless it is a top-level object/class in the root
                    # package, which this project does not use.
                    if "." not in target:
                        bad.append((path, number, text))
        except OSError:
            continue
    return bad
