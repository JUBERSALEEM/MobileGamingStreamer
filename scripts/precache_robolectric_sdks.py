#!/usr/bin/env python3
"""Pre-cache Robolectric preinstrumented android-all jars before Gradle JVM tests.

Why this exists (demonstrated CI defects):
  * Phase 02 run #917 was cancelled after the inline `curl` pre-cache step
    hung for ~46 minutes: `curl -fsSL --retry 5 --retry-delay 2` had no
    connect or max-time timeout.
  * The inline blocks were duplicated verbatim in two jobs of
    android-build.yml and cached only SDK 34
    (`14-robolectric-10818077-i7`), while app/src/test/resources/
    robolectric.properties sets sdk=35 for Robolectric 4.17.
  * Download failures were not clearly attributed, and partially written
    files could look cached.

Artifact versions are derived from upstream DefaultSdkProvider.java
(robolectric-4.14.1 and robolectric-4.17 tags):
  PREINSTRUMENTED_VERSION = 7,
  SDK 34 (UPSIDE_DOWN_CAKE)  -> 14-robolectric-10818077-i7
  SDK 35 (VANILLA_ICE_CREAM) -> 15-robolectric-13954326-i7  [Robolectric 4.17]

No Android SDK or Gradle is required. Idempotent; skips already-valid jars.
"""
from __future__ import annotations

import argparse
import os
import re
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

BASE_URL = "https://repo.maven.apache.org/maven2/org/robolectric/android-all-instrumented"
ARTIFACT = "android-all-instrumented"
SDK_VERSIONS = {
    34: "14-robolectric-10818077-i7",
    35: "15-robolectric-13954326-i7",
}
TEST_MODULES = ("app", "scene-engine", "rtmp-transport")
CONNECT_TIMEOUT = 15
MAX_TIME = 120
RETRIES = 3


def required_sdks(root: Path) -> set[int]:
    """Read all SDK levels requested by @Config(sdk=...) and robolectric.properties."""
    levels: set[int] = set()
    config_re = re.compile(r"@Config\s*\([^)]*\bsdk\s*=\s*\[?\s*(\d+)", re.S)
    props_re = re.compile(r"^\s*sdk\s*=\s*(\d+)\s*$", re.M)
    for module in TEST_MODULES:
        test_root = root / module / "src" / "test"
        if not test_root.is_dir():
            continue
        for path in test_root.rglob("*"):
            if not path.is_file():
                continue
            try:
                text = path.read_text(encoding="utf-8")
            except (UnicodeDecodeError, OSError):
                continue
            if path.suffix == ".properties" or path.name == "robolectric.properties":
                levels.update(int(m) for m in props_re.findall(text))
            if path.suffix in (".kt", ".java"):
                levels.update(int(m) for m in config_re.findall(text))
    return levels or {34}


def download(url: str, destination: Path) -> None:
    """Download atomically with hard timeouts; never leave a partial cache file."""
    destination.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=destination.parent, prefix=".tmp-", delete=False) as handle:
        tmp = Path(handle.name)
    try:
        cmd = [
            "curl", "-fsSL",
            "--connect-timeout", str(CONNECT_TIMEOUT),
            "--max-time", str(MAX_TIME),
            "--retry", str(RETRIES),
            "--retry-delay", "2",
            url, "-o", str(tmp),
        ]
        proc = subprocess.run(cmd, capture_output=True, text=True, check=False)
        if proc.returncode != 0 or tmp.stat().st_size == 0:
            raise RuntimeError(
                f"download failed ({proc.returncode}) for {url}: "
                + (proc.stderr.strip()[-300:] or "empty response")
            )
        tmp.replace(destination)
    finally:
        tmp.unlink(missing_ok=True)


def is_valid_jar(path: Path) -> bool:
    return path.is_file() and path.stat().st_size > 0 and zipfile.is_zipfile(path)


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--m2", default=os.environ.get("MGS_ROBOLECTRIC_M2")
                        or str(Path.home() / ".m2/repository"),
                        help="Local Maven cache root (default: $HOME/.m2/repository)")
    args = parser.parse_args(argv)
    root = Path(__file__).resolve().parents[1]
    levels = sorted(required_sdks(root))
    print(f"Robolectric SDK levels required by source: {levels}", flush=True)
    unknown = [level for level in levels if level not in SDK_VERSIONS]
    if unknown:
        print(f"ERROR: no verified preinstrumented artifact mapping for SDK {unknown}. "
              f"Update SDK_VERSIONS against upstream DefaultSdkProvider.java.", file=sys.stderr)
        return 1

    for level in levels:
        version = SDK_VERSIONS[level]
        base = Path(args.m2) / "org/robolectric" / ARTIFACT / version
        for ext in ("jar", "pom"):
            target = base / f"{ARTIFACT}-{version}.{ext}"
            valid = is_valid_jar(target) if ext == "jar" else (target.is_file() and target.stat().st_size > 0)
            if valid:
                print(f"cached: {target.name}", flush=True)
                continue
            url = f"{BASE_URL}/{version}/{ARTIFACT}-{version}.{ext}"
            print(f"fetching: {url}", flush=True)
            try:
                download(url, target)
            except (RuntimeError, OSError) as exc:
                print(f"ERROR: Robolectric SDK {level} pre-cache failed: {exc}", file=sys.stderr)
                return 1
            if ext == "jar" and not is_valid_jar(target):
                print(f"ERROR: downloaded jar is not a valid ZIP: {target}", file=sys.stderr)
                return 1
    print("Robolectric SDK pre-cache PASSED", flush=True)
    return 0


if __name__ == "__main__":
    sys.exit(main())
