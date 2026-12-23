#!/usr/bin/env python3
"""Per-build APK packaging attestation (P0 install-failure gate).

Runs in CI after :app:assemble<Variant>. Verifies the APK that Gradle
produced and records API-visible evidence (step summary + ::notice
annotations), so packaging facts survive even when CI logs are
unreachable. Hard-fails the build on any integrity failure.

Checks:
  1. SHA-256 + byte size of the APK (recorded for user verification).
  2. apksigner verify --verbose --print-certs (scheme matrix + signer).
  3. zipalign -c -P 16 4 (16 KB native pages + ordinary 4-byte alignment).
     ELF64 PT_LOAD alignment for every packaged arm64-v8a/x86_64 library.
  4. aapt dump badging package line (id/version/SDK ground truth).
  5. DEX integrity per classesN.dex: magic, adler32 checksum, SHA-1
     signature, method_ids/class_defs counts (pure-python parse).
  6. Byte equality between the Gradle output and the renamed upload copy.
  7. Native ABI inventory from the APK's lib/ entries plus the
     badging native-code/application-label lines (universal-vs-split
     and device-compat evidence; informational, never fails).

Usage: packaging_attestation.py <apk> [<upload-copy>]
Exit 0 on pass (warnings allowed), 1 on any failure.
"""

import hashlib
import json
import os
import re
import struct
import subprocess
import sys
import zipfile
import zlib
from verify_native_pages import inspect_apk_report

# 64K method-ref limit is PER classesN.dex (multidex APKs carry many).
METHOD_REF_WARN_PER_DEX = 60000


def emit(path, message):
    safe = str(message).replace("%", "%25").replace("\n", " ")
    print("::notice file=%s::%s" % (path, safe))


def fail(path, message):
    safe = str(message).replace("%", "%25").replace("\n", " ")
    print("::error file=%s::%s" % (path, safe))


class Summary:
    def __init__(self):
        self.lines = []

    def add(self, text):
        print(text)
        self.lines.append(text)

    def flush(self):
        path = os.environ.get("GITHUB_STEP_SUMMARY")
        if not path:
            return
        try:
            with open(path, "a", encoding="utf-8") as handle:
                handle.write("## Packaging attestation\n")
                for line in self.lines:
                    handle.write("- %s\n" % line)
        except OSError as exc:
            print("::warning::could not write step summary: %s" % exc)


def find_tool(name):
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    search = []
    if sdk:
        bt = os.path.join(sdk, "build-tools")
        if os.path.isdir(bt):
            # Numeric version sort: lexicographic '9.0.0' > '36.0.0'.
            def version_key(entry):
                return tuple((0, int(part)) if part.isdigit() else (1, part)
                             for part in re.split(r"[.\-]", entry))
            for version in sorted(os.listdir(bt), key=version_key, reverse=True):
                search.append(os.path.join(bt, version, name))
    search.append(name)
    for candidate in search:
        if os.path.isfile(candidate) and os.access(candidate, os.X_OK):
            return candidate
    return None


def run_tool(tool, args):
    proc = subprocess.run(
        [tool] + args,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
        timeout=300,
    )
    return proc.returncode, proc.stdout


def sha256_of(path):
    digest = hashlib.sha256()
    with open(path, "rb") as handle:
        for chunk in iter(lambda: handle.read(1 << 20), b""):
            digest.update(chunk)
    return digest.hexdigest()


