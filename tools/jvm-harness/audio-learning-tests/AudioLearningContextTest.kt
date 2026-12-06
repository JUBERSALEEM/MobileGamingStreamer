package com.jubersaleem.mobilegamingstreamer.capture

import android.content.Context
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Executes production stores against in-memory Android stand-ins; not an Android test. */
class AudioLearningContextTest {
    @Test fun audioChangesAlterIdentityAndRetireAnActiveCollector() {
        val context = Context()
        AudioStudioStore.save(context, AudioStudioSettings())
        val profiles = mapOf("one" to DestinationProfile())
        val sessionSettings = StartupSessionSettings("both", 2, "default", "")
        fun key() = AdaptiveWorkloadStore.key(context, profiles, sessionSettings, false)
        val before = key()
        assertTrue(before != null)
        AdaptiveWorkloadStore.begin(context, 1, before, setOf("shared"), 1920 to 1080)
        AudioStudioStore.save(context, AudioStudioSettings())
        assertTrue(AdaptiveWorkloadStore.status.value.text.startsWith("Observing"))
        AudioStudioStore.save(context, AudioStudioSettings(game = true, gameDynamics = true))
        assertNotEquals(before, key())
        assertTrue(AdaptiveWorkloadStore.status.value.text.startsWith("Learning stopped"))
    }

    @Test fun audioEditCannotSlipBetweenIdentityAndCollectorRegistration() {
        val context = Context()
        AudioStudioStore.save(context, AudioStudioSettings())
        val inside = CountDownLatch(1)
        val release = CountDownLatch(1)
        val attempt = CountDownLatch(1)
        val saved = CountDownLatch(1)
        val first = Thread {
            AudioStudioStore.withStableSettings(context) {
                inside.countDown()
                check(release.await(5, TimeUnit.SECONDS))
                AdaptiveWorkloadStore.begin(context, 2, "context", setOf("shared"), 1920 to 1080)
            }
        }
        first.start()
        assertTrue(inside.await(5, TimeUnit.SECONDS))
        val second = Thread {
            attempt.countDown()
            AudioStudioStore.save(context, AudioStudioSettings(game = true))
            saved.countDown()
        }
        second.start()
        assertTrue(attempt.await(5, TimeUnit.SECONDS))
        assertEquals(false, saved.await(100, TimeUnit.MILLISECONDS))
        release.countDown()
        first.join(5000); second.join(5000)
        assertTrue(saved.await(1, TimeUnit.SECONDS))
        assertTrue(AdaptiveWorkloadStore.status.value.text.startsWith("Learning stopped"))
    }
    @Test fun retiringDuringPendingStorageReadCannotPersistOldSessionEvidence() {
        val context = Context()
        val prefs = context.getSharedPreferences("asi_local_workload_v1", Context.MODE_PRIVATE)
        val insideRead = CountDownLatch(1)
        val releaseRead = CountDownLatch(1)
        val newWrite = CountDownLatch(1)
        prefs.beforeStringRead = {
            insideRead.countDown()
            check(releaseRead.await(5, TimeUnit.SECONDS))
        }
        prefs.afterApply = { newWrite.countDown() }
        fun pressure(at: Long) = AdaptiveWorkloadLearning.Sample(at,
            listOf(AdaptiveWorkloadLearning.Group("shared", 60, 60, 1, RuntimeWorkloadEvidence.State.PRESSURED)),
            true, true, AsiCoordinator.Risk.CLEAR, AsiCoordinator.Risk.CLEAR, true,
            AudioEncodedProgress.State.LOCAL_PROGRESS)
        val oldKey = "a".repeat(64)
        val newKey = "b".repeat(64)
        AdaptiveWorkloadStore.begin(context, 100, oldKey, setOf("shared"), 1920 to 1080)
        // Match the expected capture identity for the real collector.
        fun fixed(sample: AdaptiveWorkloadLearning.Sample) = sample.copy(groups = sample.groups.map {
            it.copy(captureWidth = 1920, captureHeight = 1080)
        })
        AdaptiveWorkloadStore.observe(100, fixed(pressure(0)))
        assertTrue(insideRead.await(5, TimeUnit.SECONDS))
        AdaptiveWorkloadStore.retire()
        AdaptiveWorkloadStore.begin(context, 101, newKey, setOf("shared"), 1920 to 1080)
        AdaptiveWorkloadStore.observe(101, fixed(pressure(0)))
        prefs.beforeStringRead = null
        releaseRead.countDown()
        assertTrue(newWrite.await(5, TimeUnit.SECONDS))
        val records = AdaptiveWorkloadStore.records(context, System.currentTimeMillis())
        assertTrue(records.any { it.key == newKey })
        assertTrue(records.none { it.key == oldKey })
        AdaptiveWorkloadStore.retire()
    }

