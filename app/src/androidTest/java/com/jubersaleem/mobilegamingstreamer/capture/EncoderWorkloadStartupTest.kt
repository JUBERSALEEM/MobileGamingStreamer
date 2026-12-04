package com.jubersaleem.mobilegamingstreamer.capture

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.view.Surface
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Real hardware codec allocation/start/retirement only. No frames or network: NOT a 60FPS soak.
 * Unsupported configurations are explicitly skipped, not relabelled successful.
 */
@RunWith(AndroidJUnit4::class)
class EncoderWorkloadStartupTest {
    @Test fun landscape1440p60RepeatedStartStop() = exercise(listOf(2560 to 1440))
    @Test fun portrait1440p60RepeatedStartStop() = exercise(listOf(1440 to 2560))
    @Test fun landscapeAndPortrait1440p60ConcurrentAllocation() = exercise(listOf(2560 to 1440, 1440 to 2560))

    private fun exercise(dimensions: List<Pair<Int, Int>>) {
        val requests = dimensions.mapIndexed { index, size ->
            EncoderWorkloadAdmission.Request("slot$index", size.first, size.second, 60, 12_000_000)
        }
        val admission = EncoderWorkloadReader.evaluate(requests, null)
        assumeTrue(admission.reason, admission.admitted)
        repeat(3) {
            val codecs = ArrayList<MediaCodec>()
            val surfaces = ArrayList<Surface>()
            val started = HashSet<MediaCodec>()
            var failure: Throwable? = null
            try {
                for (request in requests) {
                    val codec = MediaCodec.createByCodecName(admission.assignments.getValue(request.id))
                    codecs.add(codec)
                    val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, request.width, request.height).apply {
                        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                        setInteger(MediaFormat.KEY_FRAME_RATE, request.fps)
                        setInteger(MediaFormat.KEY_BIT_RATE, request.bitrateBps)
                        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
                    }
                    codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    surfaces.add(codec.createInputSurface())
                    codec.start(); started.add(codec)
                }
                assertTrue("Every assigned codec must start concurrently", started.size == requests.size)
            } catch (error: Throwable) { failure = error; throw error }
            finally {
                val cleanup = CleanupSteps()
                codecs.asReversed().forEach { codec ->
                    if (codec in started) cleanup.attempt { codec.stop() }
                    cleanup.attempt { codec.release() }
                }
                surfaces.asReversed().forEach { surface -> cleanup.attempt { surface.release() } }
                try { cleanup.finish() } catch (error: Throwable) {
                    if (failure == null) throw error else failure.addSuppressed(error)
                }
            }
        }
    }
}