def check_dex(apk_path, summary):
    """Verify each classesN.dex header: magic, checksum, signature."""
    ok = True
    total_methods = 0
    total_classes = 0
    max_per_dex = 0
    dex_names = []
    with zipfile.ZipFile(apk_path) as archive:
        for info in archive.infolist():
            if re.fullmatch(r"classes\d*\.dex", info.filename):
                dex_names.append(info.filename)
    if not dex_names:
        fail("packaging", "no classesN.dex entries found in APK")
        return False
    with zipfile.ZipFile(apk_path) as archive:
        for name in sorted(dex_names):
            raw = archive.read(name)
            if len(raw) < 112:
                fail("packaging", "%s truncated (%d bytes)" % (name, len(raw)))
                ok = False
                continue
            magic = raw[0:8]
            if magic not in (b"dex\n035\x00", b"dex\n037\x00", b"dex\n038\x00", b"dex\n039\x00"):
                fail("packaging", "%s bad magic %r" % (name, magic))
                ok = False
                continue
            (stored_adler,) = struct.unpack_from("<I", raw, 8)
            actual_adler = zlib.adler32(raw[12:]) & 0xFFFFFFFF
            if stored_adler != actual_adler:
                fail(
                    "packaging",
                    "%s adler32 mismatch stored=%08x actual=%08x"
                    % (name, stored_adler, actual_adler),
                )
                ok = False
                continue
            stored_sig = raw[12:32]
            actual_sig = hashlib.sha1(raw[32:]).digest()
            if stored_sig != actual_sig:
                fail("packaging", "%s SHA-1 signature mismatch" % name)
                ok = False
                continue
            # DEX header map: method_ids_size @88, class_defs_size @96
            # (magic 8, checksum 4, signature 20, then 4-byte fields from 32).
            (method_ids_size,) = struct.unpack_from("<I", raw, 88)
            (class_defs_size,) = struct.unpack_from("<I", raw, 96)
            total_methods += method_ids_size
            total_classes += class_defs_size
            if method_ids_size > max_per_dex:
                max_per_dex = method_ids_size
            summary.add(
                "%s OK (%d bytes, %d methods, %d classes)"
                % (name, len(raw), method_ids_size, class_defs_size)
            )
    summary.add(
        "DEX total: %d files, %d method refs, %d classes"
        % (len(dex_names), total_methods, total_classes)
    )
    emit(
        "packaging",
        "DEX %d files %d methods %d classes (max %d/dex)"
        % (len(dex_names), total_methods, total_classes, max_per_dex),
    )
    if max_per_dex > METHOD_REF_WARN_PER_DEX:
        emit(
            "packaging",
            "WARNING one classesN.dex holds %d method refs (64K per-DEX limit approaching)"
            % max_per_dex,
        )
    return ok


