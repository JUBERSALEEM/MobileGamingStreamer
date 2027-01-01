#!/usr/bin/env python3
"""Static guards for the deep senior audit fixes (clock, heat, keyframe, geometry)."""
from pathlib import Path
import unittest

APP = Path(__file__).resolve().parents[1] / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer'
CAP = APP / 'capture'


class SeniorDeepAuditWiring(unittest.TestCase):
    def test_output_clock_uses_period_quantised_shared_timebase(self):
        clock = (CAP / 'OutputFrameClock.kt').read_text(encoding='utf-8')
        for token in (
            'private var periodsSinceOrigin = 0L',
            'val elapsedPeriods = (periodsSinceOrigin - lastPresentedPeriods).coerceAtLeast(1L)',
            'val pts = FramePacing.nextPresentationNs(lastPtsNs + elapsedPeriods * periodNs, lastPtsNs)',
            'internal fun lastPts(): Long = lastPtsNs',
            'internal fun rollbackPresentation(previousPtsNs: Long)',
            'nextDueNs = if (lastPresentNs > 0L) lastPresentNs + period else 0L',
            'originNs = if (lastPresentNs > 0L) lastPresentNs else 0L',
            'periodsSinceOrigin = (presentedDueNs - originNs) / periodNs + 1L',
        ):
            self.assertIn(token, clock)
        engine = (CAP / 'DualOutputEngine.kt').read_text(encoding='utf-8')
        self.assertIn('val ptsBefore = clock?.lastPts() ?: -1L', engine)
        self.assertIn('clock?.rollbackPresentation(ptsBefore)', engine)

    def test_sustained_heat_verdict_survives_single_dropped_sample(self):
        asi = (CAP / 'AsiCoordinator.kt').read_text(encoding='utf-8')
        for token in (
            'val freshHeat = sustainedMultiStreamHeatAtMs?.let { now - it in 0..15_000L } == true',
            'val sustainedHeatNow = multiStreamSustainedExcess || freshHeat',
            'aggregatePixelsPerSecond, sustainedHeatNow)',
            'aggregatePixelsPerSecond, sustainedHeatNow,',
            '@Synchronized fun sustainedMultiStreamHeat(now: Long): Boolean',
        ):
            self.assertIn(token, asi)
        self.assertNotIn('aggregatePixelsPerSecond, multiStreamSustainedExcess)', asi)
        evidence = (CAP / 'RuntimePerformanceEvidence.kt').read_text(encoding='utf-8')
        self.assertIn('val sustainedHeatNow = !sessionStale && device.sustainedHeatPressure && heatEvidenceFresh', evidence)
        self.assertIn('val thermalSeverity = if (sustainedHeatNow', evidence)

    def test_keyframe_retry_has_explicit_bounded_deadline(self):
        retry = (CAP / 'KeyframeRetryPolicy.kt').read_text(encoding='utf-8')
        for token in ('maxAwaitingMs: Long = 8_000L', 'fun expired(nowMs: Long): Boolean',
                      'val awaitingDurationMs'):
            self.assertIn(token, retry)
        pipeline = (CAP / 'OutputPipeline.kt').read_text(encoding='utf-8')
        self.assertIn('if (keyframeRetry.expired(nowDrainMs)) {', pipeline)
        self.assertIn('Log.w(TAG, "[$id] keyframe withhold deadline exceeded', pipeline)
        # Bounded withhold keeps draining (and dropping deltas) so a later IDR
        # can recover; breaking the drain loop permanently kills video because
        # openTransport never starts a replacement drain thread.
        self.assertNotIn('reportDrainDeath("keyframe withhold deadline exceeded"', pipeline)
        self.assertNotIn('if (withholdExpired) break', pipeline)
        self.assertNotIn('var withholdExpired = false', pipeline)
        self.assertIn('drain continuing, deltas withheld pending IDR or watchdog', pipeline)

    def test_output_orientation_contract_rejects_rotated_pixels(self):
        contract = (CAP / 'OutputOrientationContract.kt').read_text(encoding='utf-8')
        self.assertIn('rotated == 0 &&', contract)
        self.assertIn('actualWidth == expectedWidth && actualHeight == expectedHeight', contract)

    def test_manual_precision_and_exact_quality_contracts_preserved(self):
        bitrate = (CAP / 'BitratePolicy.kt').read_text(encoding='utf-8')
        self.assertIn('const val GLOBAL_MAX_BPS = 25_000_000', bitrate)
        self.assertIn('"1440p" -> if (sixty) Range(12_000_000, 22_000_000, 25_000_000)', bitrate)
        profile = (APP / 'destinations/DestinationProfile.kt').read_text(encoding='utf-8')
        self.assertIn('const val MAX_VIDEO_KBPS = 25_000', profile)


if __name__ == '__main__':
    unittest.main()
