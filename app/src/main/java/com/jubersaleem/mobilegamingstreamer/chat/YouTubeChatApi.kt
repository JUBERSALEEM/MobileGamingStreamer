package com.jubersaleem.mobilegamingstreamer.chat

import com.jubersaleem.mobilegamingstreamer.chat.JsonLite.arr
import com.jubersaleem.mobilegamingstreamer.chat.JsonLite.bool
import com.jubersaleem.mobilegamingstreamer.chat.JsonLite.num
import com.jubersaleem.mobilegamingstreamer.chat.JsonLite.obj
import com.jubersaleem.mobilegamingstreamer.chat.JsonLite.str

/**
 * L2 YouTube Live Streaming API surface (official Data API v3). Pure
 * request builders + response parsers over an injectable [HttpTransport —
 * production uses HttpURLConnection, tests use fakes. No Android.
 *
 * Quota estimates (Google's Quota Calculator, checked 2026-12-15;
 * default project bucket: 10,000 units/day, midnight PT):
 * - liveBroadcasts.list = 1 unit per call (active-chat resolution/recheck)
 * - liveChatMessages.list = 5 units per REST page request
 * - liveChatMessages.streamList = 5 units per stream-open request (not per pushed message)
 * - liveChatMessages.insert = 20 units per send
 * REST polling never undercuts server pollingIntervalMillis or [MIN_POLL_MS];
 * the provider adds user freshness pacing and a three-minute quota floor for
 * REST-only/fallback operation. Every local reservation goes through
 * [ChatQuotaLedger], and a quotaExceeded response is terminal-for-the-day
 * (Google is authoritative over the device estimate). The device caps are
 * planning guardrails, not Google-confirmed usage.
 *
 * Auth: Google's Android authorization guide (`AuthorizationClient`,
 * Play services) — a backendless app never holds a refresh token;
 * it re-authorizes silently whenever it needs a token, and Play
 * services mints a fresh one with no UI after the first grant. No
 * client secret exists anywhere (Android clients are public). Read
 * needs the youtube.readonly scope; sending needs the youtube
 * scope. Nothing token-shaped is persisted: the grant lives in the
 * user's Google account, access tokens in Play services' cache.
 */
object YouTubeChatApi {
    const val SCOPE_READ = "https://www.googleapis.com/auth/youtube.readonly"
    const val SCOPE_SEND = "https://www.googleapis.com/auth/youtube"
    const val DEFAULT_API_BASE = "https://www.googleapis.com/youtube/v3"

    /**
     * THE live-chat route, centralized so GET and POST can never drift
     * apart. YouTube's Live Streaming API serves liveChatMessages.list /
     * liveChatMessages.insert at `/youtube/v3/liveChat/messages` (official
     * reference + Google's generated client REST_PATH) — NOT
     * `/youtube/v3/liveChatMessages`, which is an unrouted path that
     * answers Google's HTML 404 page. Both operations build through
     * [listUrl] / [insertUrl] only.
     */
    const val LIVE_CHAT_MESSAGES_PATH = "/liveChat/messages"

    @Volatile
    var API_BASE: String = DEFAULT_API_BASE

    /**
     * Test/debug-only override for emulator/mock integration tests.
     * Never call in production flows. Release builds should keep the
     * default Google API base.
     */
    fun overrideApiBaseForTestOnly(base: String) {
        API_BASE = base.trimEnd('/').ifBlank { DEFAULT_API_BASE }
    }

    fun resetApiBaseForTestOnly() {
        API_BASE = DEFAULT_API_BASE
    }
    const val COST_BROADCAST_LIST = 1
    /** Current documented estimate for one liveChatMessages.list page or streamList open. */
    const val COST_CHAT_LIST = 5
    const val COST_CHAT_INSERT = 20
    const val COST_CHANNEL_LIST = 1

    // ---- Chat freshness (quota-optimization task) ----

