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
            section = f"Name: {name}\nSHA-256-Digest: {b64(hashlib.sha256(data).digest())}\n\n"
            manifest_lines += [f"Name: {name}",
                               f"SHA-256-Digest: {b64(hashlib.sha256(data).digest())}", ""]
            sf_entry_lines += [f"Name: {name}",
                               f"SHA-256-Digest: {b64(hashlib.sha256(section.encode()).digest())}", ""]
        manifest_raw = ("\n".join(manifest_lines) + "\n").encode("ascii")
        sf_raw = ("\n".join(["Signature-Version: 1.0",
                             f"SHA-256-Digest-Manifest: {b64(hashlib.sha256(manifest_raw).digest())}", ""]
                            + sf_entry_lines) + "\n").encode("ascii")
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
                                ("versionCode", str(vps.VERSION_CODE)),
                                ("versionName", f'"{vps.VERSION_NAME}"')):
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
        self.assertTrue(any("unsigned-entry.txt" in e and "missing manifest section" in e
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
        self.assertTrue(any("invalid whole-manifest digest" in e for e in report["errors"]))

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


def make_manifest(payload: dict[str, bytes], *, eol: bytes = b"\n",
                  wrap_digest: bool = False) -> tuple[bytes, dict[str, bytes]]:
    """Build exact raw manifest bytes plus raw bytes of each named section."""
    def section(lines: list[str]) -> bytes:
        return eol.join(line.encode("ascii") for line in lines) + eol + eol
    parts = [section(["Manifest-Version: 1.0", "Created-By: MGS-TEST-FIXTURE"])]
    raw_sections: dict[str, bytes] = {}
    for name, data in payload.items():
        digest = b64(hashlib.sha256(data).digest())
        lines = [f"Name: {name}"]
        if wrap_digest:
            lines += [f"SHA-256-Digest: {digest[:24]}", " " + digest[24:]]
        else:
            lines += [f"SHA-256-Digest: {digest}"]
        raw = section(lines)
        raw_sections[name] = raw
        parts.append(raw)
    return b"".join(parts), raw_sections


def make_sf(manifest: bytes, *, eol: bytes = b"\n", whole: bool = True,
            algo: str = "sha256",
            sections: dict[str, bytes | None] | None = None) -> bytes:
    """Build .SF bytes; sections values are raw MANIFEST.MF section bytes or None."""
    lines = ["Signature-Version: 1.0", "Created-By: MGS-TEST-FIXTURE"]
    if whole:
        hasher = hashlib.sha256 if algo == "sha256" else hashlib.sha1
        attr = "SHA-256-Digest-Manifest" if algo == "sha256" else "SHA1-Digest-Manifest"
        lines.append(f"{attr}: {b64(hasher(manifest).digest())}")
    out = eol.join(line.encode("ascii") for line in lines) + eol + eol
    if sections:
        for name, raw in sections.items():
            if raw is None:
                out += eol.join([b"Name: " + name.encode("ascii"), b""]) + eol
                continue
            hasher = hashlib.sha1 if algo == "sha1" else hashlib.sha256
            attr = "SHA1-Digest" if algo == "sha1" else "SHA-256-Digest"
            out += (eol.join([b"Name: " + name.encode("ascii"),
                              (attr + ": " + b64(hasher(raw).digest())).encode("ascii"),
                              b""]) + eol)
    return out


def coverage_archive(path: Path, payload: dict[str, bytes], manifest: bytes,
                     sf_files: dict[str, bytes]) -> tuple[str, str]:
    """Write archive with real payload, manifest, .SF files and dummy RSA blocks."""
    _, _, fp = real_test_certificate(path.parent)
    with zipfile.ZipFile(path, "w") as archive:
        for name, data in payload.items():
            archive.writestr(name, data)
        archive.writestr("META-INF/MANIFEST.MF", manifest)
        for sf_name, sf_bytes in sf_files.items():
            archive.writestr(f"META-INF/{sf_name}.SF", sf_bytes)
            archive.writestr(f"META-INF/{sf_name}.RSA", b"test-only-signature-block")
    return fp, "MGS-TEST-SIGNER"


class AabSectionDigestCoverage(unittest.TestCase):
    PAYLOAD = {"BundleConfig.pb": b"bundle-config-payload",
               "base/manifest/AndroidManifest.xml": b"<manifest/>"}

    def _verify(self, path: Path, fp: str):
        with tempfile.TemporaryDirectory() as tool_tmp:
            bundletool = Path(tool_tmp) / "bundletool.jar"
            bundletool.write_bytes(b"")
            dispatch = tool_dispatcher(fp)
            with mock.patch.object(vps, "find_tool", side_effect=jdk_tools), \
                 mock.patch.object(vps, "java_executable", return_value="/tools/java"), \
                 mock.patch.object(vps, "run_tool", side_effect=dispatch), \
                 mock.patch.dict(os.environ, {"BUNDLETOOL_JAR": str(bundletool)}):
                return vps.verify_aab(path, expected_cert=fp)

    def _fixture(self, tmp: str, *, eol: bytes = b"\n", whole: bool = True,
                 algo: str = "sha256", wrap_digest: bool = False,
                 sf_sections: dict[str, bytes | None] | None = None,
                 manifest_modifier=None, sf_modifier=None,
                 extra_sf: dict[str, bytes] | None = None,
                 raw_manifest: bytes | None = None):
        path = Path(tmp) / "app.aab"
        manifest, raw_sections = make_manifest(self.PAYLOAD, eol=eol, wrap_digest=wrap_digest)
        base_sections = (raw_sections if sf_sections is None
                         else {k: raw_sections[k] for k in sf_sections})
        sf = make_sf(manifest, eol=eol, whole=whole, algo=algo, sections=base_sections)
        if sf_sections is not None:
            sf = make_sf(manifest, eol=eol, whole=whole, algo=algo, sections=sf_sections)
        if manifest_modifier:
            manifest = manifest_modifier(manifest)
        if sf_modifier:
            sf = sf_modifier(sf)
        sf_files = {"TEST": sf}
        if extra_sf:
            sf_files.update(extra_sf)
        fp, _ = coverage_archive(path, self.PAYLOAD,
                                 raw_manifest if raw_manifest is not None else manifest,
                                 sf_files)
        return path, fp

    def test_a_valid_whole_manifest_digest_coverage_accepted(self):
        with tempfile.TemporaryDirectory() as tmp:
            path, fp = self._fixture(tmp, whole=True)
            report = self._verify(path, fp)
        self.assertEqual("COMPLETE", report["status"], report)

    def test_b_valid_per_section_sha256_digest_without_whole_manifest_accepted(self):
        with tempfile.TemporaryDirectory() as tmp:
            path, fp = self._fixture(tmp, whole=False, algo="sha256")
            report = self._verify(path, fp)
        self.assertEqual("COMPLETE", report["status"], report)

    def test_c_valid_per_section_sha1_digest_accepted(self):
        with tempfile.TemporaryDirectory() as tmp:
            path, fp = self._fixture(tmp, whole=False, algo="sha1")
            report = self._verify(path, fp)
        self.assertEqual("COMPLETE", report["status"], report)

    def test_d_matching_sf_section_name_with_missing_digest_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            path, fp = self._fixture(tmp, whole=False,
                                     sf_sections={"BundleConfig.pb": None,
                                                  "base/manifest/AndroidManifest.xml": None})
            report = self._verify(path, fp)
        self.assertEqual("FAILED", report["status"])
        self.assertTrue(any("no supported digest" in e for e in report["errors"]), report["errors"])

    def test_e_matching_sf_section_name_with_incorrect_digest_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            path, fp = self._fixture(tmp, whole=False)
            _, raw_sections = make_manifest(self.PAYLOAD)
            wrong = {name: b"AAAA" + raw[4:] for name, raw in raw_sections.items()}
            sf = make_sf(b"", whole=False, sections=wrong)
            _, fp = coverage_archive(path, self.PAYLOAD,
                                      make_manifest(self.PAYLOAD)[0], {"TEST": sf})
            report = self._verify(path, fp)
        self.assertEqual("FAILED", report["status"])
        self.assertTrue(any("section digest mismatch" in e for e in report["errors"]), report["errors"])

    def test_f_correct_digest_for_a_different_manifest_section_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "app.aab"
            manifest, raw = make_manifest(self.PAYLOAD)
            names = list(raw)
            swapped = {names[0]: raw[names[1]], names[1]: raw[names[0]]}
            sf = make_sf(manifest, whole=False, sections=swapped)
            _, fp = coverage_archive(path, self.PAYLOAD, manifest, {"TEST": sf})
            report = self._verify(path, fp)
        self.assertEqual("FAILED", report["status"])
        self.assertEqual(2, sum("section digest mismatch" in e for e in report["errors"]),
                         report["errors"])

    def test_g_modified_manifest_section_after_sf_generation_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            path, fp = self._fixture(
                tmp, whole=False,
                manifest_modifier=lambda m: m.replace(
                    b"Name: BundleConfig.pb\n", b"Name: BundleConfig.pb\nX-Tamper: yes\n", 1))
            report = self._verify(path, fp)
        self.assertEqual("FAILED", report["status"])
        self.assertTrue(any("section digest mismatch" in e for e in report["errors"]), report["errors"])

    def test_h_continuation_line_section_digest_validated(self):
        with tempfile.TemporaryDirectory() as tmp:
            path, fp = self._fixture(tmp, whole=False, wrap_digest=True)
            report = self._verify(path, fp)
            self.assertEqual("COMPLETE", report["status"], report)
        with tempfile.TemporaryDirectory() as tmp:
            # Digest over normalized (unwrapped) bytes rather than exact raw
            # continuation-line bytes must be rejected.
            path = Path(tmp) / "app.aab"
            manifest, raw = make_manifest(self.PAYLOAD, wrap_digest=True)
            normalized = {name: b"Name: " + name.encode("ascii") + b"\n"
                          + section.split(b"\n", 2)[1] + b"\n\n"
                          for name, section in raw.items()}
            sf = make_sf(manifest, whole=False, sections=normalized)
            _, fp = coverage_archive(path, self.PAYLOAD, manifest, {"TEST": sf})
            report = self._verify(path, fp)
            self.assertEqual("FAILED", report["status"])
            self.assertTrue(any("section digest mismatch" in e for e in report["errors"]))

    def test_i_crlf_manifest_and_sf_validated(self):
        with tempfile.TemporaryDirectory() as tmp:
            path, fp = self._fixture(tmp, eol=b"\r\n", whole=False)
            report = self._verify(path, fp)
        self.assertEqual("COMPLETE", report["status"], report)

    def test_j_lf_manifest_and_sf_validated(self):
        with tempfile.TemporaryDirectory() as tmp:
            path, fp = self._fixture(tmp, eol=b"\n", whole=False)
            report = self._verify(path, fp)
        self.assertEqual("COMPLETE", report["status"], report)

    def test_k_missing_corresponding_manifest_section_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            path, fp = self._fixture(
                tmp, whole=False,
                sf_sections={"BundleConfig.pb": None,
                             "base/manifest/AndroidManifest.xml": None})
            dummy_raw = make_manifest(self.PAYLOAD)[1]["BundleConfig.pb"]
            sf = make_sf(b"", whole=False, sections={"ghost.txt": dummy_raw})
            _, fp = coverage_archive(path, self.PAYLOAD,
                                      make_manifest(self.PAYLOAD)[0], {"TEST": sf})
            report = self._verify(path, fp)
        self.assertEqual("FAILED", report["status"])
        self.assertTrue(any("missing manifest section" in e for e in report["errors"]))

    def test_l_malformed_or_duplicate_section_names_rejected(self):
        for label, modifier in (
            ("duplicate", lambda m: m + make_manifest(self.PAYLOAD)[1]["BundleConfig.pb"]),
            ("malformed", lambda m: m.replace(b"Name: BundleConfig.pb", b"BadLineNoColon")),
        ):
            with self.subTest(label=label), tempfile.TemporaryDirectory() as tmp:
                path, fp = self._fixture(tmp, whole=True, manifest_modifier=modifier)
                report = self._verify(path, fp)
                self.assertEqual("FAILED", report["status"], report)
                self.assertTrue(any("META-INF/MANIFEST.MF" in e or "ambiguous" in e
                                    for e in report["errors"]), report["errors"])

    def test_m_multiple_sf_files_one_invalid_cannot_establish_coverage(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "app.aab"
            manifest, raw = make_manifest(self.PAYLOAD)
            good_sf = make_sf(manifest, whole=True, sections=raw)
            bad_sections = dict(raw)
            bad_sections["BundleConfig.pb"] = None
            bad_sf = make_sf(manifest, whole=False, sections=bad_sections)
            fp, _ = coverage_archive(path, self.PAYLOAD, manifest,
                                     {"GOOD": good_sf, "BAD": bad_sf})
            report = self._verify(path, fp)
        self.assertEqual("FAILED", report["status"], report)
        self.assertTrue(any("BAD.SF" in e for e in report["errors"]), report["errors"])

def build_payload_digest_aab(path: Path, digest_lines: dict[str, list[str]],
                             *, eol: bytes = b"\n",
                             payload: dict[str, bytes] | None = None) -> str:
    """Write AAB fixture with exact manifest digest attributes and whole-manifest .SF."""
    payload = dict(AabSectionDigestCoverage.PAYLOAD) if payload is None else payload

    def section(lines: list[str]) -> bytes:
        return eol.join(line.encode("ascii") for line in lines) + eol + eol

    parts = [section(["Manifest-Version: 1.0", "Created-By: MGS-TEST-FIXTURE"])]
    for name, data in payload.items():
        parts.append(section([f"Name: {name}"] + digest_lines[name]))
    manifest = b"".join(parts)
    sf = make_sf(manifest, eol=eol, whole=True)
    fp, _ = coverage_archive(path, payload, manifest, {"TEST": sf})
    return fp


def digest_attrs(data: bytes) -> dict[str, str]:
    return {
        "sha256": "SHA-256-Digest: " + b64(hashlib.sha256(data).digest()),
        "sha1": "SHA1-Digest: " + b64(hashlib.sha1(data).digest()),
        "sha512": "SHA-512-Digest: " + b64(hashlib.sha512(data).digest()),
    }


class AabPayloadDigestValidation(unittest.TestCase):
    ENTRY = "BundleConfig.pb"

    def _run(self, digest_lines: dict[str, list[str]], *, tamper: bool = False):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "app.aab"
            payload = dict(AabSectionDigestCoverage.PAYLOAD)
            fp = build_payload_digest_aab(path, digest_lines, payload=payload)
            if tamper:
                with zipfile.ZipFile(path) as archive:
                    entries = {n: archive.read(n) for n in archive.namelist()}
                with zipfile.ZipFile(path, "w") as archive:
                    for n, data in entries.items():
                        if n == self.ENTRY:
                            data = b"TAMPERED-" + data
                        archive.writestr(n, data)
            return self._verify_with_fp(path, fp)

    def _verify_with_fp(self, path: Path, fp: str):
        with tempfile.TemporaryDirectory() as tool_tmp:
            bundletool = Path(tool_tmp) / "bundletool.jar"
            bundletool.write_bytes(b"")
            with mock.patch.object(vps, "find_tool", side_effect=jdk_tools), \
                 mock.patch.object(vps, "java_executable", return_value="/tools/java"), \
                 mock.patch.object(vps, "run_tool", side_effect=tool_dispatcher(fp)), \
                 mock.patch.dict(os.environ, {"BUNDLETOOL_JAR": str(bundletool)}):
                return vps.verify_aab(path, expected_cert=fp)

    def _lines_for(self, entry: str, *attrs: str) -> dict[str, list[str]]:
        return {name: (list(attrs) if name == entry else [
            digest_attrs(AabSectionDigestCoverage.PAYLOAD[name])["sha256"]])
            for name in AabSectionDigestCoverage.PAYLOAD}

    def test_a_sha256_only_payload_digest_accepted(self):
        d = digest_attrs(AabSectionDigestCoverage.PAYLOAD[self.ENTRY])
        report = self._run(self._lines_for(self.ENTRY, d["sha256"]))
        self.assertEqual("COMPLETE", report["status"], report)

    def test_b_sha1_only_payload_digest_accepted(self):
        d = digest_attrs(AabSectionDigestCoverage.PAYLOAD[self.ENTRY])
        report = self._run(self._lines_for(self.ENTRY, d["sha1"]))
        self.assertEqual("COMPLETE", report["status"], report)

    def test_c_both_sha256_and_sha1_valid_accepted(self):
        d = digest_attrs(AabSectionDigestCoverage.PAYLOAD[self.ENTRY])
        report = self._run(self._lines_for(self.ENTRY, d["sha256"], d["sha1"]))
        self.assertEqual("COMPLETE", report["status"], report)

    def test_d_sha256_valid_sha1_incorrect_rejected(self):
        d = digest_attrs(AabSectionDigestCoverage.PAYLOAD[self.ENTRY])
        report = self._run(self._lines_for(self.ENTRY, d["sha256"], "SHA1-Digest: " + "A" * 28 + "="))
        self.assertEqual("FAILED", report["status"])
        self.assertTrue(any("sha1-digest mismatch" in e for e in report["errors"]), report["errors"])

    def test_e_sha1_valid_sha256_incorrect_rejected(self):
        d = digest_attrs(AabSectionDigestCoverage.PAYLOAD[self.ENTRY])
        report = self._run(self._lines_for(self.ENTRY, "SHA-256-Digest: " + "B" * 44 + "=", d["sha1"]))
        self.assertEqual("FAILED", report["status"])
        self.assertTrue(any("sha-256-digest mismatch" in e for e in report["errors"]), report["errors"])

    def test_f_unsupported_payload_digest_alone_rejected(self):
        d = digest_attrs(AabSectionDigestCoverage.PAYLOAD[self.ENTRY])
        report = self._run(self._lines_for(self.ENTRY, d["sha512"]))
        self.assertEqual("FAILED", report["status"])
        self.assertTrue(any("unsupported payload digest" in e and "sha-512-digest" in e
                            for e in report["errors"]), report["errors"])

    def test_g_supported_plus_unsupported_payload_digest_rejected(self):
        d = digest_attrs(AabSectionDigestCoverage.PAYLOAD[self.ENTRY])
        report = self._run(self._lines_for(self.ENTRY, d["sha256"], d["sha512"]))
        self.assertEqual("FAILED", report["status"])
        self.assertTrue(any("unsupported payload digest" in e for e in report["errors"]), report["errors"])

    def test_h_malformed_base64_in_either_supported_digest_rejected(self):
        d = digest_attrs(AabSectionDigestCoverage.PAYLOAD[self.ENTRY])
        for bad_key in ("sha256", "sha1"):
            with self.subTest(bad_key=bad_key):
                lines = [d["sha256"], d["sha1"]]
                idx = 0 if bad_key == "sha256" else 1
                attr = "SHA-256-Digest" if bad_key == "sha256" else "SHA1-Digest"
                lines[idx] = attr + ": !!!not-base64!!!"
                report = self._run(self._lines_for(self.ENTRY, *lines))
                self.assertEqual("FAILED", report["status"])
                attr_key = "sha-256-digest" if bad_key == "sha256" else "sha1-digest"
                self.assertTrue(any(attr_key + " mismatch or malformed base64" in e
                                    for e in report["errors"]), report["errors"])

    def test_i_missing_payload_digest_rejected(self):
        lines = {name: (["X-NonDigest-Metadata: harmless"] if name == self.ENTRY else
                        [digest_attrs(AabSectionDigestCoverage.PAYLOAD[name])["sha256"]])
                 for name in AabSectionDigestCoverage.PAYLOAD}
        report = self._run(lines)
        self.assertEqual("FAILED", report["status"])
        self.assertTrue(any("missing manifest digest" in e for e in report["errors"]), report["errors"])

    def test_j_tampered_payload_bytes_rejected(self):
        d = digest_attrs(AabSectionDigestCoverage.PAYLOAD[self.ENTRY])
        report = self._run(self._lines_for(self.ENTRY, d["sha256"], d["sha1"]), tamper=True)
        self.assertEqual("FAILED", report["status"])
        self.assertEqual(2, sum("mismatch or malformed base64" in e for e in report["errors"]),
                         report["errors"])

    def test_k_multiple_payload_entries_one_invalid_rejects_entire_aab(self):
        second = "base/manifest/AndroidManifest.xml"
        d1 = digest_attrs(AabSectionDigestCoverage.PAYLOAD[self.ENTRY])
        d2 = digest_attrs(AabSectionDigestCoverage.PAYLOAD[second])
        lines = {self.ENTRY: [d1["sha256"]],
                 second: [d2["sha256"], "SHA1-Digest: " + "C" * 28 + "="]}
        report = self._run(lines)
        self.assertEqual("FAILED", report["status"])
        self.assertTrue(any("sha1-digest mismatch" in e and second in e
                            for e in report["errors"]), report["errors"])


if __name__ == "__main__":
    unittest.main()
