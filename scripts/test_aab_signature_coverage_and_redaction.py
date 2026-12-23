#!/usr/bin/env python3
"""Regression tests for Phase 06 final two security fixes.

AAB signature checks use real temporary OpenSSL-generated JAR signing
fixtures (test-only self-signed credentials outside tracked files) for the
digest/coverage chain; jarsigner/keytool invocation is mocked because those
JDK tools are absent locally. These are logic tests, NOT verification of a
real signed AAB. No production credentials are used.
"""
from __future__ import annotations

import base64
import hashlib
import os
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

JARSIGNER_CLEAN = (
    "jar verified.\n\ns = signature was verified\n"
    "m = entry is listed in manifest\n"
)
OTHER_CERT = "c" * 64


def b64(data: bytes) -> str:
    return base64.b64encode(data).decode("ascii")


def real_test_certificate(tmp: Path) -> tuple[Path, Path, str]:
    """Generate temporary non-production RSA key/cert; return (key, cert, sha256)."""
    key, cert = tmp / "test.key", tmp / "test.crt"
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
    fp = vps.normalize_fingerprint(out)
    assert fp is not None
    return key, cert, fp


def colon_hex(digest: str) -> str:
    return ":".join(digest[i:i + 2].upper() for i in range(0, 64, 2))


def signed_aab_fixture(path: Path, *, extra_unsigned: bool = False,
                       tamper: bool = False, missing_metadata: bool = False,
                       corrupt_sf: bool = False) -> tuple[str, str]:
    """Write a JAR-signed AAB fixture; return (signer_cert_sha256, jar_signature)."""
    with tempfile.TemporaryDirectory() as cert_tmp:
        key, cert, fp = real_test_certificate(Path(cert_tmp))
        payload = {"BundleConfig.pb": b"bundle-config-payload",
                   "base/manifest/AndroidManifest.xml": b"<manifest/>"}
        signed_payload = dict(payload)
        if extra_unsigned:
            payload["base/assets/unsigned-entry.txt"] = b"unverified payload"
        manifest_lines = ["Manifest-Version: 1.0", "Created-By: MGS-TEST-FIXTURE", ""]
        sf_entry_lines = []
        for name, data in signed_payload.items():
            section = f"Name: {name}\nSHA-256-Digest: {b64(hashlib.sha256(data).digest())}\n"
            manifest_lines += [f"Name: {name}",
                               f"SHA-256-Digest: {b64(hashlib.sha256(data).digest())}", ""]
            sf_entry_lines += [f"Name: {name}",
                               f"SHA-256-Digest: {b64(hashlib.sha256(section.encode()).digest())}", ""]
        manifest_raw = ("\n".join(manifest_lines)).encode("ascii")
        sf_raw = ("\n".join(["Signature-Version: 1.0",
                             f"SHA-256-Digest-Manifest: {b64(hashlib.sha256(manifest_raw).digest())}", ""]
                            + sf_entry_lines)).encode("ascii")
        if corrupt_sf:
            sf_raw = sf_raw.replace(b"SHA-256-Digest-Manifest: ",
                                    b"SHA-256-Digest-Manifest: " + b"A" * 44 + b"\nX-Dummy: ")
        sf_path = Path(cert_tmp) / "TEST.SF"
        sf_path.write_bytes(sf_raw)
        block = subprocess.check_output(
            ["openssl", "smime", "-sign", "-binary", "-in", str(sf_path),
             "-signer", str(cert), "-inkey", str(key), "-outform", "DER", "-nodetach"],
            stderr=subprocess.DEVNULL,
        )
        if tamper:
            payload["BundleConfig.pb"] = b"TAMPERED-PAYLOAD"
        with zipfile.ZipFile(path, "w") as archive:
            for name, data in payload.items():
                archive.writestr(name, data)
            if not missing_metadata:
                archive.writestr("META-INF/MANIFEST.MF", manifest_raw)
                archive.writestr("META-INF/TEST.SF", sf_raw)
                archive.writestr("META-INF/TEST.RSA", block)
    return fp, "MGS-TEST-SIGNER"


def jdk_tools(name: str) -> str | None:
    return f"/tools/{name}" if name in ("jarsigner", "keytool") else None


def tool_dispatcher(fp: str, *, jarsigner_code: int = 0,
                    jarsigner_out: str = JARSIGNER_CLEAN,
                    keytool_code: int = 0, keytool_out: str | None = None,
                    calls: list[str] | None = None):
    if keytool_out is None:
        keytool_out = f"Owner: CN=MGS-TEST-ONLY\nSHA256: {colon_hex(fp)}\n"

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
                return 0, "Bundle is valid"
            for node, value in (("package", '"com.jubersaleem.mobilegamingstreamer"'),
                                ("versionCode", "93"), ("versionName", '"0.5.82"')):
                if f"--node={node}" in args:
                    return 0, value
        return 127, "unexpected tool invocation"
    return dispatch