def main(argv):
    if len(argv) < 2:
        print("usage: packaging_attestation.py <apk> [<upload-copy>]")
        return 1
    apk = argv[1]
    copy = argv[2] if len(argv) > 2 else None
    summary = Summary()
    failures = 0

    if not os.path.isfile(apk):
        fail("packaging", "APK not found: %s" % apk)
        return 1

    digest = sha256_of(apk)
    size = os.path.getsize(apk)
    summary.add("APK %s (%d bytes)" % (os.path.basename(apk), size))
    summary.add("SHA-256 %s" % digest)
    emit("packaging", "SHA-256 %s" % digest)

    apksigner = find_tool("apksigner")
    if apksigner is None:
        fail("packaging", "apksigner not found under ANDROID_HOME/build-tools")
        failures += 1
    else:
        code, out = run_tool(apksigner, ["verify", "--verbose", "--print-certs", apk])
        schemes = re.findall(r"Verified using .*?: (true|false)", out)
        cert = None
        match = re.search(r"certificate SHA-256 digest: (\S+)", out)
        if match:
            cert = match.group(1)
        summary.add("apksigner exit=%d schemes=%s" % (code, ",".join(schemes)))
        emit("packaging", "apksigner exit=%d cert=%s" % (code, cert or "none"))
        if code != 0 or "true" not in schemes:
            fail("packaging", "apksigner verify failed: %s" % out.strip()[-300:])
            failures += 1
        elif cert:
            summary.add("signer cert SHA-256 %s" % cert)

    zipalign = find_tool("zipalign")
    if zipalign is None:
        fail("packaging", "zipalign not found under ANDROID_HOME/build-tools")
        failures += 1
    else:
        code, out = run_tool(zipalign, ["-c", "-P", "16", "4", apk])
        summary.add("zipalign -c -P 16 4 exit=%d" % code)
        emit("packaging", "zipalign exit=%d" % code)
        if code != 0:
            fail("packaging", "zipalign check failed: %s" % out.strip()[-300:])
            failures += 1

    aapt = find_tool("aapt")
    if aapt is None:
        fail("packaging", "aapt not found under ANDROID_HOME/build-tools")
        failures += 1
    else:
        code, out = run_tool(aapt, ["dump", "badging", apk])
        package_line = ""
        sdk_line = ""
        native_line = ""
        label_line = ""
        for line in out.splitlines():
            if line.startswith("package:"):
                package_line = line
            if line.startswith("sdkVersion:") or line.startswith("targetSdkVersion:"):
                sdk_line += " " + line
            if line.startswith("native-code:"):
                native_line = line
            if line.startswith("application-label:"):
                label_line = line
        summary.add("aapt %s%s" % (package_line, sdk_line))
        emit("packaging", "aapt %s%s" % (package_line, sdk_line))
        if native_line:
            summary.add("aapt %s" % native_line)
        if label_line:
            summary.add("aapt %s" % label_line)
        if code != 0 or not package_line:
            fail("packaging", "aapt dump badging failed")
            failures += 1

    with zipfile.ZipFile(apk) as archive:
        abi_names = sorted(
            {
                parts[1]
                for parts in (
                    info.filename.split("/")
                    for info in archive.infolist()
                    if info.filename.startswith("lib/")
                )
                if len(parts) >= 3 and parts[1]
            }
        )
    if abi_names:
        summary.add("native ABIs in lib/: %s" % ", ".join(abi_names))
        emit("packaging", "native ABIs %s" % ",".join(abi_names))
    else:
        summary.add("native ABIs in lib/: none (pure bytecode)")
        emit("packaging", "native ABIs none")

    native = inspect_apk_report(apk)
    native_errors = native["errors"]
    summary.add("ELF 16 KB check: %d packaged 64-bit libraries (PT_LOAD, GNU_RELRO, ZIP, ABI)"
                % len(native["elf64_checked"]))
    emit("packaging", "ELF 16 KB check: %d packaged 64-bit libraries" % len(native["elf64_checked"]))
    if not native["libraries"]:
        summary.add("native libraries in lib/: none (pure bytecode; not runtime-certified)")
        emit("packaging", "native libraries in lib/: none")
    for error in native_errors:
        fail("packaging", error)
        failures += 1
    native_report = {
        "artifact_sha256": digest, "artifact_bytes": size,
        "source_commit": os.environ.get("GITHUB_SHA"),
        "libraries": native["libraries"],
        "library_count": native["library_count"],
        "abi_inventory": native["abi_inventory"],
        "elf64_checked": native["elf64_checked"],
        "elf64_alignment_errors": native_errors,
        "elf64_load_errors": native["elf64_load_errors"],
        "elf64_relro_errors": native["elf64_relro_errors"],
        "zip_alignment_errors": native["zip_alignment_errors"],
        "runtime_16kb_test": native["runtime_16kb_test"],
        "aab_alignment_config": native["aab_alignment_config"],
        "device_16kb_test": "NOT_EXECUTED_BY_THIS_CHECK",
    }
    with open(apk + ".native-pages.json", "w", encoding="utf-8") as report:
        json.dump(native_report, report, indent=2)
        report.write("\n")

    if not check_dex(apk, summary):
        failures += 1

    if copy is not None:
        if not os.path.isfile(copy):
            fail("packaging", "upload copy not found: %s" % copy)
            failures += 1
        else:
            copy_digest = sha256_of(copy)
            equal = copy_digest == digest
            summary.add("upload-copy byte equality: %s" % equal)
            emit("packaging", "upload-copy byte equality %s" % equal)
            if not equal:
                fail("packaging", "upload copy differs from Gradle output")
                failures += 1

    summary.flush()
    if failures:
        print("packaging attestation FAILED (%d)" % failures)
        return 1
    print("packaging attestation PASSED")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
