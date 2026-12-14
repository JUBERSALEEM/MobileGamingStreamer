package com.jubersaleem.mobilegamingstreamer.capture

/** Injectable bounded CPU wait policy; TIMEOUT never grants texture ownership.
 * Only SIGNALED permits reuse. The caller must quarantine on timeout/failure.
 */
internal object GpuCompletionWait {
    enum class Result { SIGNALED, TIMEOUT, FAILED }
    const val DEFAULT_BUDGET_NS = 2_000_000_000L
    fun await(wait: (Long) -> Result, nowNs: () -> Long, budgetNs: Long = DEFAULT_BUDGET_NS): Boolean {
        val start = nowNs()
        while (true) {
            val remaining = budgetNs - (nowNs() - start)
            if (remaining <= 0) return false
            // No cancellation is checked between slices. Waiting for the whole
            // remaining budget avoids repeated driver wakeups on long fences;
            // a spurious TIMEOUT is still bounded by the monotonic deadline.
            when (wait(remaining)) {
                Result.SIGNALED -> return true
                Result.FAILED -> return false
                Result.TIMEOUT -> Unit
            }
        }
    }
}
