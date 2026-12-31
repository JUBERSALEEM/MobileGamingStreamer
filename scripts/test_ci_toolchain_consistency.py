#!/usr/bin/env python3
"""Structural consistency checks for CI toolchain and Android build configuration.

Prevents silent drift across the workflows, Gradle runner and module build
scripts. These are source assertions, NOT CI execution or Android compilation.
"""
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[1]
WORKFLOWS = ROOT / ".github/workflows"
GRADLE_MODULES = ("app", "scene-engine", "rtmp-transport",
                  "rootencoder-encoder", "rootencoder-library")


class CiToolchainConsistency(unittest.TestCase):
    def test_all_gradle_workflows_pin_jdk_17_temurin_and_gradle_8_13(self):
        workflows = sorted(WORKFLOWS.glob("*.yml"))
        self.assertTrue(workflows)
        gradle_workflows = []
        for wf in workflows:
            text = wf.read_text(encoding="utf-8")
            if "gradle" not in text.lower():
                continue
            if "setup-gradle@v4" in text:
                gradle_workflows.append(wf.name)
                self.assertIn("gradle-version: '8.13'", text, wf.name)
                self.assertIn("actions/setup-java@v4", text, wf.name)
                self.assertIn("distribution: temurin", text, wf.name)
                self.assertIn("java-version: '17'", text, wf.name)
        self.assertEqual(
            {"android-build.yml", "release-verification.yml",
             "performance-candidate.yml", "physical-comparison-builds.yml"},
            set(gradle_workflows),
        )

    def test_broad_runner_pins_match_workflows(self):
        runner = (ROOT / "tools/jvm-harness/run.sh").read_text(encoding="utf-8")
        self.assertIn('EXPECTED_GRADLE_VERSION="8.13"', runner)
        self.assertIn('EXPECTED_JAVA_MAJOR="17"', runner)
        self.assertNotIn("./gradlew", runner)

    def test_root_plugin_versions_and_module_sdk_targets(self):
        root_gradle = (ROOT / "build.gradle.kts").read_text(encoding="utf-8")
        self.assertIn('id("com.android.application") version "8.13.2"', root_gradle)
        self.assertIn('id("com.android.library") version "8.13.2"', root_gradle)
        self.assertIn('id("org.jetbrains.kotlin.android") version "2.2.20"', root_gradle)
        self.assertIn('id("org.jetbrains.kotlin.plugin.compose") version "2.2.20"', root_gradle)
        for module in GRADLE_MODULES:
            gradle = (ROOT / module / "build.gradle.kts").read_text(encoding="utf-8")
            self.assertIn("compileSdk = 36", gradle, module)
            self.assertIn("sourceCompatibility = JavaVersion.VERSION_17", gradle, module)
            self.assertIn("targetCompatibility = JavaVersion.VERSION_17", gradle, module)
            self.assertIn('jvmTarget = "17"', gradle, module)

    def test_app_release_metadata_consistent(self):
        app = (ROOT / "app/build.gradle.kts").read_text(encoding="utf-8")
        self.assertIn('applicationId = "com.jubersaleem.mobilegamingstreamer"', app)
        self.assertIn("minSdk = 29", app)
        self.assertIn("targetSdk = 36", app)
        self.assertIn("versionCode = 105", app)
        self.assertIn('versionName = "0.5.94"', app)
        changelog = (ROOT / "CHANGELOG.md").read_text(encoding="utf-8")
        self.assertRegex(changelog, r"^## 0\.5\.94-dev\b", )
        self.assertIn('const val MgsVersionName = "0.5.94"',
                      (ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/StudioStatus.kt").read_text())

    def test_robolectric_precache_is_centralized_with_timeouts_and_required_sdks(self):
        script = (ROOT / "scripts/precache_robolectric_sdks.py").read_text(encoding="utf-8")
        self.assertIn("--connect-timeout", script)
        self.assertIn("--max-time", script)
        self.assertIn("14-robolectric-10818077-i7", script)
        self.assertIn("15-robolectric-13954326-i7", script)
        import sys
        sys.path.insert(0, str(ROOT / "scripts"))
        from precache_robolectric_sdks import required_sdks, SDK_VERSIONS
        levels = required_sdks(ROOT)
        self.assertEqual({34, 35}, levels)
        self.assertTrue(levels.issubset(SDK_VERSIONS.keys()))
        build = (WORKFLOWS / "android-build.yml").read_text(encoding="utf-8")
        self.assertEqual(2, build.count("python3 scripts/precache_robolectric_sdks.py"))
        self.assertNotIn("curl -fsSL --retry 5", build)
        self.assertNotIn("14-robolectric-10818077-i7", build)

    def test_app_gradle_kotlin_dsl_avoids_shadowed_java_package_and_closure_overload(self):
        # Hosted apk-only build run 51358943190 failed on these exact lines:
        # app/build.gradle.kts:37/152/155 "Unresolved reference: io" (java
        # extension shadows the java package) and :135 typed whenReady lambda
        # binding to Closure instead of Action.
        app = (ROOT / "app/build.gradle.kts").read_text(encoding="utf-8")
        self.assertIn("import java.io.File\n", app)
        self.assertNotIn("java.io.File(", app)
        self.assertNotIn("java.io.File.separator", app)
        # Force the Java Action SAM overload with implicit receiver; a lambda
        # alone binds the Groovy Closure overload and fails to compile.
        self.assertIn("gradle.taskGraph.whenReady(Action<TaskExecutionGraph> {", app)
        self.assertIn("val paths = allTasks.map { task -> task.path }", app)
        self.assertNotIn("whenReady { graph:", app)

    def test_no_workflow_triggers_another_workflow(self):
        for wf in sorted(WORKFLOWS.glob("*.yml")):
            text = wf.read_text(encoding="utf-8")
            self.assertNotIn("gh workflow run", text, wf.name)
            self.assertNotIn("/actions/workflows/", text, wf.name)

    def test_release_evidence_workflow_unchanged_in_scope(self):
        rel = (WORKFLOWS / "release-verification.yml").read_text(encoding="utf-8")
        self.assertIn("workflow_dispatch:", rel)
        self.assertIn("workflow_call:", rel)
        self.assertIn("contents: read", rel)
        self.assertNotIn("gh release", rel)


if __name__ == "__main__":
    unittest.main()
