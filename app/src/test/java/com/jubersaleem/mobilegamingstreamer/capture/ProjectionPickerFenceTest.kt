package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectionPickerFenceTest {
    @Test fun oldPickerResultCannotBeRetargetedAfterCancellationOrReplacement() {
        val old = ProjectionPickerFence.ticket(ProjectionPickerFence.Kind.REAUTH, "old")
        val current = ProjectionPickerFence.ticket(ProjectionPickerFence.Kind.REAUTH, "new")
        assertFalse(ProjectionPickerFence.accepts(old, current))
        assertFalse(ProjectionPickerFence.accepts(old, null))
        assertFalse(ProjectionPickerFence.accepts(null, current))
        assertFalse(ProjectionPickerFence.accepts(old, ProjectionPickerFence.ticket(ProjectionPickerFence.Kind.START, "old")))
        assertFalse(ProjectionPickerFence.accepts(old, ProjectionPickerFence.ticket(ProjectionPickerFence.Kind.TEST, "old")))
        assertTrue(ProjectionPickerFence.accepts(current, ProjectionPickerFence.ticket(ProjectionPickerFence.Kind.REAUTH, "new")))
        assertFalse(ProjectionPickerFence.accepts(null, ProjectionPickerFence.ticket(ProjectionPickerFence.Kind.REAUTH, "")))
        val invalid = ProjectionPickerFence.Ticket(ProjectionPickerFence.Kind.REAUTH, "")
        assertFalse(ProjectionPickerFence.accepts(invalid, invalid))
    }
}
