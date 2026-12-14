package com.pedro.common
enum class AudioCodec { G711, AAC, HE_AAC, OPUS }
enum class VideoCodec { H264, H265, AV1, VP8, VP9 }
interface ConnectChecker { fun onConnectionFailed(reason: String) }
fun onMainThread(block: () -> Unit) = block()
fun Throwable.validMessage(): String = message ?: "error"
