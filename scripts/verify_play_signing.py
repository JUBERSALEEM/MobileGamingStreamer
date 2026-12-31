#!/usr/bin/env python3
"""Phase 06 local signing / AAB verification (source audit + artifact checks).

Never prints, logs, or writes signing credential values. Artifact checks are
BLOCKED when Android build-tools / bundletool are unavailable; they are never
simulated as passing.

Usage:
  python3 scripts/verify_play_signing.py --source
  python3 scripts/verify_play_signing.py --source --apk <apk> [--aab <aab>] \\
      [--expected-cert <sha256>] [--expect-production]
  python3 scripts/verify_play_signing.py --source --aab <aab> --expected-cert <sha256>

APK verification uses aapt + apksigner (APK Signature Schemes).
AAB verification uses jarsigner -verify + keytool -printcert -jarfile (JAR
upload signature) and bundletool dump manifest (package identity).
"""
from __future__ import annotations

import argparse
import base64
import binascii
import hashlib
import hmac
import json
import os
import re
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

from verify_native_pages import inspect_apk, native_inventory

ROOT = Path(__file__).resolve().parents[1]
APP_ID = "com.jubersaleem.mobilegamingstreamer"
VERSION_NAME = "0.5.94"
VERSION_CODE = 105
DEV_CERT_SHA256 = "9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b"
REQUIRED_ENV_VARS = (
    "MGS_PRODUCTION_KEYSTORE",
    "MGS_PRODUCTION_KEYSTORE_PASSWORD",
    "MGS_PRODUCTION_KEY_ALIAS",
    "MGS_PRODUCTION_KEY_PASSWORD",
)
SECRET_ENV_VARS = REQUIRED_ENV_VARS[1:]
# Supported PEM private-key header/footer labels (RSA, EC, OPENSSH, DSA,
# generic PRIVATE KEY and ENCRYPTED PRIVATE KEY variants).
PEM_KEY_LABEL = r"(?:ENCRYPTED )?(?:RSA |EC |OPENSSH |DSA )?PRIVATE KEY"
PEM_PRIVATE_KEY = re.compile(rf"-----BEGIN {PEM_KEY_LABEL}-----")
# Matching BEGIN/END label via backreference; spans header, multiline body
# and footer as one unit. Also used by secret_scan to require a real PEM block
# (not a quoted header literal in test code).
PEM_PRIVATE_KEY_BLOCK = re.compile(
    rf"-----BEGIN ({PEM_KEY_LABEL})-----[\s\S]*?-----END \1-----"
)
REDACTED = "[REDACTED]"


def active_secrets(env: dict[str, str] | None = None) -> list[str]:
    env = os.environ if env is None else env
    return sorted({value for key in SECRET_ENV_VARS if (value := env.get(key)) and len(value) >= 4},
                  key=len, reverse=True)


def redact_secrets(text: str, secrets: list[str] | None = None) -> str:
    """Remove complete PEM private-key blocks, standalone headers and secret values."""
    secrets = active_secrets() if secrets is None else secrets
    output = PEM_PRIVATE_KEY_BLOCK.sub(REDACTED, str(text))
    output = PEM_PRIVATE_KEY.sub(REDACTED, output)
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
    located = shutil.which(name)
    if located:
        candidates.append(Path(located))
    for candidate in candidates:
        if candidate.is_file() and os.access(candidate, os.X_OK):
            return str(candidate)
    return None


def java_executable() -> str | None:
    override = os.environ.get("MGS_JAVA")
    if override and Path(override).is_file() and os.access(override, os.X_OK):
        return override
    java_home = os.environ.get("JAVA_HOME")
    if java_home:
        candidate = Path(java_home) / "bin" / "java"
        if candidate.is_file() and os.access(candidate, os.X_OK):
            return str(candidate)
    return shutil.which("java")


def normalize_fingerprint(value: str) -> str | None:
    """Accept colon-separated, spaced or bare SHA-256 hex; return 64 lowercase hex."""
    text = value.strip()
    if "=" in text:
        text = text.rsplit("=", 1)[1]
    cleaned = re.sub(r"[^0-9a-fA-F]", "", text)
    return cleaned.lower() if len(cleaned) == 64 else None


