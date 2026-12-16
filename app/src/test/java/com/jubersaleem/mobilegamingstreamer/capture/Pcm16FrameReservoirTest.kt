package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Pcm16FrameReservoirTest {
    private fun ramp(frames: Int, channels: Int, start: Int = 0): ByteArray =
        ByteArray(frames * channels * 2).also { out ->
            repeat(frames) { f -> repeat(channels) { c ->
                val value = (start + f) * 2 + c
                val i = (f * channels + c) * 2
                out[i] = value.toByte(); out[i+1] = (value shr 8).toByte()
            } }
        }

    @Test fun unequalPacketBoundariesDoNotInsertSilenceOrLoseTails() {
        for (channels in 1..2) {
            val fifo = Pcm16FrameReservoir(channels, 1000)
            fifo.append(ramp(173, channels))
            fifo.append(ramp(307, channels, 173))
            fifo.append(ramp(480, channels, 480))
            assertArrayEquals(ramp(441, channels), fifo.take(441))
            assertArrayEquals(ramp(441, channels, 441), fifo.take(441))
            assertArrayEquals(ramp(78, channels, 882), fifo.take(78))
            assertEquals(0L, fifo.droppedFrames)
        }
    }

    @Test fun missingMicCannotTruncateOrRepeatGame() {
        val mic = Pcm16FrameReservoir(2, 960)
        val game = Pcm16FrameReservoir(2, 960)
        game.append(ramp(960, 2))
        assertArrayEquals(ramp(480, 2), Pcm16AudioMixer.mix(mic.take(480), game.take(480)))
        assertArrayEquals(ramp(480, 2, 480), Pcm16AudioMixer.mix(mic.take(480), game.take(480)))
        assertTrue(game.take(480).all { it == 0.toByte() })
    }

    @Test fun overflowDropsOnlyWholeStereoFramesAndRestartIsEmpty() {
        repeat(120) {
            val fifo = Pcm16FrameReservoir(2, 4)
            fifo.append(ramp(3, 2)); fifo.append(ramp(3, 2, 3))
            assertArrayEquals(ramp(4, 2, 2), fifo.take(4))
            assertEquals(2L, fifo.droppedFrames)
            fifo.append(ramp(9, 2))
            assertArrayEquals(ramp(4, 2, 5), fifo.take(4))
            fifo.clear()
            assertTrue(fifo.take(4).all { b -> b == 0.toByte() })
        }
    }

    @Test fun reusableScratchMatchesBoundedReferenceAcrossWrapOverflowAndSilence() {
        for (channels in 1..2) {
            val rng = java.util.Random(20261204L + channels)
            val frameBytes = channels * 2
            val capacity = 19
            val fifo = Pcm16FrameReservoir(channels, capacity)
            val expected = java.util.ArrayDeque<ByteArray>()
            var dropped = 0L
            repeat(2500) {
                if (rng.nextInt(4) != 0) {
                    val frames = rng.nextInt(35)
                    val input = ByteArray(frames * frameBytes).also(rng::nextBytes)
                    fifo.append(input)
                    repeat(frames) { frame ->
                        expected.addLast(input.copyOfRange(frame * frameBytes, (frame + 1) * frameBytes))
                        if (expected.size > capacity) { expected.removeFirst(); dropped++ }
                    }
                } else {
                    val frames = 1 + rng.nextInt(25)
                    val output = ByteArray(frames * frameBytes) { 0x7f }
                    val reference = ByteArray(output.size)
                    repeat(frames) { frame -> if (expected.isNotEmpty()) {
                        val data = expected.removeFirst()
                        System.arraycopy(data, 0, reference, frame * frameBytes, frameBytes)
                    } }
                    fifo.takeInto(frames, output)
                    assertArrayEquals(reference, output)
                }
                assertEquals(dropped, fifo.droppedFrames)
            }
            fifo.clear()
            val reused = ByteArray(16 * frameBytes) { 42 }
            fifo.takeInto(16, reused)
            assertTrue(reused.all { it == 0.toByte() })
        }
    }

    @Test fun contiguousFullRunsTakeFastPathAndStayByteExact() {
        for (channels in 1..2) {
            val frameBytes = channels * 2
            val fifo = Pcm16FrameReservoir(channels, 20)
            // Fill capacity to exactly the fast-path condition.
            for (i in 0 until 10) fifo.append(ramp(2, channels, i * 2))
            val output = ByteArray(20 * frameBytes) { 0x99.toByte() }
            fifo.takeInto(20, output) // head=0, count=20fb, head+20fb <= 20fb -> single copy, no fill
            assertArrayEquals(ramp(20, channels), output)
            assertEquals(0L, fifo.droppedFrames)
            // Second full pass — nothing buffered, silence everywhere.
            val output2 = ByteArray(20 * frameBytes) { 0x11.toByte() }
            fifo.takeInto(20, output2)
            assertTrue(output2.all { it == 0.toByte() })
        }
    }

    @Test fun timestampsTrackExactSampleDurationForBothRatesOverLongRun() {
        for (rate in listOf(44100, 48000)) {
            val clock = PcmSampleClock(rate, 9_000_000_000L)
            repeat(12000) { tick -> assertEquals(9_000_000_000L + tick * 10000L, clock.next(rate/100)) }
            clock.skip((rate/100)*15L)
            assertEquals(9_000_000_000L + 12015*10000L, clock.next(rate/100))
        }
    }
}
