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
    fun softBacklogShedsFramesWithoutForcingAKeyframeOrHardFreeze() {
        val p = policy()
        val soft = (high * 3) / 4
        val results = (1..12).map { p.onVideoFrame(soft, isKeyframe = false) }
        assertEquals(3, results.count { it == Action.DROP })
        assertFalse(p.dropping)
        assertEquals(3L, p.droppedFrames)
        // No DROP_AND_REQUEST_KEYFRAME: reference chain remains intact.
        assertFalse(results.contains(Action.DROP_AND_REQUEST_KEYFRAME))
    }

    @Test
    fun softSheddingNeverDropsAKeyframe() {
        val p = policy()
        val soft = (high * 3) / 4
        // Every fourth frame lands on the drop cadence; an IDR must still pass.
        for (i in 1..16) {
            val isKeyframe = i % 4 == 0
            assertEquals("frame $i", Action.SEND, p.onVideoFrame(soft, isKeyframe = isKeyframe))
        }
        assertEquals(0L, p.droppedFrames)
    }

    @Test
    fun softSheddingRecoversImmediatelyWhenQueueDrains() {
        val p = policy()
        val soft = (high * 3) / 4
        assertEquals(Action.SEND, p.onVideoFrame(soft, isKeyframe = false))
        assertEquals(Action.SEND, p.onVideoFrame(soft, isKeyframe = false))
        assertEquals(Action.SEND, p.onVideoFrame(soft, isKeyframe = false))
        assertEquals(Action.DROP, p.onVideoFrame(soft, isKeyframe = false))
        assertEquals(Action.SEND, p.onVideoFrame(soft - 1, isKeyframe = false))
    }

    @Test
    fun theWatermarksLeaveHeadroomForAudio() {
        assertTrue(low < high)
        assertTrue(high > fps)
        // Queue capacity is two seconds of media, larger than the high-water mark.
        assertTrue(VideoBacklogPolicy.queueCapacityFor(fps) > high)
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
