package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.capture.VideoBacklogPolicy.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Bounded transport backlog for one destination. A stalled destination must
 * never accumulate an unbounded queue or flush stale video in a burst.
 */
class VideoBacklogPolicyTest {

    private val fps = 60
    private val high = VideoBacklogPolicy.highWaterFor(fps)
    private val low = VideoBacklogPolicy.lowWaterFor(fps)

    private fun policy() = VideoBacklogPolicy.forOutput(fps)

    @Test
    fun aHealthyQueueSendsEveryFrame() {
        val p = policy()
        repeat(1_000) { assertEquals(Action.SEND, p.onVideoFrame(queuedItems = 2, isKeyframe = false)) }
        assertFalse(p.dropping)
        assertEquals(0L, p.droppedFrames)
    }

    @Test
    fun reachingTheHighWaterMarkWithdrawsVideoAndRequestsOneKeyframe() {
        val p = policy()
        assertEquals(Action.DROP_AND_REQUEST_KEYFRAME, p.onVideoFrame(high, isKeyframe = false))
        assertEquals(Action.DROP, p.onVideoFrame(high, isKeyframe = false))
        assertEquals(Action.DROP, p.onVideoFrame(high + 50, isKeyframe = false))
        assertTrue(p.dropping)
    }

    @Test
    fun aKeyframeWhileStillCongestedIsWithheld() {
        val p = policy()
        p.onVideoFrame(high, isKeyframe = false)
        assertEquals(Action.DROP, p.onVideoFrame(high, isKeyframe = true))
    }

    @Test
    fun resumesOnlyAtAKeyframeOnceTheQueueHasDrainedToLowWater() {
        val p = policy()
        p.onVideoFrame(high, isKeyframe = false)
        assertEquals(Action.DROP, p.onVideoFrame(low, isKeyframe = false))
        assertEquals(Action.SEND, p.onVideoFrame(low, isKeyframe = true))
        assertFalse(p.dropping)
        assertEquals(Action.SEND, p.onVideoFrame(0, isKeyframe = false))
    }

    @Test
    fun aKeyframeBetweenTheMarksDoesNotResume() {
        // Hysteresis: between the marks the policy stays closed, so it cannot flap.
        val p = policy()
        p.onVideoFrame(high, isKeyframe = false)
        val between = (low + high) / 2
        assertEquals(Action.DROP, p.onVideoFrame(between, isKeyframe = true))
        assertTrue(p.dropping)
    }

    @Test
    fun droppedFramesAreCounted() {
        val p = policy()
        p.onVideoFrame(high, isKeyframe = false)
        p.onVideoFrame(high, isKeyframe = false)
        p.onVideoFrame(high, isKeyframe = false)
        assertEquals(3L, p.droppedFrames)
    }

    @Test
    fun theWatermarksLeaveHeadroomForAudio() {
        assertTrue(low < high)
        // Half a second of media: video frames plus audio packets arrive at
        // fps + 47 items per second, so the high-water mark is half of that.
        // A stall can bank at most ~0.5 s of burst — never the full second
        // the old watermark allowed, which the destination rejects as
        // "your encoder is sending data faster than realtime" on recovery.
        assertEquals(54, high)
        assertEquals(13, low)
        assertTrue(VideoBacklogPolicy.queueCapacityFor(fps) > high)
        assertEquals(108, VideoBacklogPolicy.queueCapacityFor(fps))
    }

    /**
     * A 4-second stall followed by a fast socket. The queue model holds video
     * and audio (47 packets/s). The library queue tail-drops at capacity, so
     * the queue must never exceed capacity, and it must drain after recovery.
     */
    @Test
    fun aLongStallCannotGrowTheQueuePastItsCapacity() {
        val p = policy()
        val capacity = VideoBacklogPolicy.queueCapacityFor(fps)
        var queue = 0
        var maxQueue = 0
        var videoSentDuringStall = 0
        val stepMs = 1
        val frameEveryMs = 1000.0 / fps
        val audioEveryMs = 1000.0 / VideoBacklogPolicy.AUDIO_PACKETS_PER_SECOND
        var nextVideo = 0.0
        var nextAudio = 0.0
        for (ms in 0 until 10_000) {
            val stalled = ms in 1_000 until 5_000
            if (ms >= nextAudio) {
                if (queue < capacity) queue++
                nextAudio += audioEveryMs
            }
            if (ms >= nextVideo) {
                // A keyframe every 2 seconds, like the encoder's I-frame interval.
                val isKey = (ms % 2000) < 17
                if (p.onVideoFrame(queue, isKey) == Action.SEND) {
                    if (queue < capacity) queue++
                    if (stalled) videoSentDuringStall++
                }
                nextVideo += frameEveryMs
            }
            // A stalled socket writes nothing; a healthy one writes about 2000 items/s.
            if (!stalled) queue = maxOf(0, queue - 2 * stepMs)
            maxQueue = maxOf(maxQueue, queue)
        }
        assertTrue("queue reached $maxQueue, capacity $capacity", maxQueue <= capacity)
        assertTrue("video was withheld during the stall", p.droppedFrames > 0L)
        assertTrue("video sent during stall: $videoSentDuringStall", videoSentDuringStall <= high)
        assertTrue("queue drained after recovery, left $queue", queue <= 2)
    }
}