    /**
     * User-selected REST freshness floor (20 s by default). The server's
     * pollingIntervalMillis and [MIN_POLL_MS] still win when larger. During
     * gRPC fallback or REST-only operation the transport coordinator adds
     * its separate three-minute quota floor; these preferences never shorten
     * that protection. They do not pace the Android default gRPC StreamList
     * transport, whose local reservation is per stream open/reopen, not per
     * pushed message.
     */
    const val FRESHNESS_DEFAULT_MS = 20_000L
    const val FRESHNESS_SLOWER_MS = 30_000L
    const val FRESHNESS_SLOWEST_MS = 60_000L
    const val FRESHNESS_COMPAT_MS = 5_000L

    /** Decodes the persisted pref (unknown/blank → the 20 s default). */
    fun decodeFreshnessMs(raw: String?): Long = when (raw?.trim()) {
        "5" -> FRESHNESS_COMPAT_MS
        "30" -> FRESHNESS_SLOWER_MS
        "60" -> FRESHNESS_SLOWEST_MS
        else -> FRESHNESS_DEFAULT_MS
    }

    /** Encodes a cadence back to the pref value (unknown → "20"). */
    fun encodeFreshnessMs(freshnessMs: Long): String = when (freshnessMs) {
        FRESHNESS_COMPAT_MS -> "5"
        FRESHNESS_SLOWER_MS -> "30"
        FRESHNESS_SLOWEST_MS -> "60"
        else -> "20"
    }

    /**
     * The effective message-poll wait: the user's freshness is a
     * FLOOR on top of the server's pollingIntervalMillis (already
     * floored at [MIN_POLL_MS]) — a slower request never undercuts
     * the server, a faster one never goes below it either.
     */
    fun effectivePollDelayMs(serverDelayMs: Long, freshnessMs: Long): Long =
        maxOf(serverDelayMs, freshnessMs).coerceAtLeast(MIN_POLL_MS)
    /**
     * Chat ledger ceiling (a DEVICE ESTIMATE, not a Cloud Console
     * measurement): Google's default pool is 10,000 units/day reset
     * midnight Pacific, shared with the Direct control plane. This
     * partition leaves 600 for control (DirectQuota.CONTROL_CAP), 400
     * for viewer stats (DirectQuota.STATS_CAP) and 600 headroom for
     * calls outside the partitions. The Android app uses server-pushed
     * streamList by default and reserves 5 units per open/reopen, not per
     * pushed message. Google's method reference says streams are short-lived
     * (about 10 seconds), so a six-hour session must not be estimated as one
     * open; the provider enters quota-paced REST fallback on a normal server
     * close and uses bounded recovery probes. REST-only and fallback operation
     * impose a separate 180-second minimum between list requests, regardless
     * of the 5/20/30/60-second user freshness preference. Six hours of
     * continuous REST alone is at most about 120 list calls (600 estimated
     * chat units), before stream probes, setup, sends, or other calls. A real
     * `quotaExceeded` stays terminal for the day either way.
     */
    const val DEFAULT_DAY_CAP = 8_400

    /** Poll floor: the server interval is honored, never undercut below this. */
    const val MIN_POLL_MS = 5_000L

    /** YouTube wire cap for one chat message. */
    const val MAX_TEXT_CHARS = 200

    /** Opens YouTube's channel-creation page (no API can create one). */
    const val CREATE_CHANNEL_URL = "https://www.youtube.com/create_channel"

