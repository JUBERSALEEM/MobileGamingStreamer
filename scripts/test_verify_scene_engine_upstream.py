import hashlib
import json
from pathlib import Path
import tempfile
import unittest

from verify_scene_engine_upstream import verify


class VerifySceneEngineUpstreamTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.module = self.root / "scene-engine"
        self.module.mkdir()
        self.source = self.module / "Source.kt"
        self.source.write_text("package original\n")
        self.entry = {
            "local": "scene-engine/Source.kt",
            "sha256": hashlib.sha256(self.source.read_bytes()).hexdigest(),
        }

    def manifest(self, entries):
        (self.module / "upstream-manifest.json").write_text(json.dumps({"files": entries}))

    def test_exact_source_passes(self):
        self.manifest([self.entry])
        self.assertEqual([], verify(self.root))

    def test_changed_source_fails(self):
        self.manifest([self.entry])
        self.source.write_text("package modified\n")
        self.assertTrue(any("Changed upstream" in e for e in verify(self.root)))

    def test_missing_source_fails(self):
        self.manifest([self.entry])
        self.source.unlink()
        self.assertTrue(any("Missing" in e for e in verify(self.root)))

    def test_paths_outside_module_are_refused(self):
        self.manifest([dict(self.entry, local="outside.kt")])
        self.assertTrue(any("Outside module" in e for e in verify(self.root)))

    def test_duplicate_entries_are_refused(self):
        self.manifest([self.entry, self.entry])
        self.assertTrue(any("Duplicate" in e for e in verify(self.root)))

    def test_reviewed_adaptation_keeps_original_hash_and_verifies_patch(self):
        self.source.write_text("package adapted\n")
        patch = dict(self.entry, sha256=hashlib.sha256(self.source.read_bytes()).hexdigest(), reason="Host capture gate")
        (self.module / "upstream-manifest.json").write_text(json.dumps({"files": [self.entry], "adaptations": [patch]}))
        self.assertEqual([], verify(self.root))

    def test_unexplained_adaptation_fails(self):
        patch = dict(self.entry, reason="")
        (self.module / "upstream-manifest.json").write_text(json.dumps({"files": [self.entry], "adaptations": [patch]}))
        self.assertTrue(any("Unexplained" in e for e in verify(self.root)))

    def test_unknown_adaptation_fails(self):
        patch = dict(self.entry, local="scene-engine/Other.kt", reason="Missing upstream")
        (self.module / "upstream-manifest.json").write_text(json.dumps({"files": [self.entry], "adaptations": [patch]}))
        self.assertTrue(any("no upstream record" in e for e in verify(self.root)))


if __name__ == "__main__":
    unittest.main()
