package com.jubersaleem.mobilegamingstreamer.capture

/** Checks local output consistency only. Neither bitrate readback nor receiver
 * delivery is implied, and VBR content can make the result inconclusive. */
internal object ProfileOutputQualification {
    private fun belongsToTransaction(nowMs: Long, startedAtMs: Long, targetBps: Int,
        effect: BitrateOutputEffect.Evidence?): Boolean {
        if (targetBps <= 0 || effect == null || effect.targetBps != targetBps ||
            effect.submittedAtMs < startedAtMs) return false
        val end = effect.endMs ?: return false
        return end >= effect.submittedAtMs && nowMs >= end && nowMs - end <= 5_000L
    }

    fun isContradicted(nowMs: Long, startedAtMs: Long, targetBps: Int,
        effect: BitrateOutputEffect.Evidence?): Boolean =
        belongsToTransaction(nowMs, startedAtMs, targetBps, effect) &&
            effect?.state == BitrateOutputEffect.State.OUTPUT_ABOVE_TARGET

    fun isConsistent(nowMs: Long, transactionStartedAtMs: Long, targetBps: Int,
        freshCodecWindow: Boolean, codecFormatMatches: Boolean,
        effect: BitrateOutputEffect.Evidence?): Boolean {
        return freshCodecWindow && codecFormatMatches &&
            belongsToTransaction(nowMs, transactionStartedAtMs, targetBps, effect) &&
            effect?.state == BitrateOutputEffect.State.OUTPUT_CONSISTENT
    }
}
