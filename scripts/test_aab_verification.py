#!/usr/bin/env python3
"""Regression tests for Phase 06 final AAB signature and identity verification.

Tool execution is mocked: these tests verify the verification *logic* and
fail-closed behavior, NOT a real signed AAB. Cryptographic fixtures (temporary
self-signed test certificates) are generated outside tracked repository files
with OpenSSL; no production credentials are used.
"""
from __future__ import annotations

import base64
import contextlib
import hashlib
import io
import os
import re
import subprocess
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path
from unittest import mock

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "scripts"))
import verify_play_signing as vps  # noqa: E402

OTHER_CERT = "b" * 64
JARSIGNER_OK = "jar verified.\n\ns = signature was verified\nm = entry is listed in manifest\n"
BUNDLETOOL_TOOL = "/tools/java"


def aab_fixture(path: Path, signed: bool = True) -> Path:
    """AAB fixture with valid JAR digest coverage when signed=True."""
    payload = {"BundleConfig.pb": b"bundle-config",
               "base/manifest/AndroidManifest.xml": b"<manifest/>"}
    with zipfile.ZipFile(path, "w") as archive:
        for name, data in payload.items():
            archive.writestr(name, data)
        if signed:
            def b64(data: bytes) -> str:
                return base64.b64encode(hashlib.sha256(data).digest()).decode("ascii")
            lines = ["Manifest-Version: 1.0", ""]
            for name, data in payload.items():
                lines += [f"Name: {name}", f"SHA-256-Digest: {b64(data)}", ""]
            manifest = ("\n".join(lines) + "\n").encode("ascii")
            sf = ("Signature-Version: 1.0\n"
                  f"SHA-256-Digest-Manifest: {b64(manifest)}\n\n").encode("ascii")
            archive.writestr("META-INF/MANIFEST.MF", manifest)
            archive.writestr("META-INF/UPLOAD.SF", sf)
            archive.writestr("META-INF/UPLOAD.RSA", b"test-only-signature-block")
    return path


def temp_test_cert_fingerprint() -> str:
    """Generate a temporary non-production self-signed X.509 cert; return SHA-256 hex."""
    with tempfile.TemporaryDirectory() as tmp:
        key, cert = Path(tmp) / "test.key", Path(tmp) / "test.crt"
        subprocess.run(
            ["openssl", "req", "-x509", "-newkey", "rsa:2048",
             "-keyout", str(key), "-out", str(cert), "-days", "1", "-nodes",
             "-subj", "/CN=MGS-TEST-ONLY-NOT-PRODUCTION"],
            check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
        )
        out = subprocess.check_output(
            ["openssl", "x509", "-in", str(cert), "-noout", "-fingerprint", "-sha256"],
            text=True,
        )
        fingerprint = vps.normalize_fingerprint(out)
        assert fingerprint is not None
        return fingerprint


def colon_hex(digest: str) -> str:
    return ":".join(digest[i:i + 2].upper() for i in range(0, 64, 2))


def jdk_tools(name: str) -> str | None:
    """Resolve only JDK signature tools (jarsigner/keytool) in tests."""
    return f"/tools/{name}" if name in ("jarsigner", "keytool") else None


def temp_bundletool_jar(tmp: str | Path) -> str:
    """A placeholder path representing BUNDLETOOL_JAR; java is mocked."""
    jar = Path(tmp) / "bundletool.jar"
    jar.write_bytes(b"")
    return str(jar)


def bundletool_outputs(package: str = vps.APP_ID,
                       version_code: str = str(vps.VERSION_CODE),
                       version_name: str = vps.VERSION_NAME) -> dict[str, str]:
    return {"package": f'"{package}"', "versionCode": version_code,
            "versionName": f'"{version_name}"'}


def tool_dispatcher(jarsigner_code: int = 0, jarsigner_out: str = JARSIGNER_OK,
                    keytool_code: int = 0, keytool_out: str = "",
                    validate_code: int = 0, validate_out: str = "Bundle is valid",
                    manifest: dict[str, str] | None = None,
                    calls: list[str] | None = None):
    manifest = bundletool_outputs() if manifest is None else manifest

    def dispatch(tool: str, args: list[str]) -> tuple[int, str]:
        if calls is not None:
            calls.append(os.path.basename(str(tool)))
        name = os.path.basename(str(tool))
        if name == "jarsigner":
            return jarsigner_code, jarsigner_out
        if name == "keytool":
            return keytool_code, keytool_out
        if name == "java" and "-jar" in args:
            if "validate" in args:
                return validate_code, validate_out
            for node, value in manifest.items():
                if f"--node={node}" in args:
                    return 0, value
            return 2, "unknown node"
        return 127, "unexpected tool invocation"
    return dispatch


