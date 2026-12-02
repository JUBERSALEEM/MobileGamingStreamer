package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Android preference round-trip tests; requires the full Gradle/Robolectric runtime. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AudioStudioStoreTest {
    private val context get() = RuntimeEnvironment.getApplication()
    @After fun reset() { AudioStudioStore.save(context,AudioStudioSettings());AudioStudioStore.attached=false }
    @Test fun boundedParametersSurvivePreferenceRoundTrip() {
        AudioStudioStore.save(context,AudioStudioSettings(micGain=99f,gameGain=0f,noiseMix=0.3f,game=true))
        AudioStudioStore.load(context)
        assertEquals(2f,AudioStudioStore.settings.micGain)
        assertEquals(0f,AudioStudioStore.settings.gameGain)
        assertEquals(0.3f,AudioStudioStore.settings.noiseMix)
    }
    @Test fun unattachedSettingsNeverReportProcessingActive() {
        AudioStudioStore.save(context,AudioStudioSettings(game=true))
        AudioStudioStore.attached=false
        assertEquals(AudioProcessingState.DISABLED,AudioStudioStore.gameState())
    }
    @Test fun microphoneAndGameBypassAreIndependent() {
        AudioStudioStore.attached=true;AudioStudioStore.hasMicrophone=true;AudioStudioStore.hasGame=true
        AudioStudioStore.save(context,AudioStudioSettings(microphone=false,game=true))
        assertEquals(AudioProcessingState.BYPASSED,AudioStudioStore.microphoneState())
        assertEquals(AudioProcessingState.ACTIVE,AudioStudioStore.gameState())
        assertFalse(AudioStudioStore.settings.microphone)
    }
}
