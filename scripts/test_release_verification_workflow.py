#!/usr/bin/env python3
"""Structural constraints for a read-only, exact-source release verification run."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]

class ReleaseVerificationWorkflow(unittest.TestCase):
    def test_release_candidate_is_exact_source_signed_and_never_published(self):
        workflow = (ROOT / '.github/workflows/release-verification.yml').read_text()
        for expected in ('workflow_dispatch:', 'contents: read', 'test "$(git rev-parse HEAD)" = "$GITHUB_SHA"',
                         'python3 scripts/verify_release_readiness.py', 'python3 scripts/verify_rtmp_transport.py',
                         ':app:assembleRelease', ':app:lintRelease', 'apksigner" verify',
                         "package: name='com.jubersaleem.mobilegamingstreamer'", 'sha256sum "$APK"',
                         'release-verification-${{ github.sha }}'):
            self.assertIn(expected, workflow)
        for prohibited in ('gh release', 'contents: write', 'release upload', 'upload-release-asset', 'git push'):
            self.assertNotIn(prohibited, workflow)
        self.assertIn('development signing key, not Play signing', workflow)
        self.assertIn('workflow_call:', workflow)
        existing = (ROOT / '.github/workflows/android-build.yml').read_text()
        self.assertIn('release_verification_only:', existing)
        self.assertIn('uses: ./.github/workflows/release-verification.yml', existing)
        self.assertIn('inputs.verify_only != true && inputs.release_verification_only != true', existing)
        self.assertIn('inputs.verify_only == true && inputs.release_verification_only != true', existing)

if __name__ == '__main__':
    unittest.main()
