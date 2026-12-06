package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Part E extra-output slot pins: one independent output on the shared
 * encoder, with secondary-identical semantics — own retry budget,
 * own confirmation, loud output-scoped failure that never stops the
 * session. Drives the REAL router/driver/health monitor with fake
 * socket/timer/clock seams.
 */
class ExtraOutputSlotTest {
    private class FakeSocket(var retryAccepted: Boolean = true) : ExtraOutputSocket {
        val connected = mutableListOf<String>()
        var disconnects = 0
        var reTriesSet = mutableListOf<Int>()
        var retries = 0
        override fun connect(url: String) {
            connected.add(url)
        }

        override fun disconnect() {
            disconnects++
        }

        override fun setReTries(count: Int) {
            reTriesSet.add(count)
        }

        override fun reTry(reason: String): Boolean {
            retries++
            return retryAccepted
        }
    }

    private class FakeTimer : RecoveryTimer {
        val scheduled = mutableListOf<Long>()
        var cancels = 0
        override fun schedule(delayMs: Long) {
            scheduled.add(delayMs)
        }

        override fun cancel() {
            cancels++
        }
    }

    private class FakeTelemetry(var bytes: Long = 0L) : ExtraOutputTelemetry {
        var generation: Long? = null
        var changeDuringRead: Long? = null
        override fun transportGeneration(): Long? = generation
        override fun bytesSend(): Long {
            changeDuringRead?.let { generation = it; changeDuringRead = null }
            return bytes
        }
        override fun sentVideo(): Long = bytes / 100
        override fun sentAudio(): Long = bytes / 200
        override fun droppedVideo(): Long = 0L
        override fun droppedAudio(): Long = 0L
        override fun queueItems(): Int = 0
        override fun queueBytesOut(): Long = 0L
        override fun congested(): Boolean = false
    }

    private class Harness(val socket: FakeSocket = FakeSocket()) {
        var nowMs = 1_000L
        var stopping = false
        val timer = FakeTimer()
        val telemetry = FakeTelemetry()
        val statusChanged = mutableListOf<String>()
        val failed = mutableListOf<String>()
        val diagnostics = mutableListOf<String>()
        var keyframes = 0
        val slot = ExtraOutputSlot(
            label = "Kick",
            index = 0,
            socket = socket,
            timer = timer,
            clockMs = { nowMs },
            stopping = { stopping },
            listener = object : ExtraOutputSlot.Listener {
                override fun onStatusChanged(slot: ExtraOutputSlot) {
                    statusChanged.add(slot.compact())
                }

                override fun onFailed(slot: ExtraOutputSlot, message: String) {
                    failed.add(message)
                }

                override fun onDiagnostic(slot: ExtraOutputSlot, id: String, detail: String) {
                    diagnostics.add("$id $detail")
                }

                override fun onRequestKeyframe() {
                    keyframes++
                }
            }
        )

        fun advance(ms: Long) {
            nowMs += ms
        }
    }

    @Test fun startAttachesAndReportsConnecting() {
        val h = Harness()
        h.slot.start("rtmp://live.example/app")
        assertEquals(listOf("rtmp://live.example/app"), h.socket.connected)
        assertEquals(listOf(StreamConnectionPolicy.MAX_ATTEMPTS), h.socket.reTriesSet)
        val status = h.slot.status()
        assertEquals(OutputAggregate.OutputState.CONNECTING, status.state)
        assertEquals("Kick", status.label)
        assertEquals("Kick connecting…", h.slot.compact())
        assertFalse(h.slot.confirmed)
        assertFalse(h.slot.failed)
    }

    @Test fun nonRtmpEndpointFailsLoudlyOnTheSlotOnly() {
        val h = Harness()
        h.slot.start("https://live.example/app")
        assertTrue(h.socket.connected.isEmpty())
        assertTrue(h.slot.failed)
        assertEquals(1, h.failed.size)
        assertEquals(OutputAggregate.OutputState.FAILED, h.slot.status().state)
        assertTrue(h.slot.compact().contains("failed"))
    }

