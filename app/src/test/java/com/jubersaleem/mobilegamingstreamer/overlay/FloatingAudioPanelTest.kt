package com.jubersaleem.mobilegamingstreamer.overlay

import android.graphics.Color
import android.view.View
import android.widget.Button
import android.widget.SeekBar
import android.widget.Switch
import com.jubersaleem.mobilegamingstreamer.capture.AudioStudioSettings
import com.jubersaleem.mobilegamingstreamer.capture.AudioStudioStore
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FloatingAudioPanelTest {
    private val context get() = RuntimeEnvironment.getApplication()
    @After fun reset() { AudioStudioStore.save(context, AudioStudioSettings()); AudioStudioStore.attached = false }

    @Test fun presetsSwitchesAndResetEditLiveSnapshotWithoutTaskNavigationOrNativeRouteChange() {
        AudioStudioStore.save(context, AudioStudioSettings(voiceFocus = false, gameGain = 0.73f, masterGain = 0.6f))
        AudioStudioStore.attached = true
        val panel = FloatingAudioPanel(context, Color.WHITE, Color.GRAY)
        panel.findViewWithTag<Button>("mic:Strong Noise Reduction").performClick()
        assertTrue(AudioStudioStore.settings.microphone)
        assertEquals(AudioStudioSettings.microphonePreset("Strong Noise Reduction").noiseMix, AudioStudioStore.settings.noiseMix)
        assertEquals(0.73f, AudioStudioStore.settings.gameGain)
        assertEquals(0.6f, AudioStudioStore.settings.masterGain)
        assertFalse(AudioStudioStore.settings.voiceFocus)
        panel.findViewWithTag<Button>("game:Immersive Gaming").performClick()
        assertEquals(AudioStudioSettings.gamePreset("Immersive Gaming").gameBass, AudioStudioStore.settings.gameBass)
        panel.findViewWithTag<Switch>("limiter").performClick()
        assertFalse(AudioStudioStore.settings.limiter)
        panel.findViewWithTag<Button>("resetLive").performClick()
        assertEquals(AudioStudioSettings(voiceFocus = false), AudioStudioStore.settings)
        assertTrue(AudioStudioStore.attached)
        assertNull(shadowOf(context).nextStartedActivity)
        assertNull(shadowOf(context).nextStartedService)
    }
    @Test fun buildingAndRefreshingDoesNotQuantizeGainOrOverwriteExternalEdits() {
        val initial = AudioStudioSettings(micGain = 0.733f, voiceFocus = false)
        AudioStudioStore.save(context, initial)
        val panel = FloatingAudioPanel(context, Color.WHITE, Color.GRAY)
        assertEquals(initial, AudioStudioStore.settings)
        // Programmatic slider changes are not user edits.
        panel.findViewWithTag<SeekBar>("micGain").progress = 100
        assertEquals(initial, AudioStudioStore.settings)
        AudioStudioStore.save(context, initial.copy(micGain = 1.5f, game = true))
        panel.refresh()
        assertEquals(75, panel.findViewWithTag<SeekBar>("micGain").progress)
        assertTrue(panel.findViewWithTag<Switch>("game").isChecked)
        panel.findViewWithTag<Switch>("clarity").performClick()
        assertEquals(1.5f, AudioStudioStore.settings.micGain)
        assertFalse(AudioStudioStore.settings.voiceFocus)
        assertNull(panel.findViewWithTag<View>("voiceFocus"))
    }
}