    /**
     * Resolve the active broadcast's liveChatId (1 unit). Null = none/error.
     *
     * Exactly ONE list filter: `mine=true`. Combining it with
     * `broadcastStatus=` makes YouTube answer 400 `incompatibleParameters`
     * (the filters are alternatives) — that combination was the live
     * "YouTube error: incompatibleParameters" outage. Liveness is picked
     * client-side instead: prefer a `live` broadcast, then `liveStarting`,
     * then anything carrying a liveChatId (the id only exists on active
     * broadcasts, and older mocks omit `status` entirely).
     */
    fun resolveLiveChatId(
        transport: HttpTransport,
        accessToken: String,
        isCurrent: () -> Boolean = { true }
    ): ApiOutcome<String?> {
        val result = transport.getWhileCurrent(
            "$API_BASE/liveBroadcasts?part=snippet,status&mine=true&maxResults=10",
            mapOf("Authorization" to "Bearer $accessToken"),
            isCurrent
        ) ?: return ApiOutcome.TransportFailed
        if (result.code != 200) return ApiOutcome.Error(parseApiError(result.body, result.code, "liveBroadcasts.list"))
        return ApiOutcome.Ok(pickLiveChatId(JsonLite.parse(result.body)))
    }

    /** Client-side liveness pick over a broadcasts.list payload (null = no usable broadcast). */
    fun pickLiveChatId(root: JsonLite.Value?): String? {
        val items = root?.arr("items") ?: return null
        fun chatOf(item: JsonLite.Value): String? {
            return item.obj("snippet")?.str("liveChatId")?.ifBlank { null }
        }
        for (stage in listOf("live", "liveStarting")) {
            for (item in items) {
                if (item.obj("status")?.str("lifeCycleStatus") != stage) continue
                val chat = chatOf(item)
                if (chat != null) return chat
            }
        }
        for (item in items) {
            val chat = chatOf(item)
            if (chat != null) return chat
        }
        return null
    }

    /**
     * Idle-safe variant of [resolveLiveChatId] (quota-optimization
     * follow-up): picks a chat ONLY from broadcasts in the `live` or
     * `liveStarting` stage. The unconstrained fallback above can
     * attach to the LAST COMPLETED broadcast's archived chat when
     * nothing is live — an idle dashboard (no bound session) would
     * otherwise keep issuing `liveChatMessages.list` requests at the
     * local REST-only 180-second minimum (or a slower server interval),
     * wasting quota. Used only while NO session is bound; an in-session attach
     * keeps the fallback so a broadcast that starts mid-session is
     * never missed.
     */
    fun resolveLiveChatIdStrict(
        transport: HttpTransport,
        accessToken: String,
        isCurrent: () -> Boolean = { true }
    ): ApiOutcome<String?> {
        val result = transport.getWhileCurrent(
            "$API_BASE/liveBroadcasts?part=snippet,status&mine=true&maxResults=10",
            mapOf("Authorization" to "Bearer $accessToken"),
            isCurrent
        ) ?: return ApiOutcome.TransportFailed
        if (result.code != 200) return ApiOutcome.Error(parseApiError(result.body, result.code, "liveBroadcasts.list"))
        return ApiOutcome.Ok(pickLiveChatIdStrict(JsonLite.parse(result.body)))
    }

    /** Stage-only liveness pick (no completed-broadcast fallback). */
    fun pickLiveChatIdStrict(root: JsonLite.Value?): String? {
        val items = root?.arr("items") ?: return null
        for (stage in listOf("live", "liveStarting")) {
            for (item in items) {
                if (item.obj("status")?.str("lifeCycleStatus") != stage) continue
                val chat = item.obj("snippet")?.str("liveChatId")?.ifBlank { null } ?: continue
                return chat
            }
        }
        return null
    }

    /**
     * Own channel title for the "connected as" line (1 unit). Needs no
     * new scope (`youtube.readonly` covers `channels.list&mine=true`);
     * the title is display-only, kept in memory, never persisted.
     * Null = none/error (the UI falls back to a nameless Connected).
     */
    fun fetchOwnChannelTitle(
        transport: HttpTransport,
        accessToken: String,
        isCurrent: () -> Boolean = { true }
    ): ApiOutcome<String?> {
        val result = transport.getWhileCurrent(
            "$API_BASE/channels?part=snippet&mine=true&maxResults=1",
            mapOf("Authorization" to "Bearer $accessToken"),
            isCurrent
        ) ?: return ApiOutcome.TransportFailed
        if (result.code != 200) return ApiOutcome.Error(parseApiError(result.body, result.code, "channels.list"))
        val items = JsonLite.parse(result.body)?.arr("items") ?: return ApiOutcome.Ok(null)
        val first = items.firstOrNull() ?: return ApiOutcome.Ok(null)
        return ApiOutcome.Ok(first.obj("snippet")?.str("title")?.ifBlank { null })
    }

