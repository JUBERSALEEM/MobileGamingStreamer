package com.pedro.encoder.video

/**
 * Generation-fenced observer at the actual MediaCodec output and timestamp-rebase
 * boundary inside [VideoEncoder].
 *
 * All callbacks fire synchronously on the encoder output thread immediately
 * before the encoded buffer is forwarded to [GetVideoData.getVideoData].
 */
interface VideoCodecLineageObserver {
  fun onEncoderStarted(encoderGeneration: Long, surfaceMode: Boolean, resetTs: Boolean)
  fun onEncoderStopped(encoderGeneration: Long)
  fun onEncoderReset(previousGeneration: Long, newGeneration: Long)
  fun onCodecFrameEncoded(
    encoderGeneration: Long,
    rawInputPtsUs: Long,
    rebasedOutputPtsUs: Long,
    flags: Int,
    size: Int
  )
  fun onCodecFrameRejected(encoderGeneration: Long, rawInputPtsUs: Long, rebasedOutputPtsUs: Long)
  fun onCodecFrameUnlinked(encoderGeneration: Long, rebasedOutputPtsUs: Long)
}
