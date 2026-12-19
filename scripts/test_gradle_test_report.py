import subprocess
import sys
import tempfile
import time
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
REPORTER = ROOT / "scripts/report_gradle_test_results.py"
MODULES = {
    "app": "app/build/test-results/testDebugUnitTest",
    "scene-engine": "scene-engine/build/test-results/testDebugUnitTest",
    "rtmp-transport": "rtmp-transport/build/test-results/testDebugUnitTest",
}


def report_path(root: Path, module: str) -> Path:
    return root / MODULES[module] / "TEST-example.xml"


class GradleTestReportTest(unittest.TestCase):
    def write_report(self, root: Path, module: str, content: str) -> None:
        path = report_path(root, module)
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content, encoding="utf-8")

    def write_pass(self, root: Path, module: str, class_name: str) -> None:
        self.write_report(root, module,
            f'<testsuite name="{class_name}" tests="1"><testcase classname="{class_name}" name="works" /></testsuite>')

    def test_counts_nested_cases_and_preserves_exact_class_names(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            self.write_report(root, "app", """<testsuite name="outer"><testsuite package="example.app">
              <testcase classname="example.app.AlphaTest" name="passes" />
              <testcase classname="example.app.AlphaTest" name="fails"><failure message="expected" /></testcase>
              <testsuite><testcase classname="example.app.BetaTest" name="skips"><skipped /></testcase></testsuite>
            </testsuite></testsuite>""")
            self.write_pass(root, "scene-engine", "example.scene.GeometryTest")
            self.write_pass(root, "rtmp-transport", "example.rtmp.SenderTest")
            summary = root / "summary.txt"
            classes = root / "classes.txt"
            result = subprocess.run([sys.executable, str(REPORTER), "--repo", str(root),
                "--output", str(summary), "--classes-file", str(classes)],
                text=True, capture_output=True)
            self.assertEqual(1, result.returncode)
            self.assertIn("TOTAL: test_classes=4 modules=3 cases=5 passed=3 failed=1 errors=0 skipped=1", result.stdout)
            inventory = classes.read_text(encoding="utf-8")
            self.assertIn("app::example.app.AlphaTest cases=2 passed=1 failed=1", inventory)
            self.assertIn("app::example.app.BetaTest cases=1 passed=0 failed=0 errors=0 skipped=1", inventory)
            self.assertIn("scene-engine::example.scene.GeometryTest", inventory)
            self.assertIn("rtmp-transport::example.rtmp.SenderTest", inventory)
            self.assertIn("failed=1", summary.read_text(encoding="utf-8"))

    def test_all_three_module_suites_must_report_executed_tests(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            for module in MODULES:
                self.write_pass(root, module, f"example.{module}.SmokeTest")
            result = subprocess.run([sys.executable, str(REPORTER), "--repo", str(root)],
                text=True, capture_output=True)
            self.assertEqual(0, result.returncode, result.stderr)
            self.assertIn("TOTAL: test_classes=3 modules=3 cases=3 passed=3 failed=0 errors=0 skipped=0", result.stdout)

    def test_stale_reports_do_not_count_for_a_new_run(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            for module in MODULES:
                path = report_path(root, module)
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text('<testsuite><testcase classname="StaleTest" name="old" /></testsuite>', encoding="utf-8")
                Path(path).touch()
            result = subprocess.run([sys.executable, str(REPORTER), "--repo", str(root),
                "--since-ns", str(time.time_ns() + 10_000_000_000)], text=True, capture_output=True)
            self.assertEqual(1, result.returncode)
            self.assertIn("no current TEST-*.xml reports", result.stderr)
            self.assertIn("test_classes=0", result.stdout)

    def test_missing_module_report_is_a_failure(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            self.write_pass(root, "app", "example.app.ReadyTest")
            self.write_pass(root, "scene-engine", "example.scene.ReadyTest")
            result = subprocess.run([sys.executable, str(REPORTER), "--repo", str(root)],
                text=True, capture_output=True)
            self.assertEqual(1, result.returncode)
            self.assertIn("rtmp-transport: no current TEST-*.xml reports", result.stderr)

    def test_all_skipped_module_is_not_mistaken_for_executed_coverage(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            self.write_pass(root, "app", "example.app.ReadyTest")
            self.write_report(root, "scene-engine",
                '<testsuite><testcase classname="example.scene.SkippedTest" name="skipped"><skipped /></testcase></testsuite>')
            self.write_pass(root, "rtmp-transport", "example.rtmp.ReadyTest")
            result = subprocess.run([sys.executable, str(REPORTER), "--repo", str(root)],
                text=True, capture_output=True)
            self.assertEqual(1, result.returncode)
            self.assertIn("scene-engine: no non-skipped passing test cases", result.stderr)
            self.assertIn("skipped=1", result.stdout)


if __name__ == "__main__":
    unittest.main()