def short_diagnostic(out: str, limit: int = 240) -> str:
    return redact_secrets(" | ".join(line.strip() for line in out.splitlines() if line.strip()))[:limit]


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
        if PEM_PRIVATE_KEY_BLOCK.search(data):
            findings.append(f"private key PEM block in tracked file: {name}")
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


def aab_signature_entries(path: Path) -> tuple[list[str], list[str]]:
    """Inspect JAR signature entries in the AAB archive (structure only)."""
    with zipfile.ZipFile(path) as archive:
        names = archive.namelist()
    upper = [name.upper() for name in names]
    sf = [name for name, up in zip(names, upper)
          if up.startswith("META-INF/") and up.endswith(".SF")
          and "/" not in up[len("META-INF/"):]]
    blocks = [name for name, up in zip(names, upper)
              if up.startswith("META-INF/") and up.endswith((".RSA", ".DSA", ".EC"))
              and "/" not in up[len("META-INF/"):]]
    return sf, blocks


def _is_jar_signature_metadata(name: str) -> bool:
    """Legitimate top-level JAR signature metadata files (never payload)."""
    upper = name.upper()
    if not upper.startswith("META-INF/"):
        return False
    base = upper[len("META-INF/"):]
    if not base or "/" in base:
        return False
    return (base == "MANIFEST.MF" or base.endswith(".SF")
            or base.endswith((".RSA", ".DSA", ".EC")) or base.startswith("SIG-"))


MANIFEST_DIGEST_ATTRS = (("sha-256-digest-manifest", hashlib.sha256),
                         ("sha1-digest-manifest", hashlib.sha1))
SECTION_DIGEST_ATTRS = (("sha-256-digest", hashlib.sha256),
                        ("sha1-digest", hashlib.sha1))


class JarManifestError(ValueError):
    """Malformed or ambiguous JAR manifest / .SF structure."""


class JarManifest:
    """Byte-preserving RFC822 JAR manifest parser (MANIFEST.MF or .SF)."""

    __slots__ = ("main_attrs", "main_raw", "sections", "section_raw", "eol")

    def __init__(self, main_attrs: dict[str, str], main_raw: bytes,
                 sections: dict[str, dict[str, str]], section_raw: dict[str, bytes],
                 eol: bytes):
        self.main_attrs = main_attrs
        self.main_raw = main_raw
        self.sections = sections
        self.section_raw = section_raw
        self.eol = eol

    @classmethod
    def parse(cls, raw: bytes) -> "JarManifest":
        if not raw:
            raise JarManifestError("empty JAR manifest")
        first_lf = raw.find(b"\n")
        if first_lf == -1:
            raise JarManifestError("JAR manifest has no line endings")
        eol = b"\r\n" if first_lf > 0 and raw[first_lf - 1] == 13 else b"\n"
        parts = raw.split(eol)
        if parts[-1] != b"":
            raise JarManifestError("JAR manifest final line is not terminated")
        lines = [(part, eol) for part in parts[:-1]]
        for content, _ in lines:
            if b"\r" in content or b"\n" in content:
                raise JarManifestError("mixed or unsupported JAR manifest line endings")

        main_attrs: dict[str, str] = {}
        main_raw = b""
        sections: dict[str, dict[str, str]] = {}
        section_raw: dict[str, bytes] = {}
        cur_attrs: dict[str, str] = {}
        cur_raw = bytearray()
        cur_name: str | None = None
        last_key: str | None = None
        section_count = 0

        for content, eol_bytes in lines:
            line_bytes = content + eol_bytes
            if content == b"":
                if not cur_raw:
                    raise JarManifestError("empty or ambiguous manifest section separator")
                cur_raw.extend(line_bytes)
                if section_count == 0:
                    if cur_name is not None:
                        raise JarManifestError("manifest has no main section")
                    main_attrs = cur_attrs
                    main_raw = bytes(cur_raw)
                    section_count += 1
                else:
                    if cur_name is None:
                        raise JarManifestError("named manifest section missing Name attribute")
                    if cur_name in sections:
                        raise JarManifestError(f"duplicate manifest section name: {cur_name[:120]}")
                    sections[cur_name] = cur_attrs
                    section_raw[cur_name] = bytes(cur_raw)
                    section_count += 1
                cur_attrs, cur_raw, cur_name, last_key = {}, bytearray(), None, None
                continue
            if content.startswith(b" "):
                if last_key is None:
                    raise JarManifestError("manifest continuation line without preceding attribute")
                try:
                    extra = content[1:].decode("utf-8")
                except UnicodeDecodeError as exc:
                    raise JarManifestError("non-UTF-8 manifest continuation line") from exc
                cur_attrs[last_key] = cur_attrs.get(last_key, "") + extra
                if last_key == "name":
                    cur_name = cur_attrs["name"]
                cur_raw.extend(line_bytes)
                continue
            if b":" not in content:
                raise JarManifestError("malformed manifest attribute line")
            key_b, _, value_b = content.partition(b":")
            try:
                key = key_b.decode("ascii")
                value = value_b.decode("utf-8")
            except UnicodeDecodeError as exc:
                raise JarManifestError("non-ASCII attribute name or non-UTF-8 value") from exc
            if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9-]*", key):
                raise JarManifestError("malformed manifest attribute name")
            key_norm = key.lower()
            if key_norm in cur_attrs:
                raise JarManifestError("duplicate attribute in manifest section")
            if value.startswith(" "):
                value = value[1:]
            if section_count > 0 and cur_name is None and key_norm != "name":
                raise JarManifestError("named manifest section does not begin with Name attribute")
            cur_attrs[key_norm] = value
            if key_norm == "name":
                cur_name = value
            last_key = key_norm
            cur_raw.extend(line_bytes)
        if cur_raw:
            raise JarManifestError("unterminated manifest section (missing blank line)")
        if section_count == 0:
            raise JarManifestError("JAR manifest contains no sections")
        return cls(main_attrs, main_raw, sections, section_raw, eol)


