package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.CompletableFuture

class CaptureConsentWaitTest {
    private class Owner {
        val queue = ArrayDeque<() -> Unit>()
        val timers = ArrayDeque<() -> Unit>()
        var generation = 1
        val events = mutableListOf<String>()
        fun await(future: CompletableFuture<Boolean>, generation: Int = this.generation) {
            CaptureConsentWait.await(future, 25_000, { queue.add(it) }, { _, task -> timers.add(task) },
                { this.generation == generation }, { it == true },
                { events.add("attached") }, { events.add("failed") }, { events.add("timeout") })
        }
        fun runQueue() { while (queue.isNotEmpty()) queue.removeFirst()() }
        fun timeout() { timers.removeFirst()() }
    }
    @Test fun consentWaitsForCleanupAndContinuesOnce() {
        val owner = Owner(); val cleanup = CompletableFuture<Boolean>()
        owner.await(cleanup); assertEquals(emptyList<String>(), owner.events)
        cleanup.complete(true); owner.runQueue(); owner.timeout()
        assertEquals(listOf("attached"), owner.events)
    }
    @Test fun denialStopOrNewerConsentFencesDelayedCompletion() {
        val owner = Owner(); val first = CompletableFuture<Boolean>(); val second = CompletableFuture<Boolean>()
        owner.await(first); owner.generation++; owner.await(second)
        first.complete(true); owner.runQueue(); assertEquals(emptyList<String>(), owner.events)
        second.complete(true); owner.runQueue(); assertEquals(listOf("attached"), owner.events)
        owner.generation++; owner.timeout(); owner.timeout()
        assertEquals(listOf("attached"), owner.events)
    }
    @Test fun failureAndTimeoutDoNotAttachEvenIfCleanupLaterCompletes() {
        val failed = Owner(); val bad = CompletableFuture<Boolean>()
        failed.await(bad); bad.completeExceptionally(IllegalStateException("cleanup")); failed.runQueue()
        assertEquals(listOf("failed"), failed.events)
        val owner = Owner(); val cleanup = CompletableFuture<Boolean>()
        owner.await(cleanup); owner.timeout(); cleanup.complete(true); owner.runQueue()
        assertEquals(listOf("timeout"), owner.events)
    }
    @Test fun completionQueuedBeforeDeadlineCannotBeMistakenForTimeout() {
        val owner = Owner(); val cleanup = CompletableFuture<Boolean>()
        owner.await(cleanup); cleanup.complete(true); owner.timeout(); owner.runQueue()
        assertEquals(listOf("attached"), owner.events)
    }
    @Test fun unsuccessfulCleanupIsFailureNotSuccess() {
        val owner = Owner(); val cleanup = CompletableFuture<Boolean>()
        owner.await(cleanup); cleanup.complete(false); owner.runQueue()
        assertEquals(listOf("failed"), owner.events)
    }
}
