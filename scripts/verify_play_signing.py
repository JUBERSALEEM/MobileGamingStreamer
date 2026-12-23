#!/usr/bin/env python3
"""Phase 06 local signing / AAB verification (source audit + artifact checks).

Never prints, logs, or writes signing credential values. Artifact checks are
BLOCKED when Android build-tools / bundletool are unavailable; they are never
simulated as passing.

Usage:
  python3 scripts/verify_play_signing.py --source
  python3 scripts/verify_play_signing.py --source --apk <apk> [--aab <aab>] \\
      [--expected-cert <sha256>] [--expect-production]
  python3 scripts/verify_play_signing.py --source --aab <aab>
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import subprocess
import sys
import zipfile
from pathlib import Path

from verify_native_pages import inspect_apk, native_inventory

ROOT = Path(__file__).resolve().parents[1]
APP_ID = "com.jubersaleem.mobilegamingstreamer"
VERSION_NAME = "0.5.82"
VERSION_CODE = 93
DEV_CERT_SHA256 = "9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b"
REQUIRED_ENV_VARS = (
    "MGS_PRODUCTION_KEYSTORE",
    "MGS_PRODUCTION_KEYSTORE_PASSWORD",
    "MGS_PRODUCTION_KEY_ALIAS",
    "MGS_PRODUCTION_KEY_PASSWORD",
)
SECRET_ENV_VARS = REQUIRED_ENV_VARS[1:]
PEM_PRIVATE_KEY = re.compile(r"-----BEGIN (?:ENCRYPTED )?(?:RSA |EC |OPENSSH |DSA )?PRIVATE KEY-----")
REDACTED = "[REDACTED]"


def active_secrets(env: dict[str, str] | None = None) -> list[str]:
    env = os.environ if env is None else env
    return sorted({value for key in SECRET_ENV_VARS if (value := env.get(key)) and len(value) >= 4},
                  key=len, reverse=True)


def redact_secrets(text: str, secrets: list[str] | None = None) -> str:
    """Remove credential values and PEM private-key headers from diagnostics."""
    secrets = active_secrets() if secrets is None else secrets
    output = PEM_PRIVATE_KEY.sub(REDACTED, str(text))
    for secret in secrets:
        output = output.replace(secret, REDACTED)
    return output


def sha256_of(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1 << 20), b""):
            digest.update(chunk)
    return digest.hexdigest()


def find_tool(name: str) -> str | None:
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    candidates = []
    if sdk:
        bt = Path(sdk) / "build-tools"
        if bt.is_dir():
            def version_key(entry: str):
                return tuple((0, int(p)) if p.isdigit() else (1, p)
                             for p in re.split(r"[.\-]", entry))
            for version in sorted(os.listdir(bt), key=version_key, reverse=True):
                candidates.append(bt / version / name)
    candidates.append(Path(name))
    for candidate in candidates:
        if candidate.is_file() and os.access(candidate, os.X_OK):
            return str(candidate)
    return None


def run_tool(tool: str, args: list[str]) -> tuple[int, str]:
    try:
        proc = subprocess.run([tool] + args, stdout=subprocess.PIPE,
                              stderr=subprocess.STDOUT, text=True, timeout=300, check=False)
        return proc.returncode, proc.stdout
    except (OSError, subprocess.SubprocessError) as exc:
        return 127, str(exc)


def source_audit(root: Path = ROOT) -> list[str]:
    """Static audit of signing separation and release metadata."""
    errors: list[str] = []
    gradle = (root / "app/build.gradle.kts").read_text(encoding="utf-8")
    changelog = (root / "CHANGELOG.md").read_text(encoding="utf-8")
    status = (root / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/StudioStatus.kt").read_text(encoding="utf-8")

    for needle, label in (
        (f'namespace = "{APP_ID}"', "namespace"),
        (f'applicationId = "{APP_ID}"', "applicationId"),
        (f'versionName = "{VERSION_NAME}"', "versionName"),
        (f"versionCode = {VERSION_CODE}", "versionCode"),
        ('minSdk = 29', "minSdk"),
        ('targetSdk = 36', "targetSdk"),
        ('create("production") {', "production signingConfig"),
        ('signingConfig = signingConfigs.getByName("production")', "playRelease signingConfig"),
        ('create("playRelease") {', "playRelease build type"),
        ('matchingFallbacks += listOf("release")', "playRelease library fallbacks"),
        ('":app:bundleRelease" in paths', "dev-signed AAB guard"),
    ):
        if needle not in gradle:
            errors.append(f"app/build.gradle.kts missing {label}")

    if not re.search(rf"^## {re.escape(VERSION_NAME)}-dev\b", changelog, re.M):
        errors.append("CHANGELOG.md version section drift")
    if f'const val MgsVersionName = "{VERSION_NAME}"' not in status:
        errors.append("StudioStatus.MgsVersionName drift")

    # The existing development release identity must remain only on `release`.
    if gradle.count('signingConfig = signingConfigs.getByName("debug")') != 1:
        errors.append("expected exactly one debug-signed build type (release)")
    if gradle.count('signingConfig = signingConfigs.getByName("production")') != 1:
        errors.append("expected exactly one production-signed build type (playRelease)")
    if 'abiFilters' in gradle:
        errors.append("unexpected abiFilters would drop native ABIs")

    # Production credentials must come only from protected env vars.
    for var in REQUIRED_ENV_VARS:
        if f'System.getenv("{var}")' not in gradle:
            errors.append(f"production signing does not read {var} from environment")
    if not re.search(r'storePassword = System\.getenv\("MGS_PRODUCTION_KEYSTORE_PASSWORD"\)', gradle):
        errors.append("production storePassword must come from env only")
    if not re.search(r'keyPassword = System\.getenv\("MGS_PRODUCTION_KEY_PASSWORD"\)', gradle):
        errors.append("production keyPassword must come from env only")
    if not re.search(r'keyAlias = System\.getenv\("MGS_PRODUCTION_KEY_ALIAS"\)', gradle):
        errors.append("production keyAlias must come from env only")
    if not re.search(r'storeFile = System\.getenv\("MGS_PRODUCTION_KEYSTORE"\)', gradle):
        errors.append("production storeFile must come from env only")

    # No hardcoded non-debug passwords/aliases anywhere in the build script.
    allowed_debug = ('storePassword = "android"', 'keyPassword = "android"', 'keyAlias = "androiddebugkey"')
    for match in re.finditer(r'(?:storePassword|keyPassword|keyAlias)\s*=\s*"([^"]+)"', gradle):
        line = gradle[gradle.rfind("\n", 0, match.start()) + 1: gradle.find("\n", match.end())].strip()
        if line not in allowed_debug:
            errors.append("hardcoded signing credential or alias in app/build.gradle.kts (non-debug)")

    # playRelease must not carry development-only configuration.
    play_block = gradle.partition('create("playRelease") {')[2].partition("\n        }")[0]
    for forbidden in ("applicationIdSuffix", "versionNameSuffix", "isDebuggable = true", "getByName(\"debug\")"):
        if forbidden in play_block:
            errors.append(f"development-only setting in playRelease: {forbidden}")
    return errors


def tracked_files(root: Path = ROOT) -> list[str]:
    proc = subprocess.run(["git", "ls-files", "-z"], cwd=root, stdout=subprocess.PIPE,
                          stderr=subprocess.PIPE, check=False)
    if proc.returncode != 0:
        return []
    return [name for name in proc.stdout.decode("utf-8", "replace").split("\0") if name]


def secret_scan(root: Path = ROOT, env: dict[str, str] | None = None) -> list[str]:
    """Look for exposed private signing material in tracked files and local reports."""
    env = os.environ if env is None else env
    secrets = active_secrets(env)
    findings: list[str] = []
    files = tracked_files(root)
    pinned_dev_key = "debug-signing/debug.keystore"
    for name in files:
        if name.lower().endswith((".jks", ".keystore")) and name != pinned_dev_key:
            findings.append(f"unexpected keystore tracked in Git: {name}")
        path = root / name
        if not path.is_file() or path.stat().st_size > 4 << 20:
            continue
        try:
            data = path.read_text(encoding="utf-8")
        except (UnicodeDecodeError, OSError):
            continue
        if PEM_PRIVATE_KEY.search(data):
            findings.append(f"private key PEM header in tracked file: {name}")
        for secret in secrets:
            if secret in data:
                findings.append(f"production credential value present in tracked file: {name} (value redacted)")

    # Also check local build/report outputs for leaked credential values.
    if secrets:
        report_dirs = [root / "app/build/outputs", root / "release-evidence"]
        for directory in report_dirs:
            if not directory.is_dir():
                continue
            for path in directory.rglob("*"):
                if not path.is_file() or path.stat().st_size > 8 << 20:
                    continue
                try:
                    data = path.read_text(encoding="utf-8", errors="ignore")
                except OSError:
                    continue
                for secret in secrets:
                    if secret in data:
                        findings.append(f"production credential value present in generated file: "
                                        f"{path.relative_to(root)} (value redacted)")
                        break
    return sorted(set(findings))


def verify_apk(path: Path, expected_cert: str | None = None,
               expect_production: bool = False) -> dict:
    result: dict = {"status": "BLOCKED", "path": str(path),
                    "sha256": sha256_of(path), "bytes": path.stat().st_size,
                    "errors": [], "blocked": [], "checks": {}}
    aapt, apksigner = find_tool("aapt"), find_tool("apksigner")
    if not aapt or not apksigner:
        result["blocked"].append("aapt/apksigner not found: set ANDROID_HOME to an Android SDK with build-tools")
        return result

    code, out = run_tool(aapt, ["dump", "badging", str(path)])
    out = redact_secrets(out)
    if code != 0:
        result["errors"].append("aapt dump badging failed")
    else:
        pkg = re.search(r"package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", out)
        sdk = re.search(r"sdkVersion:'(\d+)'", out)
        target = re.search(r"targetSdkVersion:'(\d+)'", out)
        result["checks"]["package"] = pkg.groups() if pkg else None
        result["checks"]["sdk"] = int(sdk.group(1)) if sdk else None
        result["checks"]["target_sdk"] = int(target.group(1)) if target else None
        if not pkg or pkg.group(1) != APP_ID or pkg.group(2) != str(VERSION_CODE) or pkg.group(3) != VERSION_NAME:
            result["errors"].append("APK application ID / version metadata mismatch")
        if not sdk or not target or int(sdk.group(1)) != 29 or int(target.group(1)) != 36:
            result["errors"].append("APK min/target SDK mismatch")

    code, out = run_tool(apksigner, ["verify", "--verbose", "--print-certs", str(path)])
    out = redact_secrets(out)
    cert_match = re.search(r"certificate SHA-256 digest:\s*(\S+)", out)
    cert = cert_match.group(1).lower() if cert_match else None
    result["checks"]["cert_sha256"] = cert
    schemes = re.findall(r"Verified using .*?: (true|false)", out)
    if code != 0 or "true" not in schemes or not cert:
        result["errors"].append("apksigner verify failed or no certificate fingerprint reported")
    else:
        if expected_cert and cert != expected_cert.lower():
            result["errors"].append("APK certificate does not match expected fingerprint")
        if expect_production and cert == DEV_CERT_SHA256:
            result["errors"].append("APK is signed with the public development key, not a production key")

    abis = sorted({parts[1] for parts in (n.split("/") for n in
                   zipfile.ZipFile(path).namelist()) if len(parts) >= 3 and parts[0] == "lib" and parts[1]})
    result["checks"]["abis"] = abis
    checked, elf_errors = inspect_apk(path)
    result["checks"]["elf64_checked"] = len(checked)
    result["checks"]["native_inventory"] = native_inventory(path)
    result["errors"].extend(elf_errors)
    result["status"] = "COMPLETE" if not result["errors"] else "FAILED"
    return result


def verify_aab(path: Path, expected_cert: str | None = None) -> dict:
    result: dict = {"status": "BLOCKED", "path": str(path),
                    "sha256": sha256_of(path), "bytes": path.stat().st_size,
                    "errors": [], "blocked": [], "checks": {}}
    with zipfile.ZipFile(path) as archive:
        names = archive.namelist()
    for required in ("BundleConfig.pb", "base/manifest/AndroidManifest.xml"):
        if required not in names:
            result["errors"].append(f"AAB missing required entry: {required}")
    result["checks"]["entries"] = len(names)
    result["checks"]["native_libs"] = sorted(
        n for n in names if n.startswith("base/lib/") and n.endswith(".so")
    )
    result["checks"]["abis"] = sorted({
        parts[2] for parts in (n.split("/") for n in result["checks"]["native_libs"])
        if len(parts) >= 4
    })

    bundletool = os.environ.get("BUNDLETOOL_JAR")
    if not bundletool or not Path(bundletool).is_file():
        result["blocked"].append("BUNDLETOOL_JAR not set: bundletool validate / manifest dump unavailable")
    else:
        code, out = run_tool("java", ["-jar", bundletool, "validate", "--bundle", str(path)])
        out = redact_secrets(out)
        result["checks"]["bundletool_validate_exit"] = code
        if code != 0:
            result["errors"].append("bundletool validate failed")
        for node, key in (("package", "package"), ("versionCode", "version_code"),
                          ("versionName", "version_name")):
            c, manifest_out = run_tool("java", ["-jar", bundletool, "dump", "manifest",
                                                "--bundle", str(path), f"--node={node}"])
            manifest_out = redact_secrets(manifest_out)
            if c == 0:
                result["checks"][key] = manifest_out.strip()
        pkg = result["checks"].get("package", "")
        if pkg and f'"{APP_ID}"' not in pkg and APP_ID not in pkg:
            result["errors"].append("AAB application ID mismatch")
        if result["checks"].get("version_code") != str(VERSION_CODE):
            result["errors"].append("AAB versionCode mismatch")
        if result["checks"].get("version_name") != VERSION_NAME:
            result["errors"].append("AAB versionName mismatch")

    # Certificate verification of an AAB upload key requires a tool that can
    # read the upload signature; never infer it from the keystore filename.
    apksigner = find_tool("apksigner")
    cert = None
    if apksigner:
        code, out = run_tool(apksigner, ["verify", "--verbose", "--print-certs", str(path)])
        out = redact_secrets(out)
        match = re.search(r"certificate SHA-256 digest:\s*(\S+)", out)
        if code == 0 and match:
            cert = match.group(1).lower()
    result["checks"]["cert_sha256"] = cert
    if expected_cert:
        if not cert:
            result["blocked"].append("AAB certificate fingerprint unavailable (apksigner cannot read this AAB); "
                                     "verify via bundletool-generated APK or Play Console")
        elif cert != expected_cert.lower():
            result["errors"].append("AAB certificate does not match expected fingerprint")
    result["status"] = "COMPLETE" if not result["errors"] and not result["blocked"] else (
        "FAILED" if result["errors"] else "BLOCKED")
    return result


def print_report(source_errors: list[str], secret_findings: list[str],
                 apk: dict | None, aab: dict | None) -> int:
    print("Phase 06 local Play signing verification")
    print(f"source audit: {'COMPLETE / PASS' if not source_errors else 'FAILED'}")
    for error in source_errors:
        print(f"  ERROR: {redact_secrets(error)}")
    print(f"secret scan: {'COMPLETE / PASS' if not secret_findings else 'FAILED'}")
    for finding in secret_findings:
        print(f"  ERROR: {redact_secrets(finding)}")
    for label, report in (("APK", apk), ("AAB", aab)):
        if report is None:
            continue
        print(f"{label} verification: {report['status']} "
              f"(sha256={report['sha256']}, bytes={report['bytes']})")
        for error in report["errors"]:
            print(f"  ERROR: {redact_secrets(error)}")
        for blocked in report["blocked"]:
            print(f"  BLOCKED: {redact_secrets(blocked)}")
        print(f"  checks: {redact_secrets(json.dumps(report['checks'], sort_keys=True))}")
    return 0 if not source_errors and not secret_findings and all(
        r is None or r["status"] == "COMPLETE" for r in (apk, aab)) else 1


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", action="store_true", help="Run source and secret audits (default)")
    parser.add_argument("--apk", type=Path, help="Verify a built APK")
    parser.add_argument("--aab", type=Path, help="Verify a built AAB")
    parser.add_argument("--expected-cert", help="Expected certificate SHA-256 (public fingerprint)")
    parser.add_argument("--expect-production", action="store_true",
                        help="Require that an APK is NOT signed with the public development certificate")
    args = parser.parse_args(argv)
    if not (args.source or args.apk or args.aab):
        args.source = True
    source_errors = source_audit() if args.source else []
    secret_findings = secret_scan()
    apk = verify_apk(args.apk, args.expected_cert, args.expect_production) if args.apk else None
    aab = verify_aab(args.aab, args.expected_cert) if args.aab else None
    return print_report(source_errors, secret_findings, apk, aab)


if __name__ == "__main__":
    sys.exit(main())
