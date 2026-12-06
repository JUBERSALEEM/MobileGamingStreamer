package com.pedro.encoder.input.audio
abstract class CustomAudioEffect { abstract fun process(pcmBuffer: ByteArray): ByteArray }
