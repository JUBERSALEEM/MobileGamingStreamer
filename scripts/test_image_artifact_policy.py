"""Prevent screenshot evidence from being committed back into the source repository."""
from pathlib import Path
import subprocess
import unittest

ROOT = Path(__file__).resolve().parents[1]

class ImageArtifactPolicyTest(unittest.TestCase):
    def test_no_tracked_png_files(self):
        paths = subprocess.check_output(['git', 'ls-files', '-z'], cwd=ROOT).decode().split('\0')
        self.assertEqual([], [p for p in paths if p.lower().endswith('.png')])

    def test_png_ignore_is_case_insensitive(self):
        for name in ('audit/check.png', 'audit/check.PNG', 'nested/check.PnG'):
            result = subprocess.run(['git', 'check-ignore', '--quiet', name], cwd=ROOT)
            self.assertEqual(0, result.returncode, name)

    def test_android_build_does_not_commit_or_push_generated_evidence(self):
        source = (ROOT / '.github/workflows/android-build.yml').read_text()
        self.assertNotIn('git push origin HEAD', source)
        self.assertNotIn('git add audit/ui-render-review', source)
        self.assertIn('app/build/outputs/roborazzi/SOURCE.txt', source)
        self.assertIn('name: scene-studio-screenshots', source)
        self.assertIn('app/build/outputs/roborazzi/*.png', source)

    def test_evidence_is_artifact_only_and_read_only(self):
        source = (ROOT / '.github/workflows/deep-streaming-evidence.yml').read_text()
        self.assertIn('contents: read', source)
        self.assertNotIn('contents: write', source)
        for command in ('git push', 'git commit', 'git add', 'git clone'):
            self.assertNotIn(command, source)
        self.assertIn('actions/upload-artifact@v4', source)
        self.assertIn('path: render-artifacts/', source)
        self.assertNotIn('  push:', source)

if __name__ == '__main__':
    unittest.main()
