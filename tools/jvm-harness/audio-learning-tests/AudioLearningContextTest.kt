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
        assertTrue(AdaptiveWorkloadStore.status.value.startsWith("Observing"))
        AudioStudioStore.save(context, AudioStudioSettings(game = true, gameDynamics = true))
        assertNotEquals(before, key())
        assertTrue(AdaptiveWorkloadStore.status.value.startsWith("Learning stopped"))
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
        assertTrue(AdaptiveWorkloadStore.status.value.startsWith("Learning stopped"))
    }
}
