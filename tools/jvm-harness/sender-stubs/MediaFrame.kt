package com.pedro.common.frame
import java.nio.ByteBuffer
class MediaFrame(val data: ByteBuffer, val info: Info, val type: Type) {
    data class Info(val timestamp: Long)
    enum class Type { VIDEO, AUDIO }
}