def _parse_jar_sections(raw: bytes) -> tuple[dict[str, str], dict[str, dict[str, str]]]:
    """Compatibility wrapper returning main + named attributes."""
    parsed = JarManifest.parse(raw)
    return parsed.main_attrs, parsed.sections


def _digest_matches(value: str, data: bytes, hasher) -> bool:
    """Strict base64 decoding and constant-time digest comparison."""
    try:
        expected = base64.b64decode(value.strip(), validate=True)
    except (binascii.Error, ValueError):
        return False
    return hmac.compare_digest(expected, hasher(data).digest())


def _payload_digest_errors(manifest: JarManifest, path: Path,
                           payload: list[str]) -> tuple[list[str], dict[str, bytes]]:
    """Verify each payload entry's MANIFEST.MF section digest against its bytes."""
    errors: list[str] = []
    digests: dict[str, bytes] = {}
    with zipfile.ZipFile(path) as archive:
        for name in payload:
            section = manifest.sections.get(name)
            if section is None:
                errors.append(f"unsigned AAB payload entry (missing manifest section): {name}")
                continue
            data = archive.read(name)
            digests[name] = data
            supported = dict(SECTION_DIGEST_ATTRS)
            supported_present = 0
            for key, value in section.items():
                if not key.endswith("-digest") or key.endswith("-digest-manifest"):
                    continue  # non-digest metadata / unrelated attributes
                hasher = supported.get(key)
                if hasher is None:
                    errors.append(f"unsupported payload digest in MANIFEST.MF for {name}: {key}")
                    continue
                supported_present += 1
                if not _digest_matches(value, data, hasher):
                    errors.append(f"tampered AAB payload entry ({key} mismatch or malformed base64): {name}")
            if supported_present == 0:
                errors.append(f"unsigned AAB payload entry (missing manifest digest): {name}")
    return errors, digests


