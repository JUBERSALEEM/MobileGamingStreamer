package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Single capture owner (Directive Priority 3).
 *
 * The gate is pure, so its rules run on the JVM. The services that use it
 * are Android code, so their acquire/release points are pinned against source.
 */
class CaptureOwnershipTest {

    private fun src(path: String): String {
        val candidates = listOf(
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$path"),
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/$path")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("missing source: $path")
        return file.readText()
    }

    // ---- the gate's rules ------------------------------------------------

    @Test
    fun aSecondOwnerIsRefusedWhileTheFirstHoldsTheCapture() {
        val gate = CaptureOwnerGate()
        assertTrue(gate.acquire(CaptureOwner.BROADCAST) != null)
        assertNull("the diagnostic test must not run beside a broadcast",
            gate.acquire(CaptureOwner.DIAGNOSTIC))
        assertNull("a second broadcast must not start beside the first",
            gate.acquire(CaptureOwner.BROADCAST))
        assertEquals(CaptureOwner.BROADCAST, gate.holder())
    }

    @Test
    fun theOwnerReleasesWithItsOwnTicketAndTheCaptureIsFreeAgain() {
        val gate = CaptureOwnerGate()
        val ticket = gate.acquire(CaptureOwner.BROADCAST)!!
        assertTrue(gate.release(ticket))
        assertNull(gate.holder())
        assertTrue("a freed capture can be claimed again", gate.acquire(CaptureOwner.DIAGNOSTIC) != null)
    }

    @Test
    fun aStaleTicketCannotFreeANewerOwnersCapture() {
        val gate = CaptureOwnerGate()
        val old = gate.acquire(CaptureOwner.BROADCAST)!!
        assertTrue(gate.release(old))
        val fresh = gate.acquire(CaptureOwner.BROADCAST)!!
        assertNotEquals(old, fresh)
        assertFalse("a release with the old ticket must not free the new session", gate.release(old))
        assertEquals(CaptureOwner.BROADCAST, gate.holder())
        assertTrue(gate.release(fresh))
    }

    @Test
    fun releasingAFreeCaptureDoesNothing() {
        val gate = CaptureOwnerGate()
        assertFalse(gate.release(1L))
        assertNull(gate.holder())
    }

    @Test
    fun aRepeatedReleaseIsHarmlessAfterTheFirst() {
        val gate = CaptureOwnerGate()
        val ticket = gate.acquire(CaptureOwner.DIAGNOSTIC)!!
        assertTrue(gate.release(ticket))
        assertFalse("a second release of the same ticket must not free anything", gate.release(ticket))
        assertNull(gate.holder())
    }

    @Test
    fun underContentionExactlyOneOwnerWins() {
        // Simultaneous start requests must not create two owners.
        repeat(50) {
            val gate = CaptureOwnerGate()
            val threads = 16
            val pool = Executors.newFixedThreadPool(threads)
            val start = CountDownLatch(1)
            val winners = AtomicInteger(0)
            val done = CountDownLatch(threads)
            repeat(threads) { i ->
                pool.execute {
                    start.await()
                    val owner = if (i % 2 == 0) CaptureOwner.BROADCAST else CaptureOwner.DIAGNOSTIC
                    if (gate.acquire(owner) != null) winners.incrementAndGet()
                    done.countDown()
                }
            }
            start.countDown()
            assertTrue(done.await(10, TimeUnit.SECONDS))
            pool.shutdownNow()
            assertEquals("exactly one simultaneous claim may win", 1, winners.get())
        }
    }

    // ---- the services use the gate at the right points --------------------

    @Test
    fun theBroadcastClaimsTheCaptureBeforeAnyCaptureIsCreated() {
        val service = src("capture/RtmpBroadcastService.kt")
        // Scoped to startBroadcast: the same calls also appear in fallback and
        // reauthorization functions, which have their own claim rules.
        val start = functionBody(service, "private fun startBroadcast(intent: Intent) {")
        val claim = start.indexOf("CaptureOwnership.gate.acquire(CaptureOwner.BROADCAST)")
        assertTrue("the broadcast must claim the capture", claim >= 0)
        val dual = start.indexOf("if (startDualIfPlanned(dualPlan")
        assertTrue("the dual path must follow the claim", dual > claim)
        val shared = start.indexOf("buildVideoSource(")
        assertTrue("the shared path must follow the claim", shared > claim)
    }

    @Test
    fun aDuplicateStartIsRefusedBeforeAnySessionStateIsTouched() {
        val service = src("capture/RtmpBroadcastService.kt")
        val start = functionBody(service, "private fun startBroadcast(intent: Intent) {")
        val probe = start.indexOf("CaptureOwnership.gate.holder()")
        val session = start.indexOf("callbackRouter.beginSession()")
        assertTrue("the holder check must run first", probe >= 0 && probe < session)
        val broadcastBranch = start.substring(
            start.indexOf("CaptureOwner.BROADCAST ->", probe),
            start.indexOf("CaptureOwner.DIAGNOSTIC ->", probe)
        )
        assertFalse(
            "a duplicate START must never stop the live session it collides with",
            broadcastBranch.contains("stopBroadcast(")
        )
    }

    @Test
    fun theBroadcastReleasesTheCaptureOnEverySessionEnd() {
        val service = src("capture/RtmpBroadcastService.kt")
        val stop = functionBody(service, "private fun stopBroadcast(")
        val destroy = functionBody(service, "override fun onDestroy()")
        assertTrue("stopBroadcast must release the broadcast claim", stop.contains("releaseCaptureOwnership()"))
        assertTrue("onDestroy must release the broadcast claim", destroy.contains("releaseCaptureOwnership()"))
        // A terminal disconnect ends the session too (it calls stopSelf), so the
        // claim is released directly before that terminal state is published.
        val terminal = service.indexOf("val terminalMessage = BroadcastStatusMessages.DISCONNECTED")
        assertTrue("the terminal disconnect path must exist", terminal >= 0)
        val releaseAt = service.lastIndexOf("releaseCaptureOwnership()", terminal)
        assertTrue(
            "a terminal disconnect must release the broadcast claim before it publishes",
            releaseAt >= 0 && terminal - releaseAt < 400
        )
    }

    @Test
    fun aRevokedProjectionKeepsTheClaimForReauthorization() {
        // The broadcast is retained while it awaits reauthorization, so the
        // claim must not be released by releaseProjection().
        val service = src("capture/RtmpBroadcastService.kt")
        val releaseProjection = functionBody(service, "private fun releaseProjection() {")
        assertFalse(
            "releasing the projection must not free the broadcast claim",
            releaseProjection.contains("releaseCaptureOwnership")
        )
    }

    @Test
    fun theDiagnosticClaimsBeforeItsVirtualDisplayAndReleasesWithItsResources() {
        val service = src("capture/ScreenCaptureService.kt")
        val start = functionBody(service, "private fun startCapture(")
        val claim = start.indexOf("CaptureOwnership.gate.acquire(CaptureOwner.DIAGNOSTIC)")
        val display = start.indexOf("createVirtualDisplay(")
        assertTrue("the diagnostic must claim the capture", claim >= 0)
        assertTrue("the claim must come before the VirtualDisplay", claim < display)
        val release = functionBody(service, "private fun releaseCaptureResources() {")
        assertTrue(
            "releasing the diagnostic's resources must free its claim",
            release.contains("CaptureOwnership.gate.release(")
        )
    }

    /** The text of one function body, from its declaration to the next declaration. */
    private fun functionBody(source: String, signature: String): String {
        val start = source.indexOf(signature)
        assertTrue("missing function: $signature", start >= 0)
        val nextPrivate = source.indexOf("\n    private fun ", start + signature.length)
        val nextOverride = source.indexOf("\n    override fun ", start + signature.length)
        val nextPublic = source.indexOf("\n    fun ", start + signature.length)
        val candidates = listOf(nextPrivate, nextOverride, nextPublic).filter { it > 0 }
        val end = if (candidates.isEmpty()) source.length else candidates.min()
        return source.substring(start, end)
    }
}
