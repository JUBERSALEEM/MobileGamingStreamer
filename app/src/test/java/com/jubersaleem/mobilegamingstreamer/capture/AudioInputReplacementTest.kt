package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioInputReplacementTest {
    private class Input { var muted = false; var micMuted = false; var running = false; var disposed = false }
    @Test fun replacementIsMutedBeforeSynchronousFirstPcm() {
        val old = Input().apply { running = true }
        val replacement = Input()
        var current = old
        var firstPcmMuted = false
        AudioInputReplacement.replace(replacement, prepare = { it.muted = true; it.micMuted = true }, swap = {
            it.running = true
            firstPcmMuted = it.muted && it.micMuted
            current.running = false
            current = it
        }, cleanup = { it.disposed = true })
        assertTrue(firstPcmMuted); assertTrue(current === replacement)
        assertFalse(old.running); assertFalse(replacement.disposed)
    }
    @Test fun failedSwapDisposesCandidateAndPreservesFailure() {
        val candidate = Input()
        val failure = IllegalStateException("swap")
        var thrown: Throwable? = null
        try {
            AudioInputReplacement.replace(candidate, prepare = { it.muted = true }, swap = { throw failure }, cleanup = {
                it.disposed = true
                throw IllegalArgumentException("cleanup")
            })
        } catch (error: Throwable) { thrown = error }
        assertTrue(thrown === failure); assertTrue(candidate.disposed)
        assertEquals(1, failure.suppressed.size)
    }
    @Test fun failedPrivacyPreparationNeverStartsCandidate() {
        val candidate = Input()
        try {
            AudioInputReplacement.replace(candidate, prepare = { throw IllegalStateException("mute") },
                swap = { it.running = true }, cleanup = { it.disposed = true })
            throw AssertionError("expected privacy failure")
        } catch (_: IllegalStateException) { }
        assertFalse(candidate.running); assertTrue(candidate.disposed)
    }
}