    @Test fun videoEvidenceNotAudioBitrateConfirmsLive() {
        val h = Harness()
        h.slot.start("rtmp://live.example/app")
        h.slot.onConnectionStarted()
        h.slot.onConnectionSuccess()
        assertFalse(h.slot.confirmed)
        assertTrue(h.slot.status().detail.contains("waiting for frames"))
        h.slot.onNewBitrate(4_000_000L)
        assertFalse(h.slot.confirmed)
        h.slot.onVideoEvidence(true)
        assertTrue(h.slot.confirmed)
        assertEquals(OutputAggregate.OutputState.LIVE, h.slot.status().state)
        assertEquals(4_000_000L, h.slot.status().bitrateBps)
        assertEquals("Kick live 4000 kbps", h.slot.compact())
        assertEquals(1, h.keyframes)
        assertTrue(h.failed.isEmpty())
    }

    @Test fun zeroBitrateWaitsHarmlessly() {
        val h = Harness()
        h.slot.start("rtmp://live.example/app")
        h.slot.onConnectionSuccess()
        h.slot.onNewBitrate(0L)
        assertFalse(h.slot.confirmed)
        assertEquals(OutputAggregate.OutputState.CONNECTING, h.slot.status().state)
    }

    @Test fun connectionFailureRetriesThenExhaustsLoudly() {
        val h = Harness()
        h.slot.start("rtmp://live.example/app")
        h.slot.onConnectionFailed("Closed", true)
        assertEquals(OutputAggregate.OutputState.RECONNECTING, h.slot.status().state)
        assertEquals("retry 1 of ${StreamConnectionPolicy.MAX_ATTEMPTS}", h.slot.status().detail)
        // Five bounded attempts, then the sixth failure exhausts.
        repeat(StreamConnectionPolicy.MAX_ATTEMPTS) {
            h.advance(1_000L)
            h.slot.onRetryTimerFired(true)
            assertFalse("attempt ${it + 1} must not fail the slot", h.slot.failed)
            h.advance(1_000L)
            h.slot.onConnectionFailed("Closed", true)
        }
        assertTrue(h.slot.failed)
        assertEquals(1, h.failed.size)
        assertEquals(StreamConnectionPolicy.MAX_ATTEMPTS, h.slot.reconnects())
        assertEquals(OutputAggregate.OutputState.FAILED, h.slot.status().state)
        assertTrue(h.slot.status().detail.isNotBlank())
        assertTrue(h.slot.compact().startsWith("Kick failed"))
    }

    @Test fun refusedRetryStopsWithoutBurningAttempts() {
        val h = Harness(FakeSocket(retryAccepted = false))
        h.slot.start("rtmp://live.example/app")
        h.slot.onConnectionFailed("Closed", true)
        h.advance(2_000L)
        h.slot.onRetryTimerFired(true)
        assertTrue(h.slot.failed)
    }

    @Test fun nonRetryableReasonFailsFast() {
        val h = Harness()
        h.slot.start("rtmp://live.example/app")
        h.slot.onConnectionFailed("auth failed", true)
        assertTrue(h.slot.failed)
        assertEquals(0, h.slot.reconnects())
        assertTrue(h.timer.scheduled.isEmpty())
    }

    @Test fun staleCallbacksAfterStopAreIgnored() {
        val h = Harness()
        h.slot.start("rtmp://live.example/app")
        h.slot.stop()
        assertEquals(1, h.socket.disconnects)
        h.slot.onConnectionSuccess()
        h.slot.onNewBitrate(4_000_000L)
        h.slot.onVideoEvidence(true)
        h.slot.onConnectionFailed("Closed", true)
        assertFalse(h.slot.confirmed)
        assertFalse(h.slot.failed)
        assertTrue(h.failed.isEmpty())
    }

    @Test fun stoppingMutesCallbacksAndReadsStopped() {
        val h = Harness()
        h.slot.start("rtmp://live.example/app")
        h.stopping = true
        h.slot.onConnectionFailed("Closed", true)
        h.slot.onDisconnect()
        assertFalse(h.slot.failed)
        assertEquals(OutputAggregate.OutputState.STOPPED, h.slot.status().state)
    }

