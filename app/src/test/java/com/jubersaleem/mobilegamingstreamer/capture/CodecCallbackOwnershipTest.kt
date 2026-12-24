package com.jubersaleem.mobilegamingstreamer.capture

import com.pedro.encoder.CodecCallbackOwnership
import org.junit.Assert.*
import org.junit.Test

/**
 * Deterministic JVM tests for the exact production per-codec callback fence.
 * No Android classes, threads or timing.
 */
class CodecCallbackOwnershipTest {
    private class FakeCodec(val name: String)

    @Test fun retiredCodecCallbacksAreRejectedBeforeReplacementExists() {
        val fence = CodecCallbackOwnership<FakeCodec>()
        val old = FakeCodec("old")
        val token = fence.register(old)
        assertTrue(fence.owns(old, token))
        fence.retire(old)
        assertFalse(fence.owns(old, token))
        assertEquals(0L, fence.currentGeneration().let { if (it > token) 1L else 0L })
    }

    @Test fun replacementCodecNeverInheritsRetiredCallbackToken() {
        val fence = CodecCallbackOwnership<FakeCodec>()
        val old = FakeCodec("old")
        val oldToken = fence.register(old)
        val replacement = FakeCodec("new")
        val newToken = fence.register(replacement)
        assertTrue(newToken > oldToken)
        assertTrue(fence.owns(replacement, newToken))
        assertFalse(fence.owns(old, oldToken))
        assertFalse(fence.owns(old, newToken))
        assertFalse(fence.owns(replacement, oldToken))
        // Retiring the old codec after replacement registered must not touch the new owner.
        fence.retire(old)
        assertTrue(fence.owns(replacement, newToken))
        assertFalse(fence.owns(old, oldToken))
    }

    @Test fun retiringCurrentCodecInvalidatesOnlyItsOwnership() {
        val fence = CodecCallbackOwnership<FakeCodec>()
        val codec = FakeCodec("only")
        val token = fence.register(codec)
        fence.retire(codec)
        assertFalse(fence.owns(codec, token))
        assertNull(fence.currentInstance())
        assertTrue(fence.currentGeneration() > token)
    }

    @Test fun invalidTokensAndNullCodecsAreRejected() {
        val fence = CodecCallbackOwnership<FakeCodec>()
        val codec = FakeCodec("c")
        val token = fence.register(codec)
        assertFalse(fence.owns(null, token))
        assertFalse(fence.owns(codec, 0L))
        assertFalse(fence.owns(codec, -1L))
        assertFalse(fence.owns(codec, token + 1L))
        fence.retire(null)
        assertTrue(fence.owns(codec, token))
    }
}
