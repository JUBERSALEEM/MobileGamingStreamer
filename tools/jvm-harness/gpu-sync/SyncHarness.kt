package com.jubersaleem.mobilegamingstreamer.capture
import android.opengl.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

private fun waitFor(latch: CountDownLatch) { check(latch.await(3, TimeUnit.SECONDS)) }
fun main() {
    fun surface(fail: CountDownLatch) = IsolatedEncoderSurface(EGLDisplay(), EGLConfig(), EGLContext(), EGLSurface(),
        640, 360, {}, { fail.countDown() }, slotCount=1)
    // An expired submission takes exactly the existing producer fence, and
    // never creates a consumer fence, server wait, or consumer flush.
    FakeGl.reset(); val failure1 = CountDownLatch(1); val stale = surface(failure1)
    check(stale.submit(1, System.nanoTime() - 1_000_000_000L) { true })
    waitFor(FakeGl.waited); stale.retireProducer(); stale.awaitCompletion()
    check(FakeGl.creates.get() == 1 && FakeGl.serverWaits.get() == 0 && FakeGl.flushes.get() == 1)
    check(FakeGl.swaps.get() == 0 && FakeGl.destroyed.get() == 1)
    check(failure1.count == 1L)
    // Fresh frames still enqueue the producer GPU wait, wait for a consumer
    // completion fence, and only then swap.
    FakeGl.reset(); val failure2 = CountDownLatch(1); val fresh = surface(failure2)
    check(fresh.submit(2) { true }); waitFor(FakeGl.swapped)
    fresh.retireProducer(); fresh.awaitCompletion()
    check(FakeGl.creates.get() == 2 && FakeGl.serverWaits.get() == 1 && FakeGl.flushes.get() == 2)
    check(FakeGl.destroyed.get() == 2 && failure2.count == 1L)
    // A failed completion cannot swap or reacquire its only slot; cleanup waits
    // for the retained producer fence and then releases the worker.
    FakeGl.reset(); val failure3 = CountDownLatch(1); val failed = surface(failure3)
    FakeGl.failClient.set(1); check(failed.submit(3) { true }); waitFor(failure3)
    check(!failed.submit(4) { true }); check(FakeGl.swaps.get() == 0)
    failed.retireProducer(); failed.awaitCompletion()
    check(FakeGl.destroyed.get() == 2)
    // Failed producer fence creation drains unpublished writes on the producer
    // before returning the lease; no texture is sampled or swapped.
    FakeGl.reset(); val failure4 = CountDownLatch(1); val noFence = surface(failure4)
    val finishBefore = FakeGl.finishes.get(); FakeGl.failCreate.set(1)
    try { noFence.submit(5) { true }; error("expected failed fence") } catch (_: IllegalStateException) {}
    check(FakeGl.finishes.get() == finishBefore + 1 && noFence.mailbox.owned() == 0)
    check(FakeGl.swaps.get() == 0)
    noFence.retireProducer(); noFence.awaitCompletion()
    // A draw that declines publication may still have submitted GPU work.
    FakeGl.reset(); val failure5 = CountDownLatch(1); val declined = surface(failure5)
    val beforeDecline = FakeGl.finishes.get()
    check(!declined.submit(6) { false })
    check(FakeGl.finishes.get() == beforeDecline + 1 && declined.mailbox.owned() == 0)
    declined.retireProducer(); declined.awaitCompletion()
    // A lost/failed EGL server wait cannot cause presentation and the
    // producer fence is destroyed only once after successful drain.
    FakeGl.reset(); val serverFailure = CountDownLatch(1); val lost = surface(serverFailure)
    FakeGl.failServer.set(1); check(lost.submit(11) { true }); waitFor(serverFailure)
    check(FakeGl.swaps.get() == 0); lost.retireProducer(); lost.awaitCompletion()
    check(FakeGl.successfulDestroys.values.all { it.get() == 1 })
    check(FakeGl.deletedTextures.get() == 1)
    // Startup rejects a lost/failed context and waits for worker cleanup.
    FakeGl.reset(); FakeGl.failMakeCurrent.set(1)
    val contextFailure = CountDownLatch(1)
    var refused = false
    try { surface(contextFailure) } catch (_: IllegalStateException) { refused = true }
    check(refused); waitFor(contextFailure)
    check(FakeGl.deletedContexts.get() == 1 && FakeGl.swaps.get() == 0)
    // Interrupt the worker immediately before its producer retirement barrier.
    // It must still wait and perform the cleanup instead of exiting successfully.
    FakeGl.reset(); val interruptedFailure = CountDownLatch(1)
    val interrupted = IsolatedEncoderSurface(EGLDisplay(), EGLConfig(), EGLContext(), EGLSurface(), 640, 360,
        {}, { Thread.currentThread().interrupt(); interruptedFailure.countDown() }, slotCount=1)
    FakeGl.failClient.set(1); check(interrupted.submit(7) { true }); waitFor(interruptedFailure)
    interrupted.retireProducer(); interrupted.awaitCompletion()
    check(FakeGl.deletedTextures.get() == 1 && FakeGl.deletedContexts.get() == 1)
    // Permanent producer-fence failure must quarantine before any shared
    // texture/context deletion, even after producer retirement.
    FakeGl.reset(); val permanentFailure = CountDownLatch(2)
    val firstPermanent = CountDownLatch(1)
    val permanent = IsolatedEncoderSurface(EGLDisplay(), EGLConfig(), EGLContext(), EGLSurface(), 640, 360,
        {}, { permanentFailure.countDown(); firstPermanent.countDown() }, slotCount=1)
    FakeGl.failClient.set(2); check(permanent.submit(8, System.nanoTime() - 1_000_000_000L) { true })
    // First failure closes the mailbox; retirement lets cleanup attempt its wait.
    waitFor(firstPermanent)
    permanent.retireProducer(); waitFor(permanentFailure)
    check(FakeGl.deletedTextures.get() == 0 && FakeGl.deletedContexts.get() == 0)
    check(!permanent.submit(9) { true })
    // Failed fence destruction likewise cannot count as native cleanup.
    FakeGl.reset(); val destroyFailure = CountDownLatch(2)
    val firstDestroy = CountDownLatch(1)
    val undestroyed = IsolatedEncoderSurface(EGLDisplay(), EGLConfig(), EGLContext(), EGLSurface(), 640, 360,
        {}, { destroyFailure.countDown(); firstDestroy.countDown() }, slotCount=1)
    FakeGl.failDestroy.set(1); check(undestroyed.submit(10) { true })
    waitFor(firstDestroy)
    undestroyed.retireProducer(); waitFor(destroyFailure)
    check(FakeGl.deletedTextures.get() == 0 && FakeGl.deletedContexts.get() == 0)
    println("10 presenter integration scenarios passed with fake EGL/GL; not Android or GPU verification")
}
