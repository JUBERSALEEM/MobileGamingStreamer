package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CompletableFuture

class CaptureCleanupTest {
    @Test fun bothNativeReleasesMustFinishEvenWhenOneAlreadyFinished() {
        val first = CompletableFuture<Unit>()
        val second = CompletableFuture<Unit>()
        val combined = checkNotNull(CaptureCleanup.combine(first, second))
        second.complete(Unit)
        assertFalse(combined.isDone)
        first.complete(Unit)
        assertTrue(combined.isDone && !combined.isCompletedExceptionally)
    }

    @Test fun failureIsNotErasedByLaterSuccessOrMissingSource() {
        val failed = CompletableFuture<Unit>().apply { completeExceptionally(IllegalStateException()) }
        val later = CompletableFuture<Unit>()
        val combined = checkNotNull(CaptureCleanup.combine(CaptureCleanup.combine(failed, later), null))
        later.complete(Unit)
        assertTrue(combined.isCompletedExceptionally)
    }
}
