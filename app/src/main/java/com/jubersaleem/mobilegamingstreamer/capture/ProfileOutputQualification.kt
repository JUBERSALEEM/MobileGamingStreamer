package com.jubersaleem.mobilegamingstreamer.capture

/** Checks local output consistency only. Neither bitrate readback nor receiver
 * delivery is implied, and VBR content can make the result inconclusive. */
internal object ProfileOutputQualification {
    private fun belongsToTransaction(nowMs: Long, startedAtMs: Long, targetBps: Int, expectedGeneration: Long,
        effect: BitrateOutputEffect.Evidence?): Boolean {
        if (targetBps <= 0 || effect == null || effect.targetBps != targetBps ||
            effect.submittedAtMs < startedAtMs || expectedGeneration <= 0 ||
            effect.encoderGeneration != expectedGeneration) return false
        val end = effect.endMs ?: return false
        return end >= effect.submittedAtMs && nowMs >= end && nowMs - end <= 5_000L
    }

    fun isContradicted(nowMs: Long, startedAtMs: Long, targetBps: Int, expectedGeneration: Long,
        effect: BitrateOutputEffect.Evidence?): Boolean =
        belongsToTransaction(nowMs, startedAtMs, targetBps, expectedGeneration, effect) &&
            effect?.state == BitrateOutputEffect.State.OUTPUT_ABOVE_TARGET

    private fun fpsBelongsToTransaction(nowMs: Long, startedAtMs: Long, targetFps: Int, expectedGeneration: Long,
        effect: FpsOutputEffect.Evidence?): Boolean {
        if (targetFps <= 0 || effect == null || effect.targetFps != targetFps ||
            effect.appliedAtMs < startedAtMs || expectedGeneration <= 0 ||
            effect.encoderGeneration != expectedGeneration) return false
        val end = effect.outputAtMs ?: return false
        return end >= effect.appliedAtMs && nowMs >= end && nowMs - end <= 5_000L
    }

    fun fpsConsistent(nowMs: Long, startedAtMs: Long, targetFps: Int, expectedGeneration: Long,
        effect: FpsOutputEffect.Evidence?): Boolean =
        fpsBelongsToTransaction(nowMs, startedAtMs, targetFps, expectedGeneration, effect) &&
            effect?.state == FpsOutputEffect.State.OUTPUT_WITHIN_BAND

    fun fpsContradicted(nowMs: Long, startedAtMs: Long, targetFps: Int, expectedGeneration: Long,
        effect: FpsOutputEffect.Evidence?): Boolean =
        fpsBelongsToTransaction(nowMs, startedAtMs, targetFps, expectedGeneration, effect) &&
            effect?.state == FpsOutputEffect.State.OUTPUT_ABOVE_BAND

    fun isConsistent(nowMs: Long, transactionStartedAtMs: Long, targetBps: Int, expectedGeneration: Long,
        freshCodecWindow: Boolean, codecFormatMatches: Boolean,
        effect: BitrateOutputEffect.Evidence?): Boolean {
        return freshCodecWindow && codecFormatMatches &&
            belongsToTransaction(nowMs, transactionStartedAtMs, targetBps, expectedGeneration, effect) &&
            effect?.state == BitrateOutputEffect.State.OUTPUT_CONSISTENT
    }
}