class AabPartialSignatureCoverage(unittest.TestCase):
    def _verify(self, aab: Path, fp: str, *, expected_cert: str | None = None, **kwargs):
        calls: list[str] = []
        dispatch = tool_dispatcher(fp, calls=calls, **kwargs)
        with tempfile.TemporaryDirectory() as tool_tmp:
            bundletool = Path(tool_tmp) / "bundletool.jar"
            bundletool.write_bytes(b"")
            with mock.patch.object(vps, "find_tool", side_effect=jdk_tools), \
                 mock.patch.object(vps, "java_executable", return_value="/tools/java"), \
                 mock.patch.object(vps, "run_tool", side_effect=dispatch), \
                 mock.patch.dict(os.environ, {"BUNDLETOOL_JAR": str(bundletool)}):
                report = vps.verify_aab(aab, expected_cert=expected_cert)
        return report, calls

    def test_fully_signed_aab_accepted_with_valid_signature_and_certificate(self):
        with tempfile.TemporaryDirectory() as tmp:
            fp, _ = signed_aab_fixture(Path(tmp) / "app.aab")
            report, calls = self._verify(Path(tmp) / "app.aab", fp, expected_cert=fp)
        self.assertEqual("COMPLETE", report["status"], report)
        self.assertEqual("COMPLETE", report["checks"]["payload_coverage"])
        self.assertEqual(fp, report["checks"]["cert_sha256"])
        self.assertIn("jarsigner", calls)
        self.assertIn("keytool", calls)
        self.assertNotIn("apksigner", calls)

    def test_partially_unsigned_aab_rejected_even_when_jarsigner_prints_verified(self):
        with tempfile.TemporaryDirectory() as tmp:
            aab = Path(tmp) / "app.aab"
            fp, _ = signed_aab_fixture(aab, extra_unsigned=True)
            # No warning from mocked jarsigner: coverage check must still reject.
            report, _ = self._verify(aab, fp, expected_cert=fp, jarsigner_out=JARSIGNER_CLEAN)
        self.assertEqual("FAILED", report["status"])
        self.assertTrue(any("partially unsigned" in e and "unsigned-entry.txt" in e
                            for e in report["errors"]), report["errors"])

    def test_unsigned_payload_entry_warning_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            aab = Path(tmp) / "app.aab"
            fp, _ = signed_aab_fixture(aab)
            warning = ("jar verified.\nWARNING: This jar contains unsigned entries "
                       "which have not been integrity-checked.\n")
            report, _ = self._verify(aab, fp, expected_cert=fp, jarsigner_out=warning)
        self.assertEqual("FAILED", report["status"])
        self.assertTrue(any("unsigned entries" in e for e in report["errors"]))

    def test_tampered_signed_entry_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            aab = Path(tmp) / "app.aab"
            fp, _ = signed_aab_fixture(aab, tamper=True)
            report, _ = self._verify(aab, fp, expected_cert=fp)
        self.assertEqual("FAILED", report["status"])
        self.assertTrue(any("tampered AAB payload entry" in e for e in report["errors"]))

    def test_corrupt_signature_file_manifest_digest_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            aab = Path(tmp) / "app.aab"
            fp, _ = signed_aab_fixture(aab, corrupt_sf=True)
            report, _ = self._verify(aab, fp, expected_cert=fp)
        self.assertEqual("FAILED", report["status"])
        self.assertTrue(any("manifest digest mismatch" in e for e in report["errors"]))

    def test_missing_signature_metadata_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            aab = Path(tmp) / "app.aab"
            fp, _ = signed_aab_fixture(aab, missing_metadata=True)
            report, _ = self._verify(aab, fp, expected_cert=fp)
        self.assertEqual("FAILED", report["status"])
        self.assertTrue(any("incomplete JAR signature metadata" in e for e in report["errors"]))

    def test_invalid_signature_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            aab = Path(tmp) / "app.aab"
            fp, _ = signed_aab_fixture(aab)
            for code, output in ((0, "jar verified.\nsignature is invalid\n"),
                                 (1, "jarsigner: invalid signature\n")):
                with self.subTest(code=code):
                    report, _ = self._verify(aab, fp, expected_cert=fp,
                                             jarsigner_code=code, jarsigner_out=output)
                    self.assertEqual("FAILED", report["status"])

    def test_valid_signature_with_mismatched_expected_certificate_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            aab = Path(tmp) / "app.aab"
            fp, _ = signed_aab_fixture(aab)
            report, _ = self._verify(aab, fp, expected_cert=OTHER_CERT)
        self.assertEqual("FAILED", report["status"])
        self.assertTrue(any("does not match expected fingerprint" in e for e in report["errors"]))

    def test_self_signed_upload_certificate_accepted_when_coverage_valid(self):
        with tempfile.TemporaryDirectory() as tmp:
            aab = Path(tmp) / "app.aab"
            fp, _ = signed_aab_fixture(aab)
            out = (JARSIGNER_CLEAN
                   + "Warning: This jar contains entries whose certificate chain is not validated.\n")
            report, _ = self._verify(aab, fp, expected_cert=fp, jarsigner_out=out)
        self.assertEqual("COMPLETE", report["status"], report)
        self.assertEqual(fp, report["checks"]["cert_sha256"])

    def test_tool_output_variations_do_not_bypass_unsigned_entry_detection(self):
        warning_variants = (
            "This jar contains unsigned entries which have not been integrity-checked.",
            "WARNING: 1 unsigned entry has not been integrity-checked.",
            "jar verified. Some entries were not integrity checked.",
            "jar verified. Entries not listed in manifest.",
            "partially signed archive: missing signature for one entry.",
            "jar verified. This entry is without a signature.",
        )
        with tempfile.TemporaryDirectory() as tmp:
            aab = Path(tmp) / "app.aab"
            fp, _ = signed_aab_fixture(aab)
            for warning in warning_variants:
                with self.subTest(warning=warning):
                    report, _ = self._verify(aab, fp, expected_cert=fp,
                                             jarsigner_out=JARSIGNER_CLEAN + warning + "\n")
                    self.assertEqual("FAILED", report["status"], report)