    /** One chat page. */
    data class ChatPage(
        val messages: List<ChatMessage>,
        val nextPageToken: String?,
        /** Server interval, already floored at [MIN_POLL_MS]. */
        val pollDelayMs: Long,
        /** Present when the underlying stream went offline. */
        val offline: Boolean
    )

    /**
     * GET liveChatMessages.list: exact documented route + required
     * parameters (`liveChatId`, `part=snippet,authorDetails`, `maxResults`
     * in the documented 200–2000 range) plus `pageToken` when paging.
     */
    fun listUrl(liveChatId: String, pageToken: String?): String {
        var url = "$API_BASE$LIVE_CHAT_MESSAGES_PATH" +
            "?liveChatId=${urlEncode(liveChatId)}" +
            "&part=snippet,authorDetails&maxResults=200"
        if (!pageToken.isNullOrBlank()) url += "&pageToken=${urlEncode(pageToken)}"
        return url
    }

    /** POST liveChatMessages.insert: exact documented route + `part=snippet`. */
    fun insertUrl(): String = "$API_BASE$LIVE_CHAT_MESSAGES_PATH?part=snippet"

    /** Poll one page (5 units). [wallMs] stamps arrivals. */
    fun listMessages(
        transport: HttpTransport,
        accessToken: String,
        liveChatId: String,
        pageToken: String?,
        wallMs: Long,
        isCurrent: () -> Boolean = { true }
    ): ApiOutcome<ChatPage> {
        val url = listUrl(liveChatId, pageToken)
        val result = transport.getWhileCurrent(url, mapOf("Authorization" to "Bearer $accessToken"), isCurrent)
            ?: return ApiOutcome.TransportFailed
        if (result.code != 200) {
            return ApiOutcome.Error(
                parseApiError(result.body, result.code, "liveChatMessages.list", transportMetaOf(result))
            )
        }
        val root = JsonLite.parse(result.body) ?: return ApiOutcome.TransportFailed
        val messages = root.arr("items").orEmpty().mapNotNull { item ->
            readMessage(item, wallMs)
        }
        val interval = root.num("pollingIntervalMillis")?.asLong() ?: MIN_POLL_MS
        return ApiOutcome.Ok(
            ChatPage(
                messages = messages,
                nextPageToken = root.str("nextPageToken"),
                pollDelayMs = interval.coerceAtLeast(MIN_POLL_MS),
                offline = root.str("offlineAt") != null
            )
        )
    }

    /** Send one message (20 units). Ok(messageId) on success. */
    fun insertMessage(
        transport: HttpTransport,
        accessToken: String,
        liveChatId: String,
        text: String,
        isCurrent: () -> Boolean = { true }
    ): ApiOutcome<String> {
        val safe = ChatModelLimits.sanitizeText(text, MAX_TEXT_CHARS)
        if (safe.isEmpty()) return ApiOutcome.Error(ApiError(0, "empty_message", "Message is empty."))
        val body = "{\"snippet\":{\"liveChatId\":\"${jsonEscape(liveChatId)}\"," +
            "\"type\":\"textMessageEvent\",\"textMessageDetails\":" +
            "{\"messageText\":\"${jsonEscape(safe)}\"}}}"
        val result = transport.postJsonWhileCurrent(
            insertUrl(),
            mapOf("Authorization" to "Bearer $accessToken"),
            body,
            isCurrent
        ) ?: return ApiOutcome.TransportFailed
        if (result.code != 200) {
            return ApiOutcome.Error(
                parseApiError(result.body, result.code, "liveChatMessages.insert", transportMetaOf(result))
            )
        }
        val id = JsonLite.parse(result.body)?.str("id")
        if (id.isNullOrBlank()) return ApiOutcome.TransportFailed
        return ApiOutcome.Ok(id)
    }