    @Test fun authErrorFailsWithKeyRefused() {
        val h = Harness()
        h.slot.start("rtmp://live.example/app")
        h.slot.onAuthError()
        assertTrue(h.slot.failed)
        assertTrue(h.slot.failureDetail.contains("key refused"))
        assertEquals(1, h.failed.size)
    }

    @Test fun unexpectedDisconnectFails() {
        val h = Harness()
        h.slot.start("rtmp://live.example/app")
        h.slot.onConnectionSuccess()
        h.slot.onDisconnect()
        assertTrue(h.slot.failed)
        assertTrue(h.slot.failureDetail.contains("disconnected"))
    }

    @Test fun startupBoundDrivesRetryOnce() {
        val h = Harness()
        h.slot.start("rtmp://live.example/app")
        h.advance(ExtraOutputSlot.STARTUP_TIMEOUT_MS - 1)
        h.slot.checkStartupBound()
        assertFalse(h.slot.failed)
        assertEquals(OutputAggregate.OutputState.CONNECTING, h.slot.status().state)
        h.advance(2)
        h.slot.checkStartupBound()
        assertEquals(OutputAggregate.OutputState.RECONNECTING, h.slot.status().state)
        assertEquals(1, h.timer.scheduled.size)
        // Inside the episode the bound rests (no double-schedule).
        h.advance(ExtraOutputSlot.STARTUP_TIMEOUT_MS)
        h.slot.checkStartupBound()
        assertEquals(1, h.timer.scheduled.size)
    }

    @Test fun recoveredSilentSocketHasItsOwnBoundAndCannotRetryForever() {
        val h = Harness()
        h.slot.start("rtmp://live.example/app")
        h.slot.onConnectionSuccess()
        h.slot.onVideoEvidence(true)
        h.slot.onConnectionFailed("Closed", true)
        h.advance(2_000L)
        h.slot.onRetryTimerFired(true)
        h.slot.onConnectionSuccess()
        assertFalse(h.slot.confirmed)
        h.advance(ExtraOutputSlot.STARTUP_TIMEOUT_MS - 1)
        h.slot.checkStartupBound()
        assertFalse(h.slot.failed)
        h.advance(1)
        h.slot.checkStartupBound()
        assertTrue(h.slot.failed)
        assertEquals(1, h.socket.disconnects)
        assertTrue(h.failed.single().contains("did not send video"))
        assertEquals(1, h.timer.scheduled.size)
        h.slot.onVideoEvidence(true)
        assertFalse(h.slot.confirmed)
    }

    @Test fun initialStartupTimeoutThenSilentReconnectTerminatesInsteadOfLooping() {
        val h = Harness()
        h.slot.start("rtmp://live.example/app")
        h.advance(ExtraOutputSlot.STARTUP_TIMEOUT_MS)
        h.slot.checkStartupBound()
        assertEquals(1, h.timer.scheduled.size)
        h.advance(2_000L)
        h.slot.onRetryTimerFired(true)
        h.slot.onConnectionSuccess()
        h.advance(ExtraOutputSlot.STARTUP_TIMEOUT_MS)
        h.slot.checkStartupBound()
        assertTrue(h.slot.failed)
        assertEquals(1, h.timer.scheduled.size)
        assertEquals(1, h.socket.disconnects)
    }

    @Test fun recoveredVideoCancelsTheFreshBound() {
        val h = Harness()
        h.slot.start("rtmp://live.example/app")
        h.slot.onConnectionFailed("Closed", true)
        h.advance(2_000L)
        h.slot.onRetryTimerFired(true)
        h.slot.onConnectionSuccess()
        h.slot.onVideoEvidence(true)
        h.advance(ExtraOutputSlot.STARTUP_TIMEOUT_MS + 1)
        h.slot.checkStartupBound()
        assertTrue(h.slot.confirmed)
        assertFalse(h.slot.failed)
        assertEquals(0, h.socket.disconnects)
    }

    @Test fun confirmedSlotIgnoresTheStartupBound() {
        val h = Harness()
        h.slot.start("rtmp://live.example/app")
        h.slot.onConnectionSuccess()
        h.slot.onNewBitrate(4_000_000L)
        h.slot.onVideoEvidence(true)
        h.advance(ExtraOutputSlot.STARTUP_TIMEOUT_MS + 1)
        h.slot.checkStartupBound()
        assertTrue(h.slot.confirmed)
        assertFalse(h.slot.failed)
    }