    @Test fun uiProgressReflectsOnlyContinuousCurrentEvidence() {
        val context = Context()
        AdaptiveWorkloadStore.begin(context, 102, "c".repeat(64), setOf("shared"), 1920 to 1080)
        fun sample(time: Long, audio: AudioEncodedProgress.State) = AdaptiveWorkloadLearning.Sample(time,
            listOf(AdaptiveWorkloadLearning.Group("shared", 30, 30, 1, RuntimeWorkloadEvidence.State.LOCAL_PROGRESS, 1920, 1080)),
            true, true, AsiCoordinator.Risk.CLEAR, AsiCoordinator.Risk.CLEAR, true, audio)
        AdaptiveWorkloadStore.observe(102, sample(0, AudioEncodedProgress.State.LOCAL_PROGRESS))
        AdaptiveWorkloadStore.observe(102, sample(2_000, AudioEncodedProgress.State.LOCAL_PROGRESS))
        assertTrue(AdaptiveWorkloadStore.status.value.text.contains("2 / 600 seconds"))
        assertTrue(AdaptiveWorkloadStore.status.value.display(2_000).contains("2 / 600 seconds"))
        assertTrue(AdaptiveWorkloadStore.status.value.display(7_001).contains("current progress unknown"))
        assertTrue(AdaptiveWorkloadStore.status.value.display(1_999).contains("current progress unknown"))
        AdaptiveWorkloadStore.observe(102, sample(4_000, AudioEncodedProgress.State.UNKNOWN))
        assertTrue(AdaptiveWorkloadStore.status.value.text.contains("waiting for continuous evidence"))
        AdaptiveWorkloadStore.retire()
    }

    @Test fun contextInvalidationDuringStorageReadCannotPersistTheRetiredCollector() {
        val context = Context()
        val prefs = context.getSharedPreferences("asi_local_workload_v1", Context.MODE_PRIVATE)
        val inside = CountDownLatch(1)
        val release = CountDownLatch(1)
        prefs.beforeStringRead = { inside.countDown(); check(release.await(5, TimeUnit.SECONDS)) }
        val key = "d".repeat(64)
        AdaptiveWorkloadStore.begin(context, 103, key, setOf("shared"), 1920 to 1080)
        fun sample(at: Long, revision: Long) = AdaptiveWorkloadLearning.Sample(at,
            listOf(AdaptiveWorkloadLearning.Group("shared", 60, 60, revision, RuntimeWorkloadEvidence.State.PRESSURED, 1920, 1080)),
            true, true, AsiCoordinator.Risk.CLEAR, AsiCoordinator.Risk.CLEAR, true,
            AudioEncodedProgress.State.LOCAL_PROGRESS)
        AdaptiveWorkloadStore.observe(103, sample(0, 1))
        assertTrue(inside.await(5, TimeUnit.SECONDS))
        AdaptiveWorkloadStore.observe(103, sample(2_000, 2)) // same session, retired collector
        assertTrue(AdaptiveWorkloadStore.status.value.text.contains("context changed"))
        prefs.beforeStringRead = null
        release.countDown()
        assertTrue(AdaptiveWorkloadStore.records(context, System.currentTimeMillis()).none { it.key == key })
        AdaptiveWorkloadStore.retire()
    }

}