    /**
     * Safe diagnostic evidence about the HTTP response itself: what
     * answered, never any credential. Built by [transportMetaOf] from
     * the transport result; tokens/keys/request bodies are never part
     * of it (the URL is not kept either — query strings carry ids).
     */
    data class TransportMeta(
        val contentType: String? = null,
        val serverHeader: String? = null,
        val locationHeader: String? = null,
        /** Short sanitized excerpt of a NON-JSON body (response only). */
        val bodyExcerpt: String = ""
    )

    /** API-level error (transport failures are [ApiOutcome.TransportFailed]). */
    data class ApiError(
        val code: Int,
        val reason: String,
        val message: String,
        val endpoint: String = "",
        val transportMeta: TransportMeta? = null
    ) {
        /** Quota errors are terminal-for-the-day (API authoritative). */
        fun isQuota(): Boolean = reason == "quotaExceeded" || reason == "dailyLimitExceeded"

        /** Auth errors need a re-link (revoked/expired grant). */
        fun isAuth(): Boolean =
            reason == "authError" || reason == "invalidCredentials" || code == 401

        /** The API rejected the request shape itself (never an auth problem). */
        fun isParams(): Boolean = reason == "incompatibleParameters" || reason == "invalidParameter"

        /**
         * Sign-in SUCCEEDED but the chosen Google account has no
         * YouTube channel at all. YouTube answers every authorized
         * Data API call with 401 `youtubeSignupRequired` (or
         * `channels.list` with 404 `channelNotFound`), so retrying,
         * re-linking or refreshing the token never helps — the user
         * must create the channel on YouTube first. Classified apart
         * from [isAuth] so the app can say that instead of claiming
         * the account isn't connected.
         */
        fun isChannelMissing(): Boolean =
            reason == "youtubeSignupRequired" || reason == "channelNotFound"

        /** D2: channel/grant cannot run live streaming (Studio or re-link fixes it). */
        fun isLiveStreamingNotEnabled(): Boolean = reason == "liveStreamingNotEnabled"

        /** D2: the grant/channel lacks live-broadcast rights. */
        fun isInsufficientLivePermissions(): Boolean = reason == "insufficientLivePermissions"

        /** D2: live permission blocked on the channel/grant. */
        fun isLivePermissionBlocked(): Boolean = reason == "livePermissionBlocked"

        /** D2: the polled chat ended with its broadcast (terminal for the session). */
        fun isChatEnded(): Boolean = reason == "liveChatEnded"

        /** D2: live chat is disabled on the broadcast (terminal until re-enabled). */
        fun isChatDisabled(): Boolean = reason == "liveChatDisabled"

        /** D2: the chat id is unknown (wrong/rotated id — re-resolve). */
        fun isChatNotFound(): Boolean = reason == "liveChatNotFound"

        /**
         * The response was not YouTube's API error JSON — an HTML page,
         * an empty body, or a redirect. Its ORIGIN IS NOT PROVEN: it can
         * be Google's own edge answering for an unrouted path, or an
         * intermediary (VPN/proxy/captive portal) on the network.
         * Never terminal, never a not-found: bounded retry, and the
         * message reports only what the evidence supports.
         */
        fun isGateway(): Boolean = reason == "non_json_gateway"

        /** Redirect answered instead of an API response (never followed). */
        fun isRedirect(): Boolean = code in 300..399

        /** D2: broadcast/stream/resource ids that no longer exist. */
        fun isNotFound(): Boolean =
            code == 404 && !isGateway() || reason == "notFound" || reason == "broadcastNotFound" ||
                reason == "streamNotFound"

        /** D2: rate limiting (bounded retry; the request was refused unprocessed). */
        fun isRateLimited(): Boolean =
            code == 429 || reason == "rateLimitExceeded" || reason == "userRateLimitExceeded"

        /** D2: YouTube-side failures (bounded retry). */
        fun isServerError(): Boolean = code >= 500

        /** D2: the API project is not enabled/configured (developer setup). */
        fun isAccessNotConfigured(): Boolean =
            reason == "accessNotConfigured" || reason == "apiNotEnabled"
    }

