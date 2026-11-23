package com.jubersaleem.mobilegamingstreamer.chat

/**
 * L3 pure Twitch IRC protocol: line parsing + command formatting over
 * irc.chat.twitch.tv:6697 (TLS). No sockets here — the provider owns
 * the wire; every byte decision is unit-tested through these fns.
 *
 * Safety rules (from lived Twitch-bridge wisdom):
 * - Outgoing params never carry CR/LF (an injected newline would
 *   smuggle a second IRC command) — [sendLine] strips them.
 * - Incoming PRIVMSG splits on the FIRST " :" only (colons, URLs, and
 *   times inside the text survive — naive colon-splitting mangles
 *   "@bot meet at 10:30" into "@bot meet at 1").
 * - Tags unescape per IRCv3 (\\: \\s \\\\ \\r \\n) so display names
 *   with spaces/semicolons round-trip.
 */
object TwitchIrc {
    const val HOST = "irc.chat.twitch.tv"
    const val TLS_PORT = 6697

    /** Parsed inbound line (unrecognized lines → [Ignored]). */
    sealed interface Inbound {
        data class Ping(val payload: String) : Inbound
        data class Welcome(val nick: String) : Inbound
        data class Joined(val channel: String) : Inbound
        data class Chat(val message: ChatMessage) : Inbound
        data object Reconnect : Inbound
        data class AuthFailed(val detail: String) : Inbound
        data object Ignored : Inbound
    }

    /** Login handshake lines (token embedded by the caller). */
    fun loginLines(token: String, nick: String, channel: String): List<String> = listOf(
        "CAP REQ :twitch.tv/tags twitch.tv/commands",
        "PASS oauth:$token",
        "NICK $nick",
        "JOIN #$channel"
    )

    fun pongLine(payload: String): String =
        if (payload.isBlank()) "PONG" else "PONG :$payload"

    /** Outgoing chat line (CR/LF stripped — never a command smuggle). */
    fun sendLine(channel: String, text: String): String {
        val safeChannel = channel.replace("\r", "").replace("\n", "")
        val safeText = text.replace("\r", "").replace("\n", " ")
        return "PRIVMSG #$safeChannel :$safeText"
    }

    /**
     * Parse one server line ([wallMs] stamps chat arrivals; [selfNick]
     * marks own echoes). Never throws; garbage → [Inbound.Ignored].
     */
    fun parseLine(raw: String, wallMs: Long, selfNick: String): Inbound {
        try {
            val line = raw.trimEnd('\r', '\n')
            if (line.isBlank() || line.length > 8_192) return Inbound.Ignored
            var rest = line
            var tags: Map<String, String> = emptyMap()
            if (rest.startsWith("@")) {
                val space = rest.indexOf(' ')
                if (space < 0) return Inbound.Ignored
                tags = parseTags(rest.substring(1, space))
                rest = rest.substring(space + 1)
            }
            if (rest.startsWith("PING")) {
                val payload = rest.substringAfter("PING").trim().removePrefix(":").trim()
                return Inbound.Ping(payload)
            }
            var prefix = ""
            if (rest.startsWith(":")) {
                val space = rest.indexOf(' ')
                if (space < 0) return Inbound.Ignored
                prefix = rest.substring(1, space)
                rest = rest.substring(space + 1)
            }
            val command = rest.substringBefore(' ')
            val params = rest.substringAfter(' ', "")
            when (command) {
                "001" -> {
                    val nick = params.substringBefore(' ')
                    return Inbound.Welcome(nick)
                }
                "JOIN" -> {
                    val channel = params.removePrefix(":").removePrefix("#")
                    return Inbound.Joined(channel)
                }
                "366" -> {
                    // End of NAMES: "... <nick> #chan :End of /NAMES list".
                    val channel = params.split(' ')
                        .firstOrNull { it.startsWith("#") }
                        ?.removePrefix("#") ?: return Inbound.Ignored
                    return Inbound.Joined(channel)
                }
                "PRIVMSG" -> {
                    val chat = readChat(tags, prefix, params, wallMs, selfNick)
                        ?: return Inbound.Ignored
                    return Inbound.Chat(chat)
                }
                "NOTICE" -> {
                    val text = trailingText(params)
                    if (params.startsWith("*") &&
                        (text.contains("Login authentication failed", ignoreCase = true) ||
                            text.contains("Improperly formatted auth", ignoreCase = true))
                    ) {
                        return Inbound.AuthFailed(text)
                    }
                    return Inbound.Ignored
                }
                "RECONNECT" -> return Inbound.Reconnect
                else -> return Inbound.Ignored
            }
        } catch (_: Exception) {
            return Inbound.Ignored
        }
    }

    private fun readChat(
        tags: Map<String, String>,
        prefix: String,
        params: String,
        wallMs: Long,
        selfNick: String
    ): ChatMessage? {
        val text = trailingText(params)
        if (text.isBlank()) return null
        val nick = prefix.substringBefore('!').lowercase()
        if (nick.isBlank()) return null
        // Own echoes are skipped: the SENT outbox entry is the record
        // (no double lines in the popup/overlay).
        if (selfNick.isNotBlank() && nick == selfNick.lowercase()) return null
        val id = tags["id"]?.ifBlank { null } ?: "$nick-${text.hashCode()}"
        val display = tags["display-name"]?.ifBlank { null } ?: nick
        return ChatMessage(
            id = id,
            provider = ChatProviderId.TWITCH,
            author = display.take(ChatModelLimits.MAX_AUTHOR_CHARS),
            text = text,
            wallMs = wallMs,
            moderator = tags["mod"] == "1",
            sponsor = (tags["subscriber"] == "1") ||
                tags["badges"]?.contains("subscriber/") == true
        )
    }

    /** Text after the FIRST " :" (empty when absent). */
    private fun trailingText(params: String): String {
        val marker = params.indexOf(" :")
        if (marker < 0) return ""
        return params.substring(marker + 2)
    }

    private fun parseTags(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        val out = mutableMapOf<String, String>()
        for (pair in raw.split(';')) {
            if (pair.isBlank()) continue
            val eq = pair.indexOf('=')
            if (eq < 0) {
                out[pair] = ""
            } else {
                out[pair.substring(0, eq)] = unescapeTag(pair.substring(eq + 1))
            }
        }
        return out
    }

    private fun unescapeTag(raw: String): String {
        if (!raw.contains('\\')) return raw
        val out = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '\\' && i + 1 < raw.length) {
                when (raw[i + 1]) {
                    ':' -> out.append(';')
                    's' -> out.append(' ')
                    '\\' -> out.append('\\')
                    'r' -> out.append('\r')
                    'n' -> out.append('\n')
                    else -> out.append(raw[i + 1])
                }
                i += 2
            } else {
                out.append(ch)
                i += 1
            }
        }
        return out.toString()
    }
}
