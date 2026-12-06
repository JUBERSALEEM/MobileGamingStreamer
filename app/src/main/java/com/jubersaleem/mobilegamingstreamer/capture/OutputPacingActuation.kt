package com.jubersaleem.mobilegamingstreamer.capture

/** The same render-thread actuator used by the shared and independent paths.
 * Applying a clock or mailbox limit is not evidence of output, presentation or
 * receiver playback; ASI independently observes the subsequent codec cadence. */
internal object OutputPacingActuation {
    fun apply(clock: OutputFrameClock, plan: AsiCoordinator.GroupPlan, mailbox: OutputFrameMailbox? = null): Int {
        require(plan.commandedFps in 1..120 && plan.commandedSlots in 1..2)
        mailbox?.setLimit(plan.commandedSlots)
        clock.setFps(plan.commandedFps)
        return plan.commandedFps
    }
}
