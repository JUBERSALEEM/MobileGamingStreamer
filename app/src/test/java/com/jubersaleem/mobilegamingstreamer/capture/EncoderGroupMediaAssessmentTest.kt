package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

class EncoderGroupMediaAssessmentTest {
    private class Owner
    @Test fun everyDependentDestinationMustHaveCurrentMedia() {
        val a = Owner(); val b = Owner()
        val members = listOf(EncoderGroupMembershipFence.Member("a", a, 1),
            EncoderGroupMembershipFence.Member("b", b, 1))
        val calls = mutableListOf<String>()
        assertFalse(EncoderGroupMediaAssessment.ready({ members }) { calls.add(it.id); it.id != "b" })
        assertEquals(listOf("a", "b"), calls)
        assertTrue(EncoderGroupMediaAssessment.ready({ members }) { true })
        // A failed destination can be retired without suppressing a healthy
        // independent group; it is no longer a dependent member.
        assertTrue(EncoderGroupMediaAssessment.ready({ listOf(members[0]) }) { true })
        assertFalse(EncoderGroupMediaAssessment.ready<Owner>({ emptyList() }) { true })
    }

    @Test fun reconnectReplacementAndMembershipChangesDuringSamplingCannotQualify() {
        val a = Owner(); val b = Owner()
        val original = listOf(EncoderGroupMembershipFence.Member("a", a, 1),
            EncoderGroupMembershipFence.Member("b", b, 1))
        for (changed in listOf(
            listOf(original[0], original[1].copy(generation = 2)),
            listOf(original[0], original[1].copy(owner = Owner())),
            listOf(original[0]), listOf(original[0], original[1], EncoderGroupMembershipFence.Member("c", Owner(), 1)))) {
            var reads = 0
            assertFalse(EncoderGroupMediaAssessment.ready({ if (reads++ == 0) original else changed }) { true })
        }
        assertFalse(EncoderGroupMediaAssessment.ready<Owner>({ null }) { true })
    }
}