    sealed interface ApiOutcome<out T> {
        data class Ok<T>(val value: T) : ApiOutcome<T>
        data class Error(val error: ApiError) : ApiOutcome<Nothing>
        data object TransportFailed : ApiOutcome<Nothing>
    }

    /**
     * One liveChatMessage → [ChatMessage] (null for non-text events:
     * polls, stickers, placeholders — rendered nowhere, retried never).
     * Super chats/funding render as text with their display string.
     */
    fun readMessage(item: JsonLite.Value, wallMs: Long): ChatMessage? {
        val id = item.str("id") ?: return null
        if (id.isBlank()) return null
        val snippet = item.obj("snippet") ?: return null
        val text = when (snippet.str("type")) {
            "textMessageEvent" -> snippet.obj("textMessageDetails")?.str("messageText")
            "superChatEvent" -> snippet.obj("superChatDetails")?.str("userComment")
                ?.ifBlank { null }
                ?: snippet.obj("superChatDetails")?.str("amountDisplayString")
                    ?.let { "Super Chat $it" }
            "fanFundingEvent" -> snippet.obj("fanFundingDetails")?.str("displayString")
            else -> null
        }
        if (text.isNullOrBlank()) return null
        val author = item.obj("authorDetails")
        val name = author?.str("displayName")?.ifBlank { null } ?: "Unknown"
        return ChatMessage(
            id = id,
            provider = ChatProviderId.YOUTUBE,
            author = name.take(ChatModelLimits.MAX_AUTHOR_CHARS),
            text = text,
            wallMs = wallMs,
            moderator = author?.bool("isChatModerator") == true,
            sponsor = author?.bool("isChatSponsor") == true
        )
    }

    fun parseApiError(body: String, code: Int, endpoint: String = ""): ApiError =
        parseApiError(body, code, endpoint, null)

    /**
     * Classify one non-200 response. A body that parses as YouTube's API
     * error JSON is authoritative (reason strings drive recovery). A body
     * that does NOT (HTML, empty, a proxy page) is reported with ONLY the
     * evidence the response carries: a redirect off Google's API host is
     * named as likely intermediary interference; a non-Google `Server`
     * header is named as a possible intermediary; everything else stays
     * origin-unconfirmed. The API host itself is never blamed on a VPN
     * without that evidence.
     */
    fun parseApiError(
        body: String,
        code: Int,
        endpoint: String = "",
        meta: TransportMeta? = null
    ): ApiError {
        val root = JsonLite.parse(body)
        val err = root?.obj("error")
        if (root == null || err == null) {
            return ApiError(
                code,
                "non_json_gateway",
                gatewayMessage(code, meta, root != null),
                endpoint,
                meta ?: transportMetaOfBody(body)
            )
        }
        val errors = err.arr("errors")?.firstOrNull()
        val reason = errors?.str("reason") ?: err.str("status") ?: "unknown"
        val rawMessage = err.str("message")
            ?: root.str("error_description")
            ?: root.str("message")
        val message = when {
            !rawMessage.isNullOrBlank() -> rawMessage
            body.isBlank() -> "YouTube API error (HTTP $code) with empty response body."
            else -> {
                val snippet = body.replace('\n', ' ').replace('\r', ' ').trim().take(160)
                "YouTube API error (HTTP $code): $snippet"
            }
        }
        return ApiError(code, reason, message, endpoint)
    }

