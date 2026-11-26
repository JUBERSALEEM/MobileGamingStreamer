package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertTrue
import java.io.File
import org.junit.Test

/**
 * Device ask: a non-technical user gets ONE simple choice — Landscape,
 * Portrait, or Dual (wide + vertical) — on the Control Centre, driving
 * the same saved-profile machinery the advanced workspace uses. Nothing
 * is removed: the orientation lanes and per-destination editor remain
 * the advanced path on the workspace page.
 */
class StreamLayoutStructureTest {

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
    fun theControlCentreCarriesTheThreeWayChoice() {
        val card = src("product/StreamLayoutCard.kt")
        assertTrue(
            "the choice must be exactly the three plain options",
            card.contains("enum class StreamLayout { LANDSCAPE, PORTRAIT, DUAL }")
        )
        assertTrue(
            "landscape row in plain words",
            card.contains("\"One wide stream — the classic gameplay view.\"")
        )
        assertTrue(
            "portrait row in plain words",
            card.contains("\"One vertical stream — fills a phone screen.\"")
        )
        assertTrue(
            "dual row in plain words",
            card.contains("Two streams at once")
        )
        assertTrue(
            "a dual choice without the vertical key must say so",
            card.contains("\"KEY NEEDED\"")
        )
        assertTrue(
            "the active row must be marked, never guessed",
            card.contains("ClayStatusPill(label = \"ACTIVE\", tone = ClayTone.Active)")
        )
        assertTrue(
            "the card must be honest about when it applies",
            card.contains("Applies to your next GO LIVE.")
        )
        // Mixed/unknown state: no row highlighted, nothing invented.
        assertTrue(
            "mixed settings must be named, not hidden",
            card.contains("Destinations currently use mixed settings")
        )
    }

    @Test
    fun theCardSitsOnTheControlCentreAfterDestinations() {
        val centre = src("StreamControlCentre.kt")
        assertTrue(
            "the page takes the optional slot",
            centre.contains("layoutCard: (@Composable () -> Unit)? = null")
        )
        val slot = centre.substringAfter("layoutCard?.invoke()")
        assertTrue(
            "the slot renders right after the destinations card",
            slot.contains("// Broadcast info + scene (two compact cards).")
        )
    }

    @Test
    fun theShellDerivesAndDrivesTheSameMachineryAsTheLanes() {
        val shell = src("AppShell.kt")
        assertTrue(
            "the shell must pass the card to the control centre",
            shell.contains("layoutCard = {")
        )
        val wiring = shell
            .substringAfter("layoutCard = {")
            .substringBefore(")\n                    }")
        assertTrue(
            "the derivation must read the SAVED profiles, not a guess",
            wiring.contains("state.destinationProfiles[it.first]?.orientation")
        )
        assertTrue(
            "the choice must persist through the same profile save the lanes use",
            wiring.contains("actions.onSaveDestinationProfile(")
        )
        assertTrue(
            "choosing a single layout must retire the vertical feed",
            wiring.contains("actions.onToggleYouTubeDualVertical(false)")
        )
        assertTrue(
            "choosing dual must enable the vertical feed",
            wiring.contains("actions.onToggleYouTubeDualVertical(true)")
        )
        assertTrue(
            "the card must render through the product component",
            wiring.contains("StreamLayoutCard(")
        )
    }
}
