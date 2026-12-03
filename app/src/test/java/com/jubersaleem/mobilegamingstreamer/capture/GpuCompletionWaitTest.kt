package com.jubersaleem.mobilegamingstreamer.capture
import org.junit.Assert.*
import org.junit.Test
class GpuCompletionWaitTest {
    @Test fun onlySignaledTransfersOwnership() {
        var now = 0L; var calls = 0
        assertTrue(GpuCompletionWait.await({ slice -> now += slice; calls++
            if (calls == 3) GpuCompletionWait.Result.SIGNALED else GpuCompletionWait.Result.TIMEOUT }, { now }))
        assertEquals(3, calls)
    }
    @Test fun timeoutNeverTransfersOwnershipAndWaitSlicesAreBounded() {
        var now = 0L; var maximum = 0L
        assertFalse(GpuCompletionWait.await({ slice -> maximum = maxOf(maximum, slice); now += slice
            GpuCompletionWait.Result.TIMEOUT }, { now }, 125_000_000))
        assertEquals(125_000_000L, now); assertTrue(maximum <= 50_000_000)
    }
    @Test fun failedFenceCannotBeTreatedAsCompletion() {
        assertFalse(GpuCompletionWait.await({ GpuCompletionWait.Result.FAILED }, { 0L }))
    }
}
