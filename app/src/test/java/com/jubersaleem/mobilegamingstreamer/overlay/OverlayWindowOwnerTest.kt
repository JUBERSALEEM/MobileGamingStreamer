package com.jubersaleem.mobilegamingstreamer.overlay

import org.junit.Assert.*
import org.junit.Test

class OverlayWindowOwnerTest {
    private class BadToken : RuntimeException()
    private class Rig {
        var permission = true
        var disabled = 0
        var attached = 0
        var removed = 0
        val owner = OverlayWindowOwner<Any>({ permission },
            { it is BadToken || it is SecurityException || it is IllegalArgumentException }, { disabled++ })
        val view = Any()
        fun attach() = owner.attach(view) { attached++ }
        fun remove() = owner.detach(view) { removed++ }
    }
    @Test fun grantedAttachmentAndRepeatedCreateRemoveAreIdempotent() {
        val r = Rig()
        repeat(4) { assertTrue(r.attach()) }; assertEquals(1, r.attached)
        repeat(4) { r.remove() }; assertEquals(1, r.removed)
        assertTrue(r.attach()); assertEquals(2, r.attached)
    }
    @Test fun deniedPermissionNeverInvokesWindowManager() {
        val r = Rig(); r.permission = false
        assertFalse(r.attach()); assertEquals(0, r.attached); assertEquals(1, r.disabled)
        assertFalse(r.attach()); assertEquals(1, r.disabled)
    }
    @Test fun revocationDoesNotRunQueuedUpdatesOrRecreation() {
        val r = Rig(); r.attach(); r.permission = false
        var updated = false
        assertFalse(r.owner.update(r.view) { updated = true })
        assertFalse(updated); assertFalse(r.attach()); assertEquals(1, r.disabled)
        r.remove(); assertEquals(1, r.removed)
    }
    @Test fun permissionRaceBadTokenIsContained() {
        val r = Rig()
        assertFalse(r.owner.attach(r.view) { throw BadToken() })
        assertEquals(1, r.disabled); assertFalse(r.attach())
    }
    @Test fun permissionRaceSecurityExceptionIsContained() {
        val r = Rig()
        assertFalse(r.owner.attach(r.view) { throw SecurityException() })
        assertEquals(1, r.disabled)
    }
    @Test fun shutdownInvalidatesAllPendingRefreshesButStillAllowsDetach() {
        val r = Rig(); r.attach(); r.owner.close()
        repeat(40) { assertFalse(r.attach()); assertFalse(r.owner.update(r.view) { fail("stale refresh") }) }
        r.remove(); assertEquals(1, r.removed); assertEquals(1, r.attached)
    }
    @Test fun rapidRefreshHasAtMostOneAttachedWindow() {
        val r = Rig()
        repeat(100) { r.remove(); r.attach(); r.attach() }
        assertEquals(100, r.attached); assertEquals(99, r.removed)
    }
    @Test fun unrelatedProgrammingErrorsAreNotHidden() {
        val r = Rig()
        try { r.owner.attach(r.view) { throw IllegalStateException("bug") }; fail("must throw") }
        catch (_: IllegalStateException) { }
        assertEquals(0, r.disabled)
    }
}