def _valid_signature_files(archive: zipfile.ZipFile, sf: list[str], blocks: list[str],
                           manifest: JarManifest, manifest_bytes: bytes) -> tuple[list[JarManifest], list[str]]:
    """Validate every .SF independently against exact raw manifest bytes."""
    valid: list[JarManifest] = []
    errors: list[str] = []
    block_bases = {
        block[len("META-INF/"):].rsplit(".", 1)[0].upper()
        for block in blocks
    }
    for sf_name in sf:
        sf_base = sf_name[len("META-INF/"):].rsplit(".", 1)[0].upper()
        if sf_base not in block_bases:
            errors.append(f"{sf_name} has no matching signature block")
            continue
        try:
            sf_manifest = JarManifest.parse(archive.read(sf_name))
        except JarManifestError as exc:
            errors.append(f"malformed {sf_name}: {exc}")
            continue
        sf_ok = True
        whole_valid = False
        present_whole = [(key, hasher) for key, hasher in MANIFEST_DIGEST_ATTRS
                         if key in sf_manifest.main_attrs]
        for key in sf_manifest.main_attrs:
            if key.endswith("-digest-manifest") and key not in dict(MANIFEST_DIGEST_ATTRS):
                errors.append(f"unsupported whole-manifest digest in {sf_name}: {key}")
                sf_ok = False
        for key, hasher in present_whole:
            if not _digest_matches(sf_manifest.main_attrs[key], manifest_bytes, hasher):
                errors.append(f"invalid whole-manifest digest in {sf_name} ({key})")
                sf_ok = False
            else:
                whole_valid = True
        for sec_name, sec_attrs in sf_manifest.sections.items():
            raw_section = manifest.section_raw.get(sec_name)
            if raw_section is None:
                errors.append(f"{sf_name} references missing manifest section: {sec_name[:120]}")
                sf_ok = False
                continue
            present_section = [(key, hasher) for key, hasher in SECTION_DIGEST_ATTRS
                               if key in sec_attrs]
            for key in sec_attrs:
                if (key.endswith("-digest") and not key.endswith("-digest-manifest")
                        and key not in dict(SECTION_DIGEST_ATTRS)):
                    errors.append(f"unsupported section digest in {sf_name} for {sec_name[:120]}: {key}")
                    sf_ok = False
            if not present_section:
                errors.append(f"{sf_name} section for {sec_name[:120]} has no supported digest")
                sf_ok = False
                continue
            for key, hasher in present_section:
                if not _digest_matches(sec_attrs[key], raw_section, hasher):
                    errors.append(f"{sf_name} section digest mismatch for {sec_name[:120]} ({key})")
                    sf_ok = False
        if sf_ok:
            valid.append(sf_manifest)
    return valid, errors


def aab_signature_coverage_errors(path: Path) -> list[str]:
    """Verify every AAB payload entry is covered by a cryptographically valid digest."""
    with zipfile.ZipFile(path) as archive:
        sf, blocks = aab_signature_entries(path)
        if not sf or not blocks:
            return ["AAB is missing JAR signature metadata (*.SF / *.RSA|DSA|EC)"]
        try:
            manifest_raw = archive.read("META-INF/MANIFEST.MF")
            manifest = JarManifest.parse(manifest_raw)
        except KeyError:
            return ["AAB is missing META-INF/MANIFEST.MF"]
        except JarManifestError as exc:
            return [f"malformed META-INF/MANIFEST.MF: {exc}"]

        payload = [name for name in archive.namelist()
                   if not name.endswith("/") and not _is_jar_signature_metadata(name)]
        errors: list[str] = []
        if not payload:
            errors.append("AAB contains no payload entries")

        valid_sf, sf_errors = _valid_signature_files(archive, sf, blocks, manifest, manifest_raw)
        errors.extend(sf_errors)
        payload_errors, _ = _payload_digest_errors(manifest, path, payload)
        errors.extend(payload_errors)

        # Each accepted coverage path must come from one valid .SF file whose
        # whole-manifest digest matches manifest.main_raw OR whose per-section
        # digest matches the exact raw bytes of that manifest section.
        whole_valid = any(
            any(key in sf_file.main_attrs for key, _ in MANIFEST_DIGEST_ATTRS)
            for sf_file in valid_sf
        )
        for name in payload:
            if name not in manifest.section_raw:
                continue  # already reported by _payload_digest_errors
            covered = whole_valid or any(name in sf_file.sections for sf_file in valid_sf)
            if not covered:
                errors.append(f"partially unsigned AAB: {name} lacks valid signature coverage")
        return errors


