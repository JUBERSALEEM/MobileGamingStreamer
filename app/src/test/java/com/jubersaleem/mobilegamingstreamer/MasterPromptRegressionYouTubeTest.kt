package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertTrue
import java.io.File
import org.junit.Test

/**
 * Urgent YouTube Direct regression — wiring pins. TEST TYPE: SOURCE
 * INSPECTION (MainActivity is AGP-only, outside the JVM harness compile
 * set). The DECISIONS themselves are unit-tested for real in
 * [GoLiveAuthContinuationTest], [FloatingAskPolicyTest] and
 * [direct.DirectProvisioningTest]; this suite pins that MainActivity
 * actually consults them at the right points.
 */
class MasterPromptRegressionYouTubeTest {

    private fun src(path: String): String {
        val candidates = listOf(
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$path"),
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/$path")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("missing source: $path")
        return file.readText()
    }

    @Test
    fun theNeedsInteractionBranchIsBoundedAndExplicit() {
        val activity = src("MainActivity.kt")
        // The decision comes from the pure policy, fed with the REAL
        // already-authorized state and the generation's round budget.
        assertTrue(
            "the branch consults the policy",
            activity.contains(
                "GoLiveAuthContinuation.decide(\n" +
                    "                                alreadyAuthorized = alreadyAuthorized,\n" +
                    "                                interactiveRoundsUsed = interactiveAuthRounds"
            )
        )
        // The auth activity opens only on the policy's OPEN_SIGN_IN and
        // the round counter increments exactly when it opened.
        assertTrue(
            "the round budget is consumed only on an open",
            activity.contains("interactiveAuthRounds += 1")
        )
        // Explicit open-failure and link-setup-failure messages.
        assertTrue(
            "open==false is explicit",
            activity.contains("GoLiveAuthContinuation.openFailedMessage()") &&
                activity.contains("!opened ->")
        )
        assertTrue(
            "a link-setup exception is explicit",
            activity.contains("GoLiveAuthContinuation.linkSetupFailedMessage()") &&
                activity.contains("linkSetupFailed = true")
        )
        // The old unconditional-then-swallow shape is gone: no bare
        // catch-all around the whole branch body.
        assertTrue(
            "no silent catch around the whole branch",
            !activity.contains("} catch (_: Exception) { }\n" +
                "                            provisioning = false\n" +
                "                            broadcastStarting = false\n" +
                "                            status = if (awaitingYouTubeGrant)")
        )
    }

    @Test
    fun theGrantResumeIsBoundedAndStopAware() {
        val activity = src("MainActivity.kt")
        // The delayed grant is polled with a hard deadline (a grant that
        // lands after the deadline reports honestly instead of hanging).
        assertTrue(
            "the resume poll is bounded",
            activity.contains("GRANT_RESUME_WAIT_MS = 20_000L") &&
                activity.contains("val deadline = System.currentTimeMillis() + GRANT_RESUME_WAIT_MS")
        )
        // Distinct outcomes: authorized / denied (cancelled) / failed / unset.
        assertTrue(
            "cancelled, failed and unfinished sign-in are distinct",
            activity.contains("Google sign-in was cancelled") &&
                activity.contains("Google sign-in failed") &&
                activity.contains("Google sign-in didn't finish")
        )
        // STOP during authorization sinks the pending grant wait.
        assertTrue(
            "STOP during sign-in clears the wait",
            activity.contains("// Regression hardening: a STOP during the interactive sign-in must\n" +
                "        // also sink the pending grant wait — the resume handler must never\n" +
                "        // restart the flow after the user stopped it.\n" +
                "        awaitingYouTubeGrant = false")
        )
    }

    @Test
    fun silentSuccessAndConsentHandoffStayIntact() {
        val activity = src("MainActivity.kt")
        // Silent grant → provisioning continues without interaction.
        assertTrue(
            "the Granted mint proceeds to provisioning",
            activity.contains("is SilentAuth.Granted -> auth.accessToken")
        )
        // A token failure terminates with an actionable error (never hangs).
        assertTrue(
            "a failed mint terminates the round",
            activity.contains("is SilentAuth.Failed -> {") &&
                activity.contains("finishProvisioning(")
        )
        // Successful provisioning hands off to screen-capture consent.
        assertTrue(
            "provisioning success requests projection",
            activity.contains("status = \"YouTube broadcast ready • Requesting screen/app selection permission…\"") &&
                activity.contains("requestProjection()")
        )
        // Every provision-thread exception path terminates the round
        // (no stuck broadcastStarting/provisioning).
        assertTrue(
            "the worker catch terminates cleanly",
            activity.contains("catch (error: Exception) {\n" +
                "                finishProvisioning(")
        )
    }
}