    /** True when a `Server` header names one of Google's frontends. */
    fun isGoogleServerHeader(server: String?): Boolean {
        if (server.isNullOrBlank()) return false
        val s = server.trim().lowercase()
        return s == "gws" || s == "golfe" || s == "golfe2" || s == "gse" ||
            s == "esf" || s == "sffe" || s == "gvs" || s.startsWith("gfe") ||
            s.contains("google frontend")
    }

    /** Host of a redirect target, or null (never the full URL — may carry ids). */
    fun redirectHost(location: String?): String? {
        if (location.isNullOrBlank()) return null
        return try {
            java.net.URI(location.trim()).host?.lowercase()?.ifBlank { null }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * The user-facing line for a non-API-JSON response: states what is
     * known (status, shape), what is NOT known (origin), and names an
     * intermediary ONLY when the response carries that evidence.
     */
    private fun gatewayMessage(code: Int, meta: TransportMeta?, jsonShaped: Boolean): String {
        val shape = when {
            jsonShaped -> "a JSON body that is not a YouTube API error"
            else -> "an unexpected invalid response"
        }
        val redirect = redirectHost(meta?.locationHeader)
        val evidence = when {
            redirect != null && redirect != "www.googleapis.com" && !redirect.endsWith("googleapis.com") ->
                " It was redirected to another host ($redirect) — a VPN, proxy or " +
                    "captive portal is likely intercepting the path; turn the VPN off " +
                    "or switch Wi-Fi/mobile data."
            code in 300..399 && redirect != null ->
                " It was redirected within the API host; retrying."
            meta?.serverHeader != null && !isGoogleServerHeader(meta.serverHeader) ->
                " The answer came from a server that is not Google's (" +
                    meta.serverHeader.trim().take(40) + ") — a VPN, proxy or captive " +
                    "portal may be intercepting the path; if you use one, try turning it off."
            meta?.serverHeader != null && isGoogleServerHeader(meta.serverHeader) && code == 404 ->
                " Google's own edge answered, so the API route or resource was not " +
                    "served there (HTTP 404) — the request path is wrong or the " +
                    "resource is gone."
            else ->
                " Its origin is not confirmed: it can be a wrong API route or an " +
                    "intermediary on this network. If you use a VPN/proxy, try turning " +
                    "it off or switching Wi-Fi/mobile data."
        }
        return "The path to YouTube returned $shape (HTTP $code). Chat keeps retrying." + evidence
    }

    /** Safe metadata from a transport result (no bodies for JSON errors). */
    fun transportMetaOf(result: HttpTransport.Result?): TransportMeta? {
        if (result == null) return null
        return TransportMeta(
            contentType = result.contentType?.take(120),
            serverHeader = result.serverHeader?.take(120),
            locationHeader = result.locationHeader?.take(300),
            bodyExcerpt = if (JsonLite.parse(result.body) == null) excerpt(result.body) else ""
        )
    }

    private fun transportMetaOfBody(body: String): TransportMeta =
        TransportMeta(bodyExcerpt = excerpt(body))

    private fun excerpt(body: String): String {
        val flat = body.replace('\n', ' ').replace('\r', ' ')
            .replace('\t', ' ').trim()
        return if (flat.length <= 120) flat else flat.take(120) + "…"
    }

    fun urlEncode(raw: String): String = try {
        java.net.URLEncoder.encode(raw, "UTF-8")
    } catch (_: Exception) {
        raw
    }

    fun jsonEscape(raw: String): String {
        val out = StringBuilder(raw.length + 8)
        for (ch in raw) {
            when (ch) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> if (ch < ' ') {
                    out.append(String.format("\\u%04x", ch.code))
                } else {
                    out.append(ch)
                }
            }
        }
        return out.toString()
    }
}