def verify_aab_signature(path: Path, expected_cert: str | None = None) -> dict:
    """Verify the AAB JAR upload signature with jarsigner + keytool, never apksigner."""
    out: dict = {"status": "BLOCKED", "cert_sha256": None,
                 "errors": [], "blocked": [], "tool": "jarsigner -verify / keytool -printcert -jarfile"}
    jarsigner, keytool = find_tool("jarsigner"), find_tool("keytool")
    if not jarsigner or not keytool:
        out["blocked"].append(
            "jarsigner/keytool not found: install a JDK and set JAVA_HOME or PATH "
            "(required to verify the AAB JAR upload signature)"
        )
        return out

    try:
        sf, blocks = aab_signature_entries(path)
    except (zipfile.BadZipFile, OSError) as exc:
        out["errors"].append(f"AAB archive cannot be read: {short_diagnostic(str(exc))}")
        out["status"] = "FAILED"
        return out
    if not sf or not blocks:
        out["errors"].append("AAB is unsigned or has incomplete JAR signature metadata "
                             "(missing META-INF/*.SF or signature block)")
        out["status"] = "FAILED"
        return out
    out["checks"] = {"signature_files": sf, "signature_blocks": blocks}

    # Defense in depth: check actual JAR digest coverage of every payload
    # entry independently of jarsigner's human-readable phrasing.
    coverage_errors = aab_signature_coverage_errors(path)
    if coverage_errors:
        out["errors"].extend(coverage_errors)
        out["status"] = "FAILED"
        return out
    out["checks"]["payload_coverage"] = "COMPLETE"

    code, output = run_tool(jarsigner, ["-verify", "-verbose", "-certs", str(path)])
    output = redact_secrets(output)
    if code != 0 or "jar verified" not in output.lower():
        out["errors"].append(f"jarsigner -verify failed (exit {code}): {short_diagnostic(output)}")
        out["status"] = "FAILED"
        return out
    # JDK versions phrase partial-signature warnings differently; reject any
    # unsigned-entry / incomplete-integrity warning even when exit is 0 and
    # "jar verified." appears. Self-signed / untrusted-chain warnings are OK.
    rejection_markers = (
        "jar is unsigned", "signature is invalid", "invalid signature",
        "tampered", "digest error", "verification failed", "is not signed",
        "unsigned entries", "unsigned entry", "not been integrity-checked",
        "not integrity checked", "not integrity-checked",
        "entries not listed in manifest", "partially signed",
        "missing signature", "without a signature",
    )
    lowered = output.lower()
    for marker in rejection_markers:
        if marker in lowered:
            out["errors"].append(f"jarsigner reported {marker}: {short_diagnostic(output)}")
            out["status"] = "FAILED"
            return out

    code, cert_out = run_tool(keytool, ["-printcert", "-jarfile", str(path)])
    cert_out = redact_secrets(cert_out)
    if code != 0:
        out["errors"].append(f"keytool -printcert -jarfile failed (exit {code}): {short_diagnostic(cert_out)}")
        out["status"] = "FAILED"
        return out
    fingerprints = {
        normalized for line in cert_out.splitlines()
        if (match := re.match(r"^\s*SHA256:\s*(.+)$", line, re.I))
        and (normalized := normalize_fingerprint(match.group(1)))
    }
    if len(fingerprints) != 1:
        out["errors"].append(
            f"expected exactly one AAB signer certificate SHA-256 fingerprint, found {len(fingerprints)}: "
            + (short_diagnostic(cert_out) if not fingerprints else "multiple signer identities")
        )
        out["status"] = "FAILED"
        return out
    cert = fingerprints.pop()
    out["cert_sha256"] = cert
    if expected_cert is not None:
        wanted = normalize_fingerprint(expected_cert)
        if not wanted:
            out["errors"].append("--expected-cert is not a valid SHA-256 hex fingerprint")
        elif cert != wanted:
            out["errors"].append("AAB JAR signer certificate does not match expected fingerprint")
    out["status"] = "FAILED" if out["errors"] else "COMPLETE"
    return out