class PemPrivateKeyRedaction(unittest.TestCase):
    BODY = ("MIIEvQIBADANBgkqhkiG9w0BAQEFAASCBKcwggSjAgEAAoIBAQC7"
            "V1JEGhlwb3dlclBvd2RlclNlY3JldFZhbHVlCg==")

    def pem(self, label: str, body: str | None = None) -> str:
        header = "-----BEGIN " + label + "-----"
        footer = "-----END " + label + "-----"
        return header + "\n" + (body or self.BODY) + "\n" + footer

    def assert_no_key_material(self, redacted: str, body: str = BODY):
        self.assertNotIn(body, redacted)
        self.assertNotIn("BEGIN", redacted)
        self.assertNotIn("END", redacted)
        self.assertNotIn("PRIVATE KEY", redacted)
        self.assertEqual(1, redacted.count(vps.REDACTED))

    def test_rsa_private_key_block_redacted(self):
        block = self.pem("RSA PRIVATE KEY")
        out = vps.redact_secrets("diagnostic: " + block + "\nnext line", [])
        self.assertEqual("diagnostic: " + vps.REDACTED + "\nnext line", out)
        self.assert_no_key_material(out)

    def test_generic_private_key_block_redacted(self):
        out = vps.redact_secrets(self.pem("PRIVATE KEY"), [])
        self.assertEqual(vps.REDACTED, out)
        self.assert_no_key_material(out)

    def test_encrypted_private_key_block_redacted(self):
        out = vps.redact_secrets(self.pem("ENCRYPTED PRIVATE KEY"), [])
        self.assertEqual(vps.REDACTED, out)
        self.assert_no_key_material(out)

    def test_openssh_private_key_block_redacted(self):
        out = vps.redact_secrets(self.pem("OPENSSH PRIVATE KEY"), [])
        self.assertEqual(vps.REDACTED, out)
        self.assert_no_key_material(out)

    def test_ec_and_dsa_private_key_blocks_redacted(self):
        for label in ("EC PRIVATE KEY", "DSA PRIVATE KEY"):
            with self.subTest(label=label):
                out = vps.redact_secrets("start " + self.pem(label) + " end", [])
                self.assertEqual("start " + vps.REDACTED + " end", out)
                self.assert_no_key_material(out)

    def test_multiple_pem_blocks_in_one_diagnostic_redacted(self):
        text = ("first " + self.pem("RSA PRIVATE KEY")
                + " middle " + self.pem("ENCRYPTED PRIVATE KEY") + " last")
        out = vps.redact_secrets(text, [])
        self.assertEqual("first " + vps.REDACTED + " middle " + vps.REDACTED + " last", out)
        self.assertNotIn(vps.BODY if hasattr(vps, "BODY") else self.BODY, out)
        self.assertEqual(2, out.count(vps.REDACTED))

    def test_standalone_pem_header_redacted(self):
        header = "-----BEGIN EC PRIVATE KEY-----"
        out = vps.redact_secrets("e=" + header + " trailing", [])
        self.assertEqual("e=" + vps.REDACTED + " trailing", out)

    def test_surrounding_ordinary_diagnostic_text_preserved(self):
        block = self.pem("PRIVATE KEY")
        text = "jarsigner -verify failed (exit 1) with " + block + " for app.aab"
        out = vps.redact_secrets(text, [])
        self.assertEqual("jarsigner -verify failed (exit 1) with " + vps.REDACTED + " for app.aab", out)

    def test_no_private_key_body_fragment_or_env_secret_remains(self):
        multiline_body = "LINEONESECRET\nLINETWOSECRET\nLINETHREESECRET"
        secret = "env-password-do-not-leak"
        text = ("context " + self.pem("OPENSSH PRIVATE KEY", multiline_body)
                + " tail password=" + secret)
        with mock.patch.dict(os.environ, {"MGS_PRODUCTION_KEY_PASSWORD": secret}):
            out = vps.redact_secrets(text)
        for fragment in ("LINEONESECRET", "LINETWOSECRET", "LINETHREESECRET", secret,
                         "OPENSSH PRIVATE KEY", "BEGIN", "END"):
            self.assertNotIn(fragment, out)
        self.assertEqual("context " + vps.REDACTED + " tail password=" + vps.REDACTED, out)


if __name__ == "__main__":
    unittest.main()
