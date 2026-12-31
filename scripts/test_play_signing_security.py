#!/usr/bin/env python3
"""Signing separation, secret-redaction and verification-logic regression tests.

Mocks Android tool output only to test Python verification logic; these tests
do NOT simulate signing or claim APK/AAB verification.
"""
from __future__ import annotations

import os
import shutil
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

PROD_CERT = "a" * 64


def fake_apk_fixture(path: Path) -> Path:
    with zipfile.ZipFile(path, "w") as archive:
        archive.writestr("classes.dex", b"dex\n035\x00" + b"\0" * 104)
    return path


def fake_aab_fixture(path: Path) -> Path:
    with zipfile.ZipFile(path, "w") as archive:
        archive.writestr("BundleConfig.pb", b"")
        archive.writestr("base/manifest/AndroidManifest.xml", b"")
    return path


class PlaySigningSecurity(unittest.TestCase):
    def test_current_source_audit_and_secret_scan_pass(self):
        self.assertEqual([], vps.source_audit(ROOT))
        self.assertEqual([], vps.secret_scan(ROOT, env={}))

    def _copy_source_tree(self, destination: Path) -> Path:
        (destination / "app").mkdir(parents=True)
        shutil.copy(ROOT / "app/build.gradle.kts", destination / "app/build.gradle.kts")
        shutil.copy(ROOT / "CHANGELOG.md", destination / "CHANGELOG.md")
        status = ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/StudioStatus.kt"
        (destination / "app/StudioStatus.kt").write_text(status.read_text(encoding="utf-8"))
        # source_audit uses a fixed relative path for StudioStatus; replicate layout.
        target = destination / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/StudioStatus.kt"
        target.parent.mkdir(parents=True)
        shutil.copy(status, target)
        return destination / "app/build.gradle.kts"

    def test_source_audit_rejects_production_fallback_to_debug(self):
        with tempfile.TemporaryDirectory() as tmp:
            gradle = self._copy_source_tree(Path(tmp))
            text = gradle.read_text(encoding="utf-8")
            text = text.replace('signingConfig = signingConfigs.getByName("production")',
                                'signingConfig = signingConfigs.getByName("debug")')
            gradle.write_text(text, encoding="utf-8")
            errors = vps.source_audit(Path(tmp))
            self.assertTrue(any("playRelease signingConfig" in e for e in errors))
            self.assertTrue(any("exactly one production-signed" in e for e in errors))

    def test_source_audit_rejects_hardcoded_production_password(self):
        with tempfile.TemporaryDirectory() as tmp:
            gradle = self._copy_source_tree(Path(tmp))
            text = gradle.read_text(encoding="utf-8")
            text = text.replace('storePassword = System.getenv("MGS_PRODUCTION_KEYSTORE_PASSWORD")',
                                'storePassword = "not-env"')
            gradle.write_text(text, encoding="utf-8")
            errors = vps.source_audit(Path(tmp))
            self.assertTrue(any("hardcoded signing credential" in e for e in errors))
            self.assertTrue(any("production storePassword must come from env only" in e for e in errors))

    def test_source_audit_rejects_dev_signed_aab_guard_removal(self):
        with tempfile.TemporaryDirectory() as tmp:
            gradle = self._copy_source_tree(Path(tmp))
            gradle.write_text(gradle.read_text(encoding="utf-8")
                              .replace('":app:bundleRelease" in paths', 'false'), encoding="utf-8")
            errors = vps.source_audit(Path(tmp))
            self.assertTrue(any("dev-signed AAB guard" in e for e in errors))

    def test_redaction_removes_credentials_and_pem_markers(self):
        secret = "s3cr3t-prod-value"
        text = "storePassword=" + secret + "\n-----BEGIN PRIVATE KEY-----\nABC\n"
        redacted = vps.redact_secrets(text, [secret])
        self.assertNotIn(secret, redacted)
        self.assertNotIn("BEGIN PRIVATE KEY", redacted)
        self.assertEqual(2, redacted.count(vps.REDACTED))

    def test_secret_scan_flags_planted_credential_without_reporting_value(self):
        secret = "un1qu3-test-secret-value"
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            subprocess.run(["git", "init", "-q"], cwd=root, check=True,
                           stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            (root / "note.txt").write_text("value=" + secret + "\n", encoding="utf-8")
            subprocess.run(["git", "add", "note.txt"], cwd=root, check=True,
                           stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            findings = vps.secret_scan(root, env={"MGS_PRODUCTION_KEY_PASSWORD": secret})
            self.assertTrue(any("note.txt" in f for f in findings))
            for finding in findings:
                self.assertNotIn(secret, finding)

    def test_secret_scan_detects_pem_private_key_block_not_header_literal(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            subprocess.run(["git", "init", "-q"], cwd=root, check=True,
                           stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            (root / "literal.txt").write_text('sample = "-----BEGIN PRIVATE KEY-----"', encoding="utf-8")
            header = "-----BEGIN " + "PRIVATE KEY-----"
            footer = "-----END " + "PRIVATE KEY-----"
            (root / "real.txt").write_text(header + "\nAAAA\nBBBB\n" + footer + "\n", encoding="utf-8")
            subprocess.run(["git", "add", "literal.txt", "real.txt"], cwd=root, check=True,
                           stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            findings = vps.secret_scan(root, env={})
            self.assertTrue(any("real.txt" in f for f in findings))
            self.assertFalse(any("literal.txt" in f for f in findings))

    def test_artifact_checks_are_blocked_when_tools_missing(self):
        with tempfile.TemporaryDirectory() as tmp:
            apk = fake_apk_fixture(Path(tmp) / "app.apk")
            aab = fake_aab_fixture(Path(tmp) / "app.aab")
            with mock.patch.object(vps, "find_tool", return_value=None), \
                 mock.patch.dict(os.environ, {"BUNDLETOOL_JAR": ""}):
                self.assertEqual("BLOCKED", vps.verify_apk(apk)["status"])
                self.assertEqual("BLOCKED", vps.verify_aab(aab)["status"])

    def test_apk_certificate_separation_logic(self):
        aapt_out = (f"package: name='{vps.APP_ID}' versionCode='{vps.VERSION_CODE}' "
                    f"versionName='{vps.VERSION_NAME}'\nsdkVersion:'29'\ntargetSdkVersion:'36'\n")
        with tempfile.TemporaryDirectory() as tmp:
            apk = fake_apk_fixture(Path(tmp) / "app.apk")
            cert_in_use = {"value": vps.DEV_CERT_SHA256}
            def tool(tool_path, args):
                if args[0] == "dump":
                    return 0, aapt_out
                return 0, (f"Verified using v2 scheme: true\n"
                           f"certificate SHA-256 digest: {cert_in_use['value']}\n")
            with mock.patch.object(vps, "find_tool", return_value="/tools/apksigner"), \
                 mock.patch.object(vps, "run_tool", side_effect=tool):
                dev_report = vps.verify_apk(apk, expect_production=True)
                self.assertEqual("FAILED", dev_report["status"])
                self.assertTrue(any("development key" in e for e in dev_report["errors"]))
                cert_in_use["value"] = PROD_CERT
                prod_report = vps.verify_apk(apk, expected_cert=PROD_CERT, expect_production=True)
                self.assertEqual("COMPLETE", prod_report["status"])

    def test_existing_release_workflow_and_gitignore_preserved(self):
        workflow = (ROOT / ".github/workflows/release-verification.yml").read_text(encoding="utf-8")
        self.assertIn(vps.DEV_CERT_SHA256, workflow)
        self.assertIn(":app:assembleRelease", workflow)
        gitignore = (ROOT / ".gitignore").read_text(encoding="utf-8")
        self.assertIn("*.jks", gitignore)
        self.assertIn("*.keystore", gitignore)
        tracked = set(vps.tracked_files(ROOT))
        keystores = {name for name in tracked if name.lower().endswith((".jks", ".keystore"))}
        self.assertEqual({"debug-signing/debug.keystore"}, keystores)


if __name__ == "__main__":
    unittest.main()