def parse_bundletool_node(node: str, output: str) -> str | None:
    """Parse a single bundletool dump manifest --node=<node> value."""
    text = output.strip()
    if not text or len(text.splitlines()) != 1:
        return None
    value = text.strip()
    if len(value) >= 2 and value[0] == value[-1] and value[0] in ("'", '"'):
        value = value[1:-1].strip()
    if node == "versionCode":
        return value if re.fullmatch(r"\d+", value) else None
    return value or None


def verify_aab_identity(path: Path) -> dict:
    """Require successful bundletool validate + exact package/version manifest values."""
    out: dict = {"status": "BLOCKED", "errors": [], "blocked": [], "checks": {}}
    bundletool = os.environ.get("BUNDLETOOL_JAR")
    java = java_executable()
    if not bundletool or not Path(bundletool).is_file() or not java:
        out["blocked"].append(
            "BUNDLETOOL_JAR (or java/JAVA_HOME/MGS_JAVA) unavailable: "
            "bundletool validate and manifest dump required for AAB package identity"
        )
        return out
    if str(path) in ("-", ""):
        out["errors"].append("invalid AAB path")
        out["status"] = "FAILED"
        return out

    code, validate_out = run_tool(java, ["-jar", bundletool, "validate", "--bundle", str(path)])
    out["checks"]["bundletool_validate_exit"] = code
    if code != 0:
        out["errors"].append(f"bundletool validate failed (exit {code}): {short_diagnostic(validate_out)}")
        out["status"] = "FAILED"
        return out

    expected = {"package": APP_ID, "versionCode": str(VERSION_CODE), "versionName": VERSION_NAME}
    keys = {"package": "package", "versionCode": "version_code", "versionName": "version_name"}
    for node, want in expected.items():
        code, raw = run_tool(java, ["-jar", bundletool, "dump", "manifest",
                                    "--bundle", str(path), f"--node={node}"])
        raw = redact_secrets(raw)
        if code != 0:
            out["errors"].append(
                f"bundletool dump manifest --node={node} failed (exit {code}): {short_diagnostic(raw)}"
            )
            continue
        parsed = parse_bundletool_node(node, raw)
        if parsed is None:
            out["errors"].append(
                f"bundletool dump manifest --node={node} returned empty or malformed output: "
                f"{short_diagnostic(raw) or '<empty>'}"
            )
            continue
        out["checks"][keys[node]] = parsed
        if parsed != want:
            out["errors"].append(f"AAB {keys[node]} mismatch: expected {want}, got {parsed[:120]}")
    out["status"] = "FAILED" if out["errors"] else "COMPLETE"
    return out


def verify_aab(path: Path, expected_cert: str | None = None) -> dict:
    result: dict = {"status": "BLOCKED", "path": str(path),
                    "sha256": sha256_of(path), "bytes": path.stat().st_size,
                    "errors": [], "blocked": [], "checks": {}}
    try:
        with zipfile.ZipFile(path) as archive:
            names = archive.namelist()
    except (zipfile.BadZipFile, OSError) as exc:
        result["errors"].append(f"AAB archive cannot be read: {short_diagnostic(str(exc))}")
        result["status"] = "FAILED"
        return result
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

    signature = verify_aab_signature(path, expected_cert)
    result["errors"].extend(signature["errors"])
    result["blocked"].extend(signature["blocked"])
    result["checks"]["jar_signature"] = signature["status"]
    result["checks"]["signature_files"] = signature.get("checks", {}).get("signature_files", [])
    result["checks"]["signature_blocks"] = signature.get("checks", {}).get("signature_blocks", [])
    result["checks"]["payload_coverage"] = signature.get("checks", {}).get("payload_coverage")
    result["checks"]["cert_sha256"] = signature["cert_sha256"]

    identity = verify_aab_identity(path)
    result["errors"].extend(identity["errors"])
    result["blocked"].extend(identity["blocked"])
    result["checks"].update(identity["checks"])

    if result["errors"]:
        result["status"] = "FAILED"
    elif result["blocked"]:
        result["status"] = "BLOCKED"
    else:
        result["status"] = "COMPLETE"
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