class AabSignatureVerification(unittest.TestCase):
    def setUp(self):
        self.cert = temp_test_cert_fingerprint()
        self.keytool_ok = f"Owner: CN=MGS-TEST-ONLY\nSHA256: {colon_hex(self.cert)}\nSHA1: 00:11\n"

    def test_valid_aab_signature_and_matching_certificate(self):
        with tempfile.TemporaryDirectory() as tmp:
            aab = aab_fixture(Path(tmp) / "app.aab")
            calls: list[str] = []
            dispatch = tool_dispatcher(keytool_out=self.keytool_ok, calls=calls)
            with mock.patch.object(vps, "find_tool", side_effect=jdk_tools), \
                 mock.patch.object(vps, "java_executable", return_value=BUNDLETOOL_TOOL), \
                 mock.patch.object(vps, "run_tool", side_effect=dispatch), \
                 mock.patch.dict(os.environ, {"BUNDLETOOL_JAR": temp_bundletool_jar(tmp)}):
                report = vps.verify_aab(aab, expected_cert=colon_hex(self.cert))
        self.assertEqual("COMPLETE", report["status"], report)
        self.assertEqual(self.cert, report["checks"]["cert_sha256"])
        self.assertNotIn("apksigner", calls)
        self.assertIn("jarsigner", calls)
        self.assertIn("keytool", calls)

    def test_valid_signature_with_mismatched_expected_certificate(self):
        with tempfile.TemporaryDirectory() as tmp:
            aab = aab_fixture(Path(tmp) / "app.aab")
            dispatch = tool_dispatcher(keytool_out=self.keytool_ok)
            with mock.patch.object(vps, "find_tool", side_effect=jdk_tools), \
                 mock.patch.object(vps, "java_executable", return_value=BUNDLETOOL_TOOL), \
                 mock.patch.object(vps, "run_tool", side_effect=dispatch), \
                 mock.patch.dict(os.environ, {"BUNDLETOOL_JAR": temp_bundletool_jar(tmp)}):
                report = vps.verify_aab(aab, expected_cert=OTHER_CERT)
        self.assertEqual("FAILED", report["status"])
        self.assertTrue(any("does not match expected fingerprint" in e for e in report["errors"]))

    def test_unsigned_aab(self):
        with tempfile.TemporaryDirectory() as tmp:
            aab = aab_fixture(Path(tmp) / "app.aab", signed=False)
            with mock.patch.object(vps, "find_tool", side_effect=jdk_tools):
                report = vps.verify_aab_signature(aab, expected_cert=self.cert)
        self.assertEqual("FAILED", report["status"])
        self.assertTrue(any("unsigned" in e for e in report["errors"]))
        self.assertIsNone(report["cert_sha256"])

    def test_invalid_or_tampered_aab_signature(self):
        for code, label, output in (
            (0, "signature is invalid", "jar verified.\nsignature is invalid\n"),
            (0, "tampered", "jar verified.\nentry has been tampered with\n"),
            (1, "exit 1", "jarsigner: invalid signature\n"),
        ):
            with self.subTest(label=label), tempfile.TemporaryDirectory() as tmp:
                aab = aab_fixture(Path(tmp) / "app.aab")
                dispatch = tool_dispatcher(jarsigner_code=code, jarsigner_out=output,
                                           keytool_out=self.keytool_ok)
                with mock.patch.object(vps, "find_tool", side_effect=jdk_tools), \
                     mock.patch.object(vps, "run_tool", side_effect=dispatch):
                    report = vps.verify_aab_signature(aab, expected_cert=self.cert)
                self.assertEqual("FAILED", report["status"], report)

    def test_missing_signature_tools_returns_blocked_and_nonzero_exit(self):
        with tempfile.TemporaryDirectory() as tmp:
            aab = aab_fixture(Path(tmp) / "app.aab")
            with mock.patch.object(vps, "find_tool", return_value=None), \
                 mock.patch.object(vps, "java_executable", return_value=None), \
                 mock.patch.dict(os.environ, {"BUNDLETOOL_JAR": ""}):
                report = vps.verify_aab(aab, expected_cert=self.cert)
                with contextlib.redirect_stdout(io.StringIO()):
                    exit_code = vps.print_report([], [], None, report)
        self.assertEqual("BLOCKED", report["status"])
        self.assertTrue(any("jarsigner/keytool" in b for b in report["blocked"]))
        self.assertNotEqual(0, exit_code)

    def test_tool_errors_and_incomplete_certificate_output(self):
        cases = (
            {"jarsigner_code": 1, "jarsigner_out": "jarsigner: failure"},
            {"keytool_code": 1, "keytool_out": "keytool error"},
            {"keytool_out": "Owner: CN=unknown\n"},
            {"keytool_out": "SHA256: NOT-HEX\n"},
            {"keytool_out": f"SHA256: {colon_hex(self.cert)}\nSHA256: {OTHER_CERT}\n"},
        )
        for case in cases:
            with self.subTest(case=case), tempfile.TemporaryDirectory() as tmp:
                aab = aab_fixture(Path(tmp) / "app.aab")
                kwargs = {"keytool_out": self.keytool_ok}
                kwargs.update(case)
                dispatch = tool_dispatcher(**kwargs)
                with mock.patch.object(vps, "find_tool", side_effect=jdk_tools), \
                     mock.patch.object(vps, "run_tool", side_effect=dispatch):
                    report = vps.verify_aab_signature(aab, expected_cert=self.cert)
                self.assertEqual("FAILED", report["status"], report)
                self.assertTrue(report["errors"])

    def test_secret_redaction_in_signature_diagnostics_and_fingerprint_parsing(self):
        secret = "sensitive-test-credential-value"
        self.assertEqual("sensitive-test-credential-value", secret)
        redacted = vps.redact_secrets(f"jarsigner error with {secret}", [secret])
        self.assertNotIn(secret, redacted)
        with tempfile.TemporaryDirectory() as tmp:
            aab = aab_fixture(Path(tmp) / "app.aab")
            dispatch = tool_dispatcher(jarsigner_code=1, jarsigner_out=f"failed with {secret}")
            with mock.patch.object(vps, "find_tool", side_effect=jdk_tools), \
                 mock.patch.object(vps, "run_tool", side_effect=dispatch), \
                 mock.patch.dict(os.environ, {"MGS_PRODUCTION_KEY_PASSWORD": secret}):
                report = vps.verify_aab_signature(aab)
            self.assertEqual("FAILED", report["status"])
            for message in report["errors"]:
                self.assertNotIn(secret, message)
        self.assertEqual(self.cert, vps.normalize_fingerprint(colon_hex(self.cert)))
        self.assertEqual(self.cert, vps.normalize_fingerprint(f"sha256 Fingerprint={colon_hex(self.cert)}"))
        self.assertIsNone(vps.normalize_fingerprint("not-a-fingerprint"))


