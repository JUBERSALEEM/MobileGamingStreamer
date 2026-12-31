"""Static wiring checks for multi-stream thermal heating optimizations.

These assert the structural links between the new aggregate detector, the
existing encoded admission / speculative mailbox policies, fresh device-heat
evidence, listener status timestamps and the dual-output Smart Auto clamp.
They complement (never replace) executable JVM tests and device qualification.
"""
import pathlib
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
CAPTURE = ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture"


def read(name: str) -> str:
    return (CAPTURE / name).read_text(encoding="utf-8")


class MultiStreamThermalOptimizationWiring(unittest.TestCase):
    def test_aggregate_detector_feeds_both_encoded_and_mailbox_policies(self):
        coordinator = read("AsiCoordinator.kt")
        self.assertIn("private val multiStreamThermalPressure = MultiStreamThermalPressure()", coordinator)
        self.assertIn("multiStreamThermalPressure.update(now, samples,\n            deviceThermalPressure, deviceHeatPressure)", coordinator)
        self.assertIn("PerOutputThermalPolicy.Signal(it.id, it.pixelsPerSecond, it.backpressured,\n                aggregatePixelsPerSecond, multiStreamSustainedExcess)", coordinator)
        self.assertIn("EncodedWorkloadGovernor.Signal(it.id, it.requestedFps, it.backpressured,\n                aggregatePixelsPerSecond, multiStreamSustainedExcess,\n                encoderBelowBand = encoderDeficitEvidence(it.indications, it.localEvidence))", coordinator)
        self.assertIn("Indication.PRESENTATION_DEFICIT in indications", coordinator)
        self.assertIn("Indication.ENCODER_OUTPUT_DEFICIT in indications", coordinator)
        self.assertIn("}, deviceHeat = deviceHeatPressure)", coordinator)
        self.assertIn("multiStreamThermalPressure.reset()", coordinator)

        detector = read("MultiStreamThermalPressure.kt")
        self.assertIn("MIN_GROUPS = 2", detector)
        self.assertIn("sustainedMs: Long = 10_000L", detector)
        self.assertIn("DEFAULT_CEILING_PIXELS_PER_SECOND: Long = 62_208_000L", detector)
        self.assertIn("samples.filter { !it.sharesNetworkEncoder }", detector)

    def test_governors_apply_sustained_aggregate_and_device_heat_without_oscillation(self):
        governor = read("EncodedWorkloadGovernor.kt")
        self.assertIn("val multiStreamSustainedExcess: Boolean = false", governor)
        self.assertIn("deviceHeat: Boolean = false", governor)
        self.assertIn("val pressure = codecPressure || osThermalPressure", governor)
        self.assertIn("multiStreamAggregatePressure=${signal.multiStreamSustainedExcess}", governor)
        self.assertIn("120_000", governor)
        self.assertIn("val coolWindowMs = if (h.thermal && os != null) 120_000L else 30_000L", governor)

        mailbox = read("PerOutputThermalPolicy.kt")
        self.assertIn("val aggregateExcess = signals.any { it.multiStreamSustainedExcess }", mailbox)
        self.assertIn("|| signal.multiStreamSustainedExcess", mailbox)
        self.assertIn("!deviceWideActive && known != null && known <= 1", mailbox)

    def test_fresh_device_heat_evidence_uses_existing_constrained_thresholds(self):
        coordinator = read("AsiCoordinator.kt")
        self.assertIn("(it.batteryTempDeciC ?: 0) >= 450 ||", coordinator)
        self.assertIn("(it.processCpuPercent ?: 0f) >= 100f", coordinator)
        self.assertIn("?.let { it >= 2 } == true) || (headroom != null && headroom >= 0.7f)", coordinator)
        self.assertIn("vitalsObservation?.takeIf { age(now, it.atMs)?.let { a -> a <= 15_000 } == true }", coordinator)

    def test_thermal_listener_status_carries_real_callback_timestamp(self):
        monitor = read("ThermalWorkloadMonitor.kt")
        self.assertIn("@Volatile private var listenerStatusAtMs: Long = Long.MIN_VALUE", monitor)
        self.assertIn("listenerStatusAtMs = SystemClock.elapsedRealtime()", monitor)
        self.assertIn("val callbackStatus = status.takeIf { listenerStatusAtMs >= 0L && now - listenerStatusAtMs <= 2_000L }", monitor)
        self.assertIn("asi.evaluateThermal(now, observedStatus, statusAtMs, headroom, observation.headroomAtMs)", monitor)
        self.assertIn(".take(8)", monitor)

    def test_dual_output_applies_smart_auto_advisory_cap_to_pacing_and_published_caps(self):
        engine = read("DualOutputEngine.kt")
        self.assertIn("ThermalWorkloadMonitor.effectiveEncodedCap(budget.commandedFps)", engine)
        self.assertIn("budget.copy(recommendedFps = minOf(budget.recommendedFps, effective),\n                    commandedFps = effective)", engine)
        self.assertIn("val submitted = OutputPacingActuation.applyBatch(changes)", engine)
        self.assertIn("ThermalWorkloadMonitor.publishEncodedCaps(accepted.plan.sessionId, active.map { budgets.getValue(it.id).commandedFps })", engine)
        monitor = read("ThermalWorkloadMonitor.kt")
        self.assertIn("internal fun effectiveEncodedCap(commandedFps: Int): Int", monitor)

    def test_critical_startup_refusal_covers_hot_battery_and_forecast(self):
        policy = read("ThermalWorkloadPolicy.kt")
        self.assertIn("fun startRefusal(status: Int?, evidence: SessionAdmission.ThermalEvidence? = null)", policy)
        self.assertIn("(evidence.batteryTempDeciC ?: 0) >= 480", policy)
        self.assertIn("(evidence.thermalHeadroom?.takeIf { it.isFinite() } ?: 0f) >= 0.95f", policy)
        service = read("RtmpBroadcastService.kt")
        self.assertIn("val startupThermal = DeviceVitals.readThermalConstraints(this)", service)
        self.assertIn("ThermalWorkloadPolicy.startRefusal(startupThermal.thermalStatus, startupThermal)", service)


if __name__ == "__main__":
    unittest.main()
