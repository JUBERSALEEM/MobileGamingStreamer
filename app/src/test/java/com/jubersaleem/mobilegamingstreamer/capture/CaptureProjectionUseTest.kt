package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger

class CaptureProjectionUseTest {
    @Test fun aFailedDisplayAttemptStillSpendsTheConsentIdentity() {
        val use = CaptureProjectionUse<Any>(); val old = Any(); val fresh = Any()
        assertTrue(use.beginDisplayAttempt(old)) // attempt may throw or return null
        assertFalse(use.beginDisplayAttempt(old))
        assertTrue(use.beginDisplayAttempt(fresh))
        assertFalse(use.beginDisplayAttempt(fresh))
    }
    @Test fun racingAttemptsCannotBothConsumeTheSameConsent() {
        val use = CaptureProjectionUse<Any>(); val token = Any(); val start = CountDownLatch(1)
        val admitted = AtomicInteger()
        val workers = List(12) { Thread { start.await(); if (use.beginDisplayAttempt(token)) admitted.incrementAndGet() } }
        workers.forEach { it.start() }; start.countDown(); workers.forEach { it.join() }
        assertTrue(admitted.get() == 1)
    }
}
