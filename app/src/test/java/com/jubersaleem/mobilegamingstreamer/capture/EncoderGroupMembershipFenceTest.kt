package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EncoderGroupMembershipFenceTest {
    @Test fun requiresAllOriginalDestinationOwnersAndTransportGenerations() {
        val a = Any(); val b = Any()
        fun member(id: String, owner: Any, generation: Long) = EncoderGroupMembershipFence.Member(id, owner, generation)
        val before = listOf(member("a", a, 1), member("b", b, 2))
        assertTrue(EncoderGroupMembershipFence.current(before, before.reversed()))
        assertFalse(EncoderGroupMembershipFence.current(before, listOf(member("a", Any(), 1), member("b", b, 2))))
        assertFalse(EncoderGroupMembershipFence.current(before, listOf(member("a", a, 2), member("b", b, 2))))
        assertFalse(EncoderGroupMembershipFence.current(before, listOf(member("a", a, 1))))
        assertFalse(EncoderGroupMembershipFence.current(before, before + member("c", Any(), 1)))
        assertFalse(EncoderGroupMembershipFence.current(before, listOf(member("a", a, 1), member("a", a, 1))))
        assertFalse(EncoderGroupMembershipFence.current(before, null))
        assertFalse(EncoderGroupMembershipFence.current(emptyList<EncoderGroupMembershipFence.Member<Any>>(), emptyList()))
        assertFalse(EncoderGroupMembershipFence.current(listOf(member("a", a, 0)), listOf(member("a", a, 0))))
    }
}
