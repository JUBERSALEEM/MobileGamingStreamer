package com.jubersaleem.mobilegamingstreamer.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** L4b: ledger persistence codec round-trips; garbage decodes null. */
class ChatQuotaLedgerTest {

    @Test
    fun codecRoundTrips() {
        val ledger = ChatQuotaLedger(19_800L, 125)
        assertEquals(ledger, ChatQuotaLedger.decode(ledger.encode()))
        assertEquals(ChatQuotaLedger(), ChatQuotaLedger.decode(ChatQuotaLedger().encode()))
    }

    @Test
    fun reservationsUseOverflowSafeArithmetic() {
        val now = 1_800_000_000_000L
        val today = ChatQuotaLedger.dayKey(now)
        assertNull(ChatQuotaLedger(today, Int.MAX_VALUE).trySpend(now, 1, Int.MAX_VALUE))
        assertNull(ChatQuotaLedger(today, Int.MAX_VALUE - 1).trySpend(now, 5, Int.MAX_VALUE))
    }

    @Test
    fun garbageDecodesNull() {
        assertNull(ChatQuotaLedger.decode(null))
        assertNull(ChatQuotaLedger.decode(""))
        assertNull(ChatQuotaLedger.decode("nope"))
        assertNull(ChatQuotaLedger.decode("1:2:3"))
        assertNull(ChatQuotaLedger.decode("x:2"))
        assertNull(ChatQuotaLedger.decode("1:y"))
        assertNull(ChatQuotaLedger.decode("1:-5"))
    }
}
