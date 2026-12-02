package com.jubersaleem.mobilegamingstreamer.capture

/** Column-major producer * per-output crop. SurfaceTexture's transform is not optional. */
object CaptureTextureTransform {
    fun compose(out: FloatArray, producer: FloatArray, u: Float, v: Float, w: Float, h: Float) {
        require(out.size == 16 && producer.size == 16 && out !== producer)
        // Crop maps unit UV into the selected source region; producer then maps that
        // logical source into the actual external-texture buffer (flip/rotation/inset).
        for (row in 0..3) {
            out[row] = producer[row] * w
            out[4 + row] = producer[4 + row] * h
            out[8 + row] = producer[8 + row]
            out[12 + row] = producer[row] * u + producer[4 + row] * v + producer[12 + row]
        }
    }
}
