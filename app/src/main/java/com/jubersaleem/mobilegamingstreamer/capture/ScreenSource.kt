package com.jubersaleem.mobilegamingstreamer.capture

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.projection.MediaProjection
import com.jubersaleem.mobilegamingstreamer.scene.SceneSource
import com.pedro.encoder.input.sources.video.VideoSource

/** Capture-only adapter: no overlays, no static MediaProjectionHandler singleton.
 * Uses the resize-aware GL source so portrait output crops pixels, not Android's
 * already-letterboxed projection. Projection ownership stays with the service.
 */
class ScreenSource(context: Context, projection: MediaProjection,
    profile: com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile =
        com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile(
            scaling = com.jubersaleem.mobilegamingstreamer.destinations.ScalingMode.FILL)
) : VideoSource() {
    private val capture = SceneSource(context, projection, captureProfile = profile)
    override fun create(width: Int, height: Int, fps: Int, rotation: Int): Boolean =
        capture.init(width, height, fps, rotation)
    override fun start(surfaceTexture: SurfaceTexture) {
        this.surfaceTexture = surfaceTexture
        capture.start(surfaceTexture)
    }
    fun onDisplaySizeChanged(width: Int, height: Int) = capture.onDisplaySizeChanged(width, height)
    override fun stop() = capture.stop()
    override fun release() = capture.release()
    override fun isRunning(): Boolean = capture.isRunning()
    override fun getOrientationConfig() = capture.getOrientationConfig()
}