class AabPackageIdentityVerification(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.cert_fp = temp_test_cert_fingerprint()

    def _verify(self, aab: Path, **dispatch_kwargs):
        kwargs = {"keytool_out": f"SHA256: {colon_hex(self.cert_fp)}\n"}
        kwargs.update(dispatch_kwargs)
        dispatch = tool_dispatcher(**kwargs)
        with tempfile.TemporaryDirectory() as tool_tmp:
            with mock.patch.object(vps, "find_tool", side_effect=jdk_tools), \
                 mock.patch.object(vps, "java_executable", return_value=BUNDLETOOL_TOOL), \
                 mock.patch.object(vps, "run_tool", side_effect=dispatch), \
                 mock.patch.dict(os.environ, {"BUNDLETOOL_JAR": temp_bundletool_jar(tool_tmp)}):
                return vps.verify_aab(aab)

    def test_correct_package_and_version_metadata(self):
        with tempfile.TemporaryDirectory() as tmp:
            aab = aab_fixture(Path(tmp) / "app.aab")
            report = self._verify(aab)
        self.assertEqual("COMPLETE", report["status"], report)
        self.assertEqual(vps.APP_ID, report["checks"]["package"])
        self.assertEqual(str(vps.VERSION_CODE), report["checks"]["version_code"])
        self.assertEqual(vps.VERSION_NAME, report["checks"]["version_name"])

    def test_wrong_application_id(self):
        with tempfile.TemporaryDirectory() as tmp:
            aab = aab_fixture(Path(tmp) / "app.aab")
            report = self._verify(aab, manifest=bundletool_outputs(package="com.example.wrong"))
        self.assertEqual("FAILED", report["status"])
        self.assertTrue(any("package mismatch" in e for e in report["errors"]))

    def test_wrong_version_code(self):
        with tempfile.TemporaryDirectory() as tmp:
            aab = aab_fixture(Path(tmp) / "app.aab")
            report = self._verify(aab, manifest=bundletool_outputs(version_code="92"))
        self.assertEqual("FAILED", report["status"])
        self.assertTrue(any("version_code mismatch" in e for e in report["errors"]))

    def test_wrong_version_name(self):
        with tempfile.TemporaryDirectory() as tmp:
            aab = aab_fixture(Path(tmp) / "app.aab")
            report = self._verify(aab, manifest=bundletool_outputs(version_name="0.5.81"))
        self.assertEqual("FAILED", report["status"])
        self.assertTrue(any("version_name mismatch" in e for e in report["errors"]))

    def test_failed_bundletool_command(self):
        with tempfile.TemporaryDirectory() as tmp:
            aab = aab_fixture(Path(tmp) / "app.aab")
            self.assertEqual("FAILED", self._verify(aab, validate_code=1, validate_out="bundletool failed")["status"])
            manifest = bundletool_outputs()
            manifest["versionCode"] = "93"
            def broken(tool, args):
                if "validate" in args:
                    return 0, "Bundle is valid"
                if "--node=versionCode" in args:
                    return 1, "dump manifest crashed"
                key = args[-1].split("=", 1)[1] if "=" in args[-1] else ""
                return 0, manifest.get(key, "")
            with mock.patch.object(vps, "find_tool", side_effect=jdk_tools), \
                 mock.patch.object(vps, "java_executable", return_value=BUNDLETOOL_TOOL), \
                 mock.patch.object(vps, "run_tool", side_effect=broken), \
                 mock.patch.dict(os.environ, {"BUNDLETOOL_JAR": temp_bundletool_jar(tmp)}):
                report = vps.verify_aab(aab)
            self.assertEqual("FAILED", report["status"])
            self.assertTrue(any("--node=versionCode failed" in e for e in report["errors"]))

    def test_empty_bundletool_output(self):
        with tempfile.TemporaryDirectory() as tmp:
            aab = aab_fixture(Path(tmp) / "app.aab")
            report = self._verify(aab, manifest={"package": "", "versionCode": "", "versionName": ""})
        self.assertEqual("FAILED", report["status"])
        self.assertEqual(3, sum("empty or malformed" in e for e in report["errors"]))

    def test_malformed_bundletool_output(self):
        with tempfile.TemporaryDirectory() as tmp:
            aab = aab_fixture(Path(tmp) / "app.aab")
            manifest = {"package": '"com.jubersaleem.mobilegamingstreamer"\nextra line',
                        "versionCode": "versionCode=93", "versionName": '"0.5.82" trailing'}
            report = self._verify(aab, manifest=manifest)
        self.assertEqual("FAILED", report["status"])
        self.assertEqual(2, sum("empty or malformed" in e for e in report["errors"]))
        self.assertTrue(any("version_name mismatch" in e for e in report["errors"]))

    def test_missing_bundletool_returns_blocked_and_nonzero_exit(self):
        with tempfile.TemporaryDirectory() as tmp:
            aab = aab_fixture(Path(tmp) / "app.aab")
            dispatch = tool_dispatcher(keytool_out=f"SHA256: {colon_hex(temp_test_cert_fingerprint())}\n")
            with mock.patch.object(vps, "find_tool", side_effect=jdk_tools), \
                 mock.patch.object(vps, "java_executable", return_value=None), \
                 mock.patch.object(vps, "run_tool", side_effect=dispatch), \
                 mock.patch.dict(os.environ, {"BUNDLETOOL_JAR": ""}):
                report = vps.verify_aab(aab)
                with contextlib.redirect_stdout(io.StringIO()):
                    exit_code = vps.print_report([], [], None, report)
        self.assertEqual("BLOCKED", report["status"])
        self.assertTrue(any("BUNDLETOOL_JAR" in b for b in report["blocked"]))
        self.assertNotEqual(0, exit_code)


if __name__ == "__main__":
    unittest.main()
