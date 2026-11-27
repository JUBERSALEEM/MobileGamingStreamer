package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The colour-theme picker shows [StudioPalette.label] and maps the choice back by
 * label. Labels must be unique and non-blank, or two choices would collapse.
 */
class StudioPickerTest {

    @Test
    fun everyLabelIsUniqueAndNonBlank() {
        val labels = StudioPalette.values().map { it.label }
        assertTrue(labels.all { it.isNotBlank() })
        assertEquals(labels.size, labels.toSet().size)
    }

    @Test
    fun everyChoiceRoundTripsThroughItsLabel() {
        for (choice in StudioPalette.values()) {
            assertEquals(choice, StudioPalette.fromLabel(choice.label))
        }
    }

    @Test
    fun anUnknownLabelFallsBackToTheDefault() {
        assertEquals(StudioPalette.DEFAULT, StudioPalette.fromLabel("not a theme"))
    }
}
