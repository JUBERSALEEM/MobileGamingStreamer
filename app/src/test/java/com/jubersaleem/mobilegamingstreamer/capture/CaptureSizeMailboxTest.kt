package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class CaptureSizeMailboxTest {
    private val content = CaptureSizeMailbox.Requester.PROJECTION_CONTENT

    @Test fun displayFallbackCannotOverwritePendingAppContentBounds() {
        val sizes = CaptureSizeMailbox()
        sizes.offer(800, 1200, content)
        sizes.offer(1440, 3120)
        assertEquals(CaptureSizeMailbox.Size(800, 1200, content), sizes.take())
        assertNull(sizes.take())
    }
    @Test fun consumingContentDoesNotRestoreDisplayAuthority() {
        val sizes = CaptureSizeMailbox()
        sizes.offer(800, 1200, content)
        sizes.take()
        sizes.offer(3120, 1440)
        assertNull(sizes.take())
        sizes.offer(1200, 800, content)
        assertEquals(CaptureSizeMailbox.Size(1200, 800, content), sizes.take())
    }
    @Test fun fallbackStillWorksBeforeFirstValidContentCallback() {
        val sizes = CaptureSizeMailbox()
        sizes.offer(360, 640)
        sizes.offer(640, 360)
        assertEquals(CaptureSizeMailbox.Size(640, 360), sizes.take())
        sizes.offer(0, 800, content)
        sizes.offer(800, -1, content)
        sizes.offer(540, 960)
        assertEquals(CaptureSizeMailbox.Size(540, 960), sizes.take())
    }
    @Test fun contentOverridesPendingFallbackAndLatestValidContentWins() {
        val sizes = CaptureSizeMailbox()
        sizes.offer(1440, 3120)
        sizes.offer(800, 1200, content)
        sizes.offer(1200, 800, content)
        sizes.offer(0, 0, content)
        assertEquals(CaptureSizeMailbox.Size(1200, 800, content), sizes.take())
    }
    @Test fun newSessionAndClearDoNotRetainAuthorityOrPendingBounds() {
        val sizes = CaptureSizeMailbox()
        sizes.offer(800, 1200, content)
        sizes.clear()
        assertNull(sizes.take())
        sizes.offer(360, 640)
        assertEquals(CaptureSizeMailbox.Size(360, 640), sizes.take())
        val next = CaptureSizeMailbox()
        next.offer(640, 360)
        assertEquals(CaptureSizeMailbox.Size(640, 360), next.take())
    }
    @Test fun concurrentFallbackFloodCannotDisplaceContentBeforeOrAfterConsumption() {
        val sizes = CaptureSizeMailbox()
        val start = CountDownLatch(1)
        val done = CountDownLatch(1)
        val failure = java.util.concurrent.atomic.AtomicReference<Throwable?>()
        sizes.offer(800, 1200, content)
        val writer = Thread {
            try {
                check(start.await(5, TimeUnit.SECONDS))
                repeat(10_000) { sizes.offer(3120, 1440) }
            } catch (error: Throwable) { failure.set(error) } finally { done.countDown() }
        }
        writer.start()
        start.countDown()
        try {
            repeat(100) {
                sizes.offer(800 + it, 1200, content)
                assertEquals(CaptureSizeMailbox.Size(800 + it, 1200, content), sizes.take())
            }
        } finally {
            assertTrue("Fallback writer did not finish", done.await(5, TimeUnit.SECONDS))
            writer.join()
        }
        assertNull(failure.get())
        assertNull(sizes.take())
    }
}
