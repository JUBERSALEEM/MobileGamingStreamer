package com.arcstream.studio.ui.model

/**
 * What the app can actually *do* right now, as opposed to what it can arrange.
 *
 * The distinction matters because the UI must not offer a control that has nowhere to go. Each flag below is
 * switched on only by the component that does the work, and each one names its evidence — a flag that is `true`
 * because a class exists, rather than because a pipeline runs, is exactly the kind of claim this build removes.
 */
object EngineStatus {

    /**
     * Streaming transport: encode, multiplex and publish.
     *
     * True because the path is real: `VideoEncoder` (MediaCodec H.264, surface input) and `RtmpConnection`
     * (handshake, connect, publish, FLV/AMF0 media) are driven together by `BroadcastPipeline`, which the
     * foreground `BroadcastService` owns. Whether a *particular* device succeeds is still decided per stream by
     * `VideoEncoder.Capabilities` — that is a capability question, not a missing-feature question.
     */
    const val TRANSPORT_READY = true

    /**
     * Real capture of the screen, which is what a scene source reads.
     *
     * True because `ScreenCaptureService` holds a `MediaProjection`, mirrors the display through a `VirtualDisplay`
     * into an `ImageReader`, and publishes downscaled frames the compositor draws. Capture is per-session and
     * consent-based, so "ready" means "can capture when allowed", never "is capturing".
     */
    const val CAPTURE_READY = true

    /**
     * Hardware H.264 encoding.
     *
     * The encoder is selected from the platform's advertised capabilities at start time, not assumed. A device
     * with no encoder that accepts the output size fails with a stated reason instead of streaming nothing.
     */
    const val ENCODER_READY = true

    /** True when any part of the broadcast path exists. Drives the notes on Live. */
    val ANY_READY: Boolean get() = TRANSPORT_READY || CAPTURE_READY
}
