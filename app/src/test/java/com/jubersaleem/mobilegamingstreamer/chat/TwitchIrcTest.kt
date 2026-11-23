package com.jubersaleem.mobilegamingstreamer.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** L3: IRC parsing/formatting — colons, tags, echoes, handshake. */
class TwitchIrcTest {

    @Test
    fun loginLinesCarryCapAuthNickJoin() {
        val lines = TwitchIrc.loginLines("tok", "streamer", "streamer")
        assertEquals(4, lines.size)
        assertTrue(lines[0].startsWith("CAP REQ"))
        assertTrue(lines[0].contains("twitch.tv/tags"))
        assertEquals("PASS oauth:tok", lines[1])
        assertEquals("NICK streamer", lines[2])
        assertEquals("JOIN #streamer", lines[3])
    }

    @Test
    fun sendLineStripsCrLf() {
        val line = TwitchIrc.sendLine("chan", "hi\r\nJOIN #evil")
        assertEquals("PRIVMSG #chan :hi JOIN #evil", line)
    }

    @Test
    fun pingParsesPayload() {
        val ping = TwitchIrc.parseLine("PING :tmi.twitch.tv", 0L, "") as TwitchIrc.Inbound.Ping
        assertEquals("tmi.twitch.tv", ping.payload)
        assertEquals("PONG :tmi.twitch.tv", TwitchIrc.pongLine(ping.payload))
        assertEquals("PONG", TwitchIrc.pongLine("  "))
    }

    @Test
    fun privmsgSurvivesColonsAndTimes() {
        val msg = TwitchIrc.parseLine(
            ":bo!bo@bo.tmi.twitch.tv PRIVMSG #chan :@mod meet at 10:30 — http://x:1/a",
            777L, ""
        ) as TwitchIrc.Inbound.Chat
        assertEquals("@mod meet at 10:30 — http://x:1/a", msg.message.text)
        assertEquals("bo", msg.message.author)
        assertEquals(ChatProviderId.TWITCH, msg.message.provider)
        assertEquals(777L, msg.message.wallMs)
    }

    @Test
    fun tagsCarryIdentityAndFlags() {
        val msg = TwitchIrc.parseLine(
            "@badges=subscriber/12;color=#FF00FF;display-name=Bo\\sB;mod=1;subscriber=1;" +
                "id=abc-123 :bo!bo@bo.tmi.twitch.tv PRIVMSG #c :hey",
            0L, ""
        ) as TwitchIrc.Inbound.Chat
        assertEquals("Bo B", msg.message.author)
        assertEquals("abc-123", msg.message.id)
        assertTrue(msg.message.moderator)
        assertTrue(msg.message.sponsor)
    }

    @Test
    fun ownEchoesAreSkipped() {
        assertTrue(
            TwitchIrc.parseLine(
                ":Streamer!s@s.tmi.twitch.tv PRIVMSG #c :my own line",
                0L, "streamer"
            ) is TwitchIrc.Inbound.Ignored
        )
        assertTrue(
            TwitchIrc.parseLine(
                ":other!o@o.tmi.twitch.tv PRIVMSG #c :my own line",
                0L, "streamer"
            ) is TwitchIrc.Inbound.Chat
        )
    }

    @Test
    fun joinNumericsAndReconnect() {
        assertTrue(
            TwitchIrc.parseLine(
                ":s!s@s.tmi.twitch.tv JOIN #chan", 0L, ""
            ) is TwitchIrc.Inbound.Joined
        )
        assertTrue(
            TwitchIrc.parseLine(
                ":tmi.twitch.tv 366 nick #chan :End of /NAMES list", 0L, ""
            ) is TwitchIrc.Inbound.Joined
        )
        assertTrue(
            TwitchIrc.parseLine("RECONNECT", 0L, "") is TwitchIrc.Inbound.Reconnect
        )
    }

    @Test
    fun authFailuresDetected() {
        val failed = TwitchIrc.parseLine(
            ":tmi.twitch.tv NOTICE * :Login authentication failed",
            0L, ""
        ) as TwitchIrc.Inbound.AuthFailed
        assertTrue(failed.detail.contains("Login authentication failed"))
        // Non-auth notices are ignored.
        assertTrue(
            TwitchIrc.parseLine(
                ":tmi.twitch.tv NOTICE #c :Slow mode on", 0L, ""
            ) is TwitchIrc.Inbound.Ignored
        )
    }

    @Test
    fun garbageNeverThrows() {
        val junk = listOf("", "\r\n", "@dangling", ":prefix-only", "x".repeat(9_000), ":a PRIVMSG")
        for (line in junk) {
            assertTrue("line [$line]", TwitchIrc.parseLine(line, 0L, "") is TwitchIrc.Inbound.Ignored)
        }
        // Blank PRIVMSG text is dropped, not bussed.
        val blank = TwitchIrc.parseLine(":a!a@a PRIVMSG #c :   ", 0L, "")
        assertTrue(blank is TwitchIrc.Inbound.Ignored)
    }

    @Test
    fun blankTextPrivmsgSkipsKeepBusClean() {
        // Sanity on the id fallback (no id tag): deterministic per nick+text.
        val one = TwitchIrc.parseLine(":a!a@a PRIVMSG #c :hey", 0L, "") as TwitchIrc.Inbound.Chat
        val two = TwitchIrc.parseLine(":a!a@a PRIVMSG #c :hey", 0L, "") as TwitchIrc.Inbound.Chat
        assertEquals(one.message.id, two.message.id)
        assertFalse(one.message.moderator)
        assertFalse(one.message.sponsor)
    }
}