    @Test fun socketBytesAloneDoNotConfirmWithoutVideoEvidence() {
        val h = Harness()
        h.slot.start("rtmp://live.example/app")
        h.slot.onConnectionSuccess()
        h.slot.sample(h.telemetry, lastEncoderFpsMs = 0L)
        assertFalse(h.slot.confirmed)
        h.advance(5_000L)
        h.telemetry.bytes = 50_000L
        h.slot.sample(h.telemetry, lastEncoderFpsMs = 0L)
        assertFalse("audio or other socket bytes cannot prove video", h.slot.confirmed)
        h.slot.onVideoEvidence(false)
        assertFalse(h.slot.confirmed)
        h.slot.onVideoEvidence(true)
        assertEquals(OutputAggregate.OutputState.LIVE, h.slot.status().state)
    }

    @Test fun oldVideoEvidenceCannotConfirmDuringRetryOrAfterStop() {
        val h = Harness()
        h.slot.start("rtmp://live.example/app")
        h.slot.onConnectionFailed("Closed", true)
        h.slot.onVideoEvidence(true)
        assertFalse(h.slot.confirmed)
        h.advance(2_000L)
        h.slot.onRetryTimerFired(true)
        h.slot.onConnectionSuccess()
        h.slot.onVideoEvidence(false)
        assertFalse(h.slot.confirmed)
        h.slot.onVideoEvidence(true)
        assertTrue(h.slot.confirmed)
        h.slot.stop()
        h.slot.start("rtmp://live.example/app")
        h.slot.stop()
        h.slot.onVideoEvidence(true)
        assertFalse(h.slot.confirmed)
    }

    @Test fun failedSlotSkipsSampling() {
        val h = Harness()
        h.slot.start("rtmp://live.example/app")
        h.slot.onAuthError()
        h.telemetry.bytes = 50_000L
        h.slot.sample(h.telemetry, lastEncoderFpsMs = 0L)
        assertFalse(h.slot.confirmed)
    }

    @Test fun keyframeFollowsRecoveryToo() {
        val h = Harness()
        h.slot.start("rtmp://live.example/app")
        h.slot.onConnectionFailed("Closed", true)
        h.advance(2_000L)
        h.slot.onRetryTimerFired(true)
        h.slot.onConnectionSuccess()
        assertEquals(1, h.keyframes)
        assertEquals(OutputAggregate.OutputState.CONNECTING, h.slot.status().state)
    }
    @Test fun extraSocketGenerationRaceRejectsOldHealthAndRequiresNewBaseline() {
        val h = Harness()
        h.slot.start("rtmp://live.example/app")
        h.slot.onConnectionSuccess(); h.slot.onVideoEvidence(true)
        h.telemetry.generation = 1
        repeat(4) {
            h.advance(5_000); h.telemetry.bytes += 1_000_000
            h.slot.sample(h.telemetry, h.nowMs)
        }
        val old = h.slot.sharedNetworkEvidence(2, 1, requireGeneration = true)
        assertTrue(old.ready)
        assertTrue(SharedNetworkHealth.assess(h.nowMs, listOf(old)).healthy)
        h.advance(5_000); h.telemetry.changeDuringRead = 2; h.telemetry.bytes = 20_000_000
        h.slot.sample(h.telemetry, h.nowMs)
        val mismatch = h.slot.sharedNetworkEvidence(2, 2, requireGeneration = true)
        assertFalse(mismatch.ready)
        assertFalse(SharedNetworkHealth.assess(h.nowMs, listOf(mismatch)).healthy)
        h.advance(5_000); h.slot.sample(h.telemetry, h.nowMs)
        val baseline = h.slot.sharedNetworkEvidence(2, 2, requireGeneration = true)
        assertTrue(baseline.ready)
        assertEquals(StreamHealth.UNKNOWN, baseline.health)
        assertEquals(null, baseline.socketWriteBps)
        assertEquals(0, h.socket.disconnects)
    }

}
