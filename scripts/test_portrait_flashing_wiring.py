"""Static wiring checks for simultaneous phone/stream flashing in portrait.

Root causes addressed:
1. Capture VirtualDisplay dimensions were taken from the scene's OUTPUT aspect
   (1080x1920 for portrait), not the device display, forcing a destructive
   detach/resize/reattach on every portrait session start.
2. Android's onCapturedContentResize bursts had no settle window, so a
   portrait/landscape transition repeatedly detached the surface and flashed
   both the phone's capture indicator and the encoded stream.
3. Periodic floating HUD refresh ignored the persisted capture phase/source.
"""
import pathlib
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
MAIN = ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer"


def read(rel: str) -> str:
    return (MAIN / rel).read_text(encoding="utf-8")


class PortraitCaptureSizeWiring(unittest.TestCase):
    def test_capture_source_not_taken_from_scene_aspect(self):
        svc = read("capture/RtmpBroadcastService.kt")
        start = svc.index("private fun startDualIfPlanned")
        end = svc.index("private fun ", start + 40)
        segment = svc[start:end]
        self.assertIn("val (sourceWidth, sourceHeight, _) = screenMetrics()", segment)
        self.assertNotIn("composition.aspect.width", segment)
        self.assertNotIn("composition.aspect.height", segment)

    def test_dual_engine_settles_content_resize(self):
        engine = read("capture/DualOutputEngine.kt")
        self.assertIn("private val captureSizeSettler = CaptureSizeSettler()", engine)
        self.assertIn("captureSizeSettler.observe(width, height, android.os.SystemClock.elapsedRealtime())", engine)
        self.assertIn("captureSizeSettler.flush(android.os.SystemClock.elapsedRealtime())", engine)
        self.assertIn("captureSizeSettler.reset(sourceWidth, sourceHeight, android.os.SystemClock.elapsedRealtime())", engine)
        self.assertIn("display.setSurface(null)", engine)
        self.assertIn("texture.setDefaultBufferSize(width, height)", engine)
        self.assertIn("capture.resize(size.width, size.height, densityDpi)", engine)
        self.assertIn("capture.setSurface(checkNotNull(captureSurface))", engine)

    def test_shared_scene_source_settles_content_resize(self):
        src = read("scene/ReferenceSceneSource.kt")
        self.assertIn("val sizeSettler = com.jubersaleem.mobilegamingstreamer.capture.CaptureSizeSettler()", src)
        self.assertIn("sizeSettler.observe(width, height, android.os.SystemClock.elapsedRealtime())", src)
        self.assertIn("sizeSettler.flush(android.os.SystemClock.elapsedRealtime())", src)
        self.assertIn("sizeSettler.nextDueDelayMs(", src)

    def test_settler_policy_is_bounded_and_honest(self):
        settler = read("capture/CaptureSizeSettler.kt")
        self.assertIn("private val settleMs: Long = 200L", settler)
        self.assertIn("private val minApplyGapMs: Long = 600L", settler)
        self.assertIn("Transient sizes that settle back to the currently", settler)
        self.assertIn("applied size must never cause a rebind at all", settler)

    def test_inset_jitter_does_not_detach_capture_surface(self):
        engine = read("capture/DualOutputEngine.kt")
        src = read("scene/ReferenceSceneSource.kt")
        policy = read("capture/CaptureSizePolicy.kt")
        self.assertIn("CaptureSizePolicy.requiresSurfaceRebind(", engine)
        self.assertIn("CaptureSizePolicy.requiresSurfaceRebind(", src)
        self.assertIn('captureEvent("resize_ignored_inset_jitter"', engine)
        # Inset jitter must not invalidate the live scene frame or start a false
        # 4 s fresh-frame deadline against the old startup timestamp.
        jitter = src.split("if (size.differsFrom(captureWidth, captureHeight)) {", 1)[1].split(
            "return\n", 1)[0]
        self.assertNotIn("hasFrame = false", "\n".join(
            line for line in jitter.splitlines() if not line.lstrip().startswith("//")))
        self.assertIn("const val MAX_AXIS_DRIFT = 0.08f", policy)
        self.assertIn("if (currentLandscape != nextLandscape) return true", policy)

    def test_real_content_resize_never_detaches_the_shared_producer(self):
        engine = read("capture/DualOutputEngine.kt")
        segment = engine.split("private fun applyPendingCaptureSize()", 1)[1].split(
            "private fun drawPipeline(", 1)[0]
        code = "\n".join(line for line in segment.splitlines() if not line.lstrip().startswith("//"))
        # Any setSurface(null) here blanks the phone capture indicator and all
        # live outputs at once; the destructive rebind is only the bounded
        # freshness-deadline fallback in resizeRecovery.attempt.
        self.assertNotIn("setSurface(null)", code)
        self.assertIn("capture.resize(size.width, size.height, densityDpi)", segment)
        self.assertIn("replaceCaptureSurface(size.width, size.height, publishFence = false)", segment)
        self.assertIn("capture.setSurface(checkNotNull(captureSurface))", segment)
        self.assertIn("publishCaptureFence(texture)", segment)
        self.assertIn('captureEvent("resize_applied_atomic_swap")', segment)

    def test_main_activity_survives_orientation_change_without_splash(self):
        manifest = (ROOT / "app/src/main/AndroidManifest.xml").read_text(encoding="utf-8")
        self.assertIn('android:name=".MainActivity"', manifest)
        self.assertIn(
            'android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize|keyboardHidden|uiMode"',
            manifest
        )

    def test_hud_refresh_keeps_capture_state_fresh(self):
        hud = read("overlay/FloatingControlService.kt")
        start = hud.index("private fun refreshBroadcastState()")
        end = hud.index("private fun renderCaptureInterruption()")
        segment = hud[start:end]
        self.assertIn("KEY_CAPTURE_STATE", segment)
        self.assertIn("KEY_CAPTURE_SOURCE", segment)
        self.assertIn("KEY_OUTPUT_ORIENTATIONS", segment)
        self.assertIn("renderCaptureInterruption()", segment)


if __name__ == "__main__":
    unittest.main()
