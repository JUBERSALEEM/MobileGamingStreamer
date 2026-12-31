package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AsiControlFeedTest {
    @Test fun retiredOrOutOfOrderOwnersCannotReplaceCurrentSession() {
        var snapshot = AsiControlFeed.Snapshot()
        val feed = AsiControlFeed { snapshot = it }
        val old = feed.begin(true)
        feed.publish(old, AsiCoordinator.Plan(sequence = 1, sessionId = 1, atMs = 1))
        val current = feed.begin(true)
        assertTrue(snapshot.history.isEmpty())
        feed.publish(current, AsiCoordinator.Plan(sequence = 3, sessionId = 2, atMs = 3))
        feed.publish(old, AsiCoordinator.Plan(sequence = 100, sessionId = 1, atMs = 100))
        feed.publish(current, AsiCoordinator.Plan(sequence = 2, sessionId = 2, atMs = 2))
        feed.publish(current, AsiCoordinator.Plan(sequence = 4, sessionId = 1, atMs = 4))
        assertEquals(3L, snapshot.plan!!.sequence)
        feed.begin(false)
        feed.publish(current, AsiCoordinator.Plan(sequence = 4, sessionId = 2, atMs = 4))
        assertEquals(null, snapshot.plan)
        assertTrue(snapshot.history.isEmpty())
    }

    @Test fun realCoordinatorCommandsRetainReasonsAndSeparateOutputFromEffect() {
        var snapshot = AsiControlFeed.Snapshot()
        val feed = AsiControlFeed { snapshot = it }
        val ticket = feed.begin(true)
        val asi = AsiCoordinator(onDecision = { feed.publish(ticket, it) })
        asi.observeMemory(0, false)
        asi.evaluateThermal(0, 0, 0, .2f, 0)
        asi.updateGroups(0, listOf(AsiCoordinator.GroupInput("private-destination-id", 30, 30, 2, false)), true)
        val plan = asi.requestManualBitrates(1, listOf(AsiCoordinator.ManualBitrateRequest("private-destination-id", 4_000_000, 6_000_000, false)))
        assertTrue(asi.executeBitrate(1, "private-destination-id", plan.manualBitrates.getValue("private-destination-id").commandId!!) { true })
        var view = AsiControlModel.render(snapshot, 1, true)
        assertTrue(view.commands.any { it.value.contains("Setter returned") })
        assertTrue(view.history.any { it.title == "Manual bitrate command" && it.detail.contains("target and receiver unverified") })
        asi.observeEncodedOutput("private-destination-id", EncoderOutputEvidence.Window(2, 1002, 30, 100_000))
        view = AsiControlModel.render(snapshot, 1002, true)
        assertTrue(view.commands.any { it.value.contains("effect unverified") })
        assertTrue(view.history.any { it.title == "Post-command codec window" })
        assertFalse(view.history.toString().contains("private-destination-id"))
        assertTrue(AsiControlModel.render(snapshot, 1002, false).history.isEmpty())
        assertEquals("Observations stale", AsiControlModel.render(snapshot, 20_000, true).status)
    }

    @Test fun historyIsBoundedAndOnlyChangesGenerateEvents() {
        var snapshot = AsiControlFeed.Snapshot()
        val feed = AsiControlFeed { snapshot = it }
        val ticket = feed.begin(true)
        for (n in 1..100) feed.publish(ticket, AsiCoordinator.Plan(sequence = n.toLong(), atMs = n.toLong(), sessionId = 1,
            state = if (n % 2 == 0) AsiCoordinator.State.CAUTION else AsiCoordinator.State.STABLE))
        assertEquals(32, snapshot.history.size)
        assertEquals(100L, snapshot.history.last().atMs)
        feed.publish(ticket, AsiCoordinator.Plan(sequence = 101, atMs = 101, sessionId = 1, state = AsiCoordinator.State.CAUTION))
        assertEquals(100L, snapshot.history.last().atMs)
    }

    @Test fun independentPressureIsVisibleButStaleResetOrUnconfirmedEvidenceIsNot() {
        var snapshot = AsiControlFeed.Snapshot()
        val feed = AsiControlFeed { snapshot = it }
        val ticket = feed.begin(true)
        val asi = AsiCoordinator(onDecision = { feed.publish(ticket, it) })
        asi.observeIndependentTransport("a", 5_000, true, true)
        var view = AsiControlModel.render(snapshot, 5_000, true)
        assertTrue(view.signals.single { it.label == "Transport" }.value.contains("1 of 1"))
        assertTrue(view.detail.contains("transport queue pressure"))
        assertTrue(view.detail.contains("root cause is not confirmed"))
        asi.resetIndependentNetwork("a", 6_000)
        view = AsiControlModel.render(snapshot, 6_000, true)
        assertFalse(view.detail.contains("transport queue pressure"))
        asi.observeIndependentTransport("a", 7_000, false, true)
        view = AsiControlModel.render(snapshot, 7_000, true)
        assertFalse(view.detail.contains("transport queue pressure"))
    }

    @Test fun missingAndStaleReadingsCannotAppearClear() {
        var snapshot = AsiControlFeed.Snapshot()
        val feed = AsiControlFeed { snapshot = it }
        val ticket = feed.begin(true)
        val asi = AsiCoordinator(onDecision = { feed.publish(ticket, it) })
        asi.observeMemory(0, false); asi.evaluateThermal(0, 0, 0, .2f, 0)
        asi.updateGroups(0, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
        asi.evaluateThermal(20_000, null, 20_000, null, null)
        val view = AsiControlModel.render(snapshot, 20_000, true)
        assertEquals("UNKNOWN", view.signals.single { it.label == "Thermal risk" }.value)
        assertEquals("Unknown or stale", view.signals.single { it.label == "Memory" }.value)
        assertEquals("Unknown or stale", view.signals.single { it.label == "Capture" }.value)
    }
}
