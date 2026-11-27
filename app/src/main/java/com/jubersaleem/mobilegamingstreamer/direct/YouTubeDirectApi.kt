package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.HttpTransport
import com.jubersaleem.mobilegamingstreamer.chat.JsonLite
import com.jubersaleem.mobilegamingstreamer.chat.JsonLite.arr
import com.jubersaleem.mobilegamingstreamer.chat.JsonLite.bool
import com.jubersaleem.mobilegamingstreamer.chat.JsonLite.obj
import com.jubersaleem.mobilegamingstreamer.chat.JsonLite.str
import com.jubersaleem.mobilegamingstreamer.chat.YouTubeChatApi

/**
 * YouTube Direct broadcast lifecycle (Phase N1): the control plane
 * behind "stream to YouTube with the connected Google account". Pure
 * Kotlin over an injected [HttpTransport] — no Android, no threads.
 *
 * Supported lifecycle (official YouTube Data API v3):
 * list/select a broadcast → create one if needed → list/create a
 * liveStream → bind → stream RTMP to the ingestion address → poll
 * state / transition (testing → live → complete).
 *
 * Authorization is REUSED, never duplicated: callers pass an access
 * token minted by the existing Play-services supplier, and the
 * already-granted `youtube` scope covers insert/bind/transition
 * (list calls need only `youtube.readonly`). Quota costs below are
 * the documented Data API values; every call site must spend from
 * the shared day-capped ledger BEFORE calling (same discipline as
 * the chat provider).
 *
 * Phase-1 lesson applied: list calls use the single `mine=true`
 * filter only (combining it with status filters yields 400
 * `incompatibleParameters`); eligibility is filtered client-side.
 *
 * Secrets: [DirectStream.streamKey] is key material — memory only,
 * redacted from toString/diagnostics, never logged, never persisted
 * except through the Keystore vault like any manual RTMP key.
 */
object YouTubeDirectApi {
    /** Documented quota costs (Data API quota table). */
    const val COST_LIST = 1
    const val COST_INSERT = 50
    const val COST_BIND = 50
    const val COST_TRANSITION = 50
    /** Single-broadcast read / session chat resolve (list-by-id = 1 unit). */
    const val COST_BROADCAST_GET = 1

    /** videos.update — the professional metadata write (tags/category). */
    const val COST_VIDEO_UPDATE = 50

    /** thumbnails.set — the custom thumbnail media upload. */
    const val COST_THUMBNAIL_SET = 50

    /**
     * The upload root (thumbnails.set media upload). Kept beside the
     * chat/liveBroadcast routes so every YouTube route stays in one
     * place and GET/POST/PUT can never drift.
     */
    const val API_UPLOAD_BASE = "https://www.googleapis.com/upload/youtube/v3"

    /** Broadcast privacy values accepted by liveBroadcasts.insert. */
    object Privacy {
        const val PRIVATE = "private"
        const val UNLISTED = "unlisted"
        const val PUBLIC = "public"

        fun isValid(value: String): Boolean {
            return value == PRIVATE || value == UNLISTED || value == PUBLIC
        }
    }

    /** liveBroadcasts.transition targets. */
    object Transition {
        const val TESTING = "testing"
        const val LIVE = "live"
        const val COMPLETE = "complete"

        fun isValid(value: String): Boolean {
            return value == TESTING || value == LIVE || value == COMPLETE
        }
    }

    /** Lifecycle values that can still receive a stream. */
    private val STREAMABLE_LIFECYCLES = setOf(
        "ready", "testStarting", "testing", "liveStarting", "live"
    )

    private fun authHeaders(accessToken: String): Map<String, String> {
        return mapOf("Authorization" to "Bearer $accessToken")
    }

    /**
     * List the channel's broadcasts (1 unit). Single `mine=true`
     * filter; [streamableOnly] keeps client-side the lifecycles a
     * stream can still attach to (default true).
     */
    /**
     * Studio-managed discovery (quota-optimization task): ONE
     * `liveBroadcasts.list?broadcastStatus=active&mine=true` request —
     * used ONLY by the bounded discovery policy for RTMP sessions that
     * did not provision a broadcast. Never polled per stats interval.
     */
    fun listActiveBroadcasts(
        transport: HttpTransport,
        accessToken: String
    ): YouTubeChatApi.ApiOutcome<List<DirectBroadcast>> {
        val result = transport.get(
            YouTubeChatApi.API_BASE +
                "/liveBroadcasts?part=snippet,status,contentDetails" +
                "&broadcastStatus=active&mine=true&maxResults=50",
            authHeaders(accessToken)
        ) ?: return YouTubeChatApi.ApiOutcome.TransportFailed
        if (result.code != 200) {
            return YouTubeChatApi.ApiOutcome.Error(
                YouTubeChatApi.parseApiError(result.body, result.code, "liveBroadcasts.list", YouTubeChatApi.transportMetaOf(result))
            )
        }
        val items = JsonLite.parse(result.body)?.arr("items") ?: emptyList()
        return YouTubeChatApi.ApiOutcome.Ok(items.mapNotNull { parseBroadcast(it) })
    }

    fun listBroadcasts(
        transport: HttpTransport,
        accessToken: String,
        maxResults: Int = 25,
        streamableOnly: Boolean = true
    ): YouTubeChatApi.ApiOutcome<List<DirectBroadcast>> {
        val capped = maxResults.coerceIn(1, 50)
        val result = transport.get(
            YouTubeChatApi.API_BASE +
                "/liveBroadcasts?part=snippet,status,contentDetails" +
                "&mine=true&maxResults=$capped",
            authHeaders(accessToken)
        ) ?: return YouTubeChatApi.ApiOutcome.TransportFailed
        if (result.code != 200) {
            return YouTubeChatApi.ApiOutcome.Error(
                YouTubeChatApi.parseApiError(result.body, result.code, "liveBroadcasts.list", YouTubeChatApi.transportMetaOf(result))
            )
        }
        val items = JsonLite.parse(result.body)?.arr("items") ?: emptyList()
        val all = items.mapNotNull { parseBroadcast(it) }
        val kept = if (streamableOnly) all.filter { it.streamable } else all
        return YouTubeChatApi.ApiOutcome.Ok(kept)
    }

    /**
     * Create a broadcast (50 units). [scheduledStartIso] is required
     * by the API (ISO 8601 UTC, e.g. "2026-11-23T12:00:00Z"); the UI
     * supplies the current time for go-live-now flows. Returns null
     * outcome only on transport failure; API errors carry reason.
     *
     * `selfDeclaredMadeForKids` is REQUIRED by the API (insert 400s
     * without it) and is always false here: this app's broadcasts
     * are interactive gaming streams with live chat, which YouTube
     * disables on made-for-kids content.
     */
    fun insertBroadcast(
        transport: HttpTransport,
        accessToken: String,
        title: String,
        description: String,
        privacy: String,
        scheduledStartIso: String,
        /**
         * YouTube's enableAutoStart. The single-output Direct path keeps the
         * default (true): YouTube starts the broadcast on ingest. The
         * Dual-stream path passes false: Studio's vertical layout editor needs
         * Autostart off, and the app requests LIVE explicitly once the
         * horizontal feed is confirmed on the wire.
         */
        enableAutoStart: Boolean = true
    ): YouTubeChatApi.ApiOutcome<DirectBroadcast?> {
        val safePrivacy = if (Privacy.isValid(privacy)) privacy else Privacy.PRIVATE
        // contentDetails is REQUIRED for a go-live-now broadcast, not
        // optional polish. Per YouTube's "Life of a Broadcast":
        // enableAutoStart defaults to FALSE, and with the default
        // monitor stream enabled the broadcast stops at `testing`
        // until an explicit transition. Omitting contentDetails (the
        // previous shape) creates a broadcast that can receive the
        // RTMP ingest yet never becomes viewable on its own — the
        // "stream runs, nothing happens on YouTube" failure.
        // Explicit now: start on ingest (and the service still
        // requests the transition, whichever lands first wins),
        // record from the start, no monitor stream (so no testing
        // stage is required). Auto-stop is deliberately NOT enabled:
        // the app ends the broadcast explicitly on STOP.
        val body = "{\"snippet\":{\"title\":\"${YouTubeChatApi.jsonEscape(title)}\"," +
            "\"description\":\"${YouTubeChatApi.jsonEscape(description)}\"," +
            "\"scheduledStartTime\":\"${YouTubeChatApi.jsonEscape(scheduledStartIso)}\"}," +
            "\"contentDetails\":{" +
            "\"enableAutoStart\":$enableAutoStart,\"recordFromStart\":true," +
            "\"monitorStream\":{\"enableMonitorStream\":false}}," +
            "\"status\":{\"privacyStatus\":\"$safePrivacy\"," +
            "\"selfDeclaredMadeForKids\":false}}"
        val result = transport.postJson(
            YouTubeChatApi.API_BASE + "/liveBroadcasts?part=snippet,status,contentDetails",
            authHeaders(accessToken),
            body
        ) ?: return YouTubeChatApi.ApiOutcome.TransportFailed
        if (result.code != 200) {
            return YouTubeChatApi.ApiOutcome.Error(
                YouTubeChatApi.parseApiError(result.body, result.code, "liveBroadcasts.insert", YouTubeChatApi.transportMetaOf(result))
            )
        }
        // Validate what YouTube ACTUALLY stored instead of assuming
        // every requested setting was applied. The API can accept an
        // insert yet report different contentDetails (a channel-level
        // policy, a deprecated field being ignored). A broadcast that
        // silently kept the monitor stream on can never auto-start,
        // and that used to surface much later as "stream runs, nothing
        // is live on YouTube" with no error anywhere.
        // A stored monitor stream is disqualifying on its own: it
        // forces a testing→live sequence, and this app only ever
        // requests LIVE directly (RtmpBroadcastService), so the
        // transition would be refused and the broadcast would sit
        // unpublished while the encoder reports healthy ingest.
        //
        // Only an EXPLICIT statement counts. A payload that omits the
        // field is unknown, not a contradiction, and inventing a
        // failure from silence would be its own dishonesty.
        val created = parseBroadcast(JsonLite.parse(result.body))
        if (created != null && created.monitorStreamStated && created.monitorStreamEnabled) {
            return YouTubeChatApi.ApiOutcome.Error(
                YouTubeChatApi.ApiError(
                    result.code,
                    "ingestConfigRejected",
                    "YouTube kept the monitor stream enabled with auto-start off " +
                        "for the new broadcast, which cannot go live on ingest."
                )
            )
        }
        return YouTubeChatApi.ApiOutcome.Ok(created)
    }

    /**
     * List the channel's live streams (1 unit): reusable ingestion
     * endpoints with their RTMP addresses (keys included — secret).
     */
    fun listStreams(
        transport: HttpTransport,
        accessToken: String,
        maxResults: Int = 25
    ): YouTubeChatApi.ApiOutcome<List<DirectStream>> {
        val capped = maxResults.coerceIn(1, 50)
        val result = transport.get(
            YouTubeChatApi.API_BASE +
                "/liveStreams?part=snippet,cdn,status&mine=true&maxResults=$capped",
            authHeaders(accessToken)
        ) ?: return YouTubeChatApi.ApiOutcome.TransportFailed
        if (result.code != 200) {
            return YouTubeChatApi.ApiOutcome.Error(
                YouTubeChatApi.parseApiError(result.body, result.code, "liveStreams.list", YouTubeChatApi.transportMetaOf(result))
            )
        }
        val items = JsonLite.parse(result.body)?.arr("items") ?: emptyList()
        return YouTubeChatApi.ApiOutcome.Ok(items.mapNotNull { parseStream(it) })
    }

    /**
     * Create a liveStream (50 units): mints a fresh RTMP ingestion
     * address + stream key.
     *
     * The request declares the encoder's REAL rendition through
     * [CdnProfile] (`cdn.resolution` + `cdn.frameRate` +
     * `cdn.ingestionType`). The deprecated `cdn.format` field is gone:
     * it carried no frame rate and accepted any string, so YouTube
     * could not tell a 1440p60 stream from a 1080p30 one — and a
     * mismatch between declared and encoded output fails silently and
     * late. [profile] is captured up front so the declaration and the
     * encoder ladders cannot drift apart.
     */
    fun insertStream(
        transport: HttpTransport,
        accessToken: String,
        title: String,
        profile: CdnProfile = CdnProfile.of("1080p", 30)
    ): YouTubeChatApi.ApiOutcome<DirectStream?> {
        // Refuse to advertise a rendition the API does not document:
        // a bad declaration is a request error, never something to
        // discover after the encoder is already running.
        if (!profile.valid) {
            return YouTubeChatApi.ApiOutcome.Error(
                YouTubeChatApi.ApiError(
                    400, "invalidIngestProfile",
                    "Refusing to declare an unsupported ingestion profile (" +
                        profile.resolution + "/" + profile.frameRate + ")."
                )
            )
        }
        val body = "{\"snippet\":{\"title\":\"${YouTubeChatApi.jsonEscape(title)}\"}," +
            "\"cdn\":" + profile.toJson() + "}"
        val result = transport.postJson(
            YouTubeChatApi.API_BASE + "/liveStreams?part=snippet,cdn,status",
            authHeaders(accessToken),
            body
        ) ?: return YouTubeChatApi.ApiOutcome.TransportFailed
        if (result.code != 200) {
            return YouTubeChatApi.ApiOutcome.Error(
                YouTubeChatApi.parseApiError(result.body, result.code)
            )
        }
        return YouTubeChatApi.ApiOutcome.Ok(
            parseStream(JsonLite.parse(result.body))
        )
    }

    /**
     * Bind a broadcast to a stream (50 units). Returns the updated
     * broadcast (bound stream id inside contentDetails).
     */
    fun bindBroadcast(
        transport: HttpTransport,
        accessToken: String,
        broadcastId: String,
        streamId: String
    ): YouTubeChatApi.ApiOutcome<DirectBroadcast?> {
        val result = transport.postJson(
            YouTubeChatApi.API_BASE + "/liveBroadcasts/bind" +
                "?id=${YouTubeChatApi.urlEncode(broadcastId)}" +
                "&streamId=${YouTubeChatApi.urlEncode(streamId)}" +
                "&part=snippet,status,contentDetails",
            authHeaders(accessToken),
            "{}"
        ) ?: return YouTubeChatApi.ApiOutcome.TransportFailed
        if (result.code != 200) {
            return YouTubeChatApi.ApiOutcome.Error(
                YouTubeChatApi.parseApiError(result.body, result.code, "liveBroadcasts.bind", YouTubeChatApi.transportMetaOf(result))
            )
        }
        return YouTubeChatApi.ApiOutcome.Ok(
            parseBroadcast(JsonLite.parse(result.body))
        )
    }

    /**
     * Transition a broadcast (50 units): testing → live → complete.
     * Returns the broadcast's reported lifecycle afterwards, or null
     * when the response carries none.
     */
    fun transitionBroadcast(
        transport: HttpTransport,
        accessToken: String,
        broadcastId: String,
        status: String
    ): YouTubeChatApi.ApiOutcome<String?> {
        if (!Transition.isValid(status)) {
            return YouTubeChatApi.ApiOutcome.Error(
                YouTubeChatApi.ApiError(0, "invalid_parameter", "Unknown transition: $status")
            )
        }
        val result = transport.postJson(
            YouTubeChatApi.API_BASE + "/liveBroadcasts/transition" +
                "?broadcastStatus=$status" +
                "&id=${YouTubeChatApi.urlEncode(broadcastId)}" +
                "&part=status",
            authHeaders(accessToken),
            "{}"
        ) ?: return YouTubeChatApi.ApiOutcome.TransportFailed
        if (result.code != 200) {
            return YouTubeChatApi.ApiOutcome.Error(
                YouTubeChatApi.parseApiError(result.body, result.code, "liveBroadcasts.transition", YouTubeChatApi.transportMetaOf(result))
            )
        }
        val lifecycle = JsonLite.parse(result.body)
            ?.obj("status")?.str("lifeCycleStatus")?.ifBlank { null }
        return YouTubeChatApi.ApiOutcome.Ok(lifecycle)
    }

    /**
     * Read one broadcast's current lifecycle + bound stream (1 unit):
     * the ingestion-state monitor.
     *
     * Correctness fix: `liveBroadcasts.list` ALWAYS answers a list
     * envelope (`{items:[…]}`) — even filtered to one id — so the
     * broadcast is `items[0]`. A bare single resource still parses
     * (liberal acceptance for fakes), and an empty `items` reads as
     * null (gone), never as an error.
     */
    fun getBroadcast(
        transport: HttpTransport,
        accessToken: String,
        broadcastId: String
    ): YouTubeChatApi.ApiOutcome<DirectBroadcast?> {
        val result = transport.get(
            YouTubeChatApi.API_BASE + "/liveBroadcasts" +
                "?part=snippet,status,contentDetails" +
                "&id=${YouTubeChatApi.urlEncode(broadcastId)}",
            authHeaders(accessToken)
        ) ?: return YouTubeChatApi.ApiOutcome.TransportFailed
        if (result.code != 200) {
            return YouTubeChatApi.ApiOutcome.Error(
                YouTubeChatApi.parseApiError(result.body, result.code, "liveBroadcasts.get", YouTubeChatApi.transportMetaOf(result))
            )
        }
        return YouTubeChatApi.ApiOutcome.Ok(parseSingleBroadcast(JsonLite.parse(result.body)))
    }

    /**
     * Professional metadata write (videos.update, part=snippet, 50
     * units): title, description, tags and category on the video bound
     * to the broadcast. videos.update REPLACES the whole snippet —
     * omitted mutable fields are cleared and title/categoryId are
     * REQUIRED — so the caller always passes the complete snippet (see
     * [VideoMetadataPlan.snippetFor]).
     */
    fun updateVideoSnippet(
        transport: HttpTransport,
        accessToken: String,
        videoId: String,
        title: String,
        description: String,
        tags: List<String>,
        categoryId: String
    ): YouTubeChatApi.ApiOutcome<String?> {
        val tagsJson = tags.joinToString(",") { "\"${YouTubeChatApi.jsonEscape(it)}\"".trim() }
        val body = "{\"id\":\"${YouTubeChatApi.jsonEscape(videoId)}\"," +
            "\"snippet\":{\"title\":\"${YouTubeChatApi.jsonEscape(title)}\"," +
            "\"description\":\"${YouTubeChatApi.jsonEscape(description)}\"," +
            "\"categoryId\":\"${YouTubeChatApi.jsonEscape(categoryId)}\"," +
            "\"tags\":[$tagsJson]}}"
        val result = transport.putJson(
            YouTubeChatApi.API_BASE + "/videos?part=snippet",
            authHeaders(accessToken),
            body
        ) ?: return YouTubeChatApi.ApiOutcome.TransportFailed
        if (result.code != 200) {
            return YouTubeChatApi.ApiOutcome.Error(
                YouTubeChatApi.parseApiError(result.body, result.code, "videos.update", YouTubeChatApi.transportMetaOf(result))
            )
        }
        return YouTubeChatApi.ApiOutcome.Ok(videoId)
    }

    /**
     * Custom thumbnail upload (thumbnails.set, 50 units): the raw image
     * bytes (JPEG/PNG/GIF, ≤2MB) posted to the media-upload root. The
     * response carries the processed thumbnail item; any non-200 is a
     * parseable API error, never a silent drop.
     */
    fun setThumbnail(
        transport: HttpTransport,
        accessToken: String,
        videoId: String,
        imageBytes: ByteArray,
        contentType: String
    ): YouTubeChatApi.ApiOutcome<String?> {
        if (imageBytes.isEmpty()) {
            return YouTubeChatApi.ApiOutcome.Error(
                YouTubeChatApi.ApiError(0, "invalid_parameter", "Thumbnail bytes are empty.")
            )
        }
        if (imageBytes.size > 2_097_152) {
            return YouTubeChatApi.ApiOutcome.Error(
                YouTubeChatApi.ApiError(0, "invalid_parameter", "Thumbnail exceeds YouTube's 2 MB limit.")
            )
        }
        val result = transport.postRaw(
            YouTubeDirectApi.API_UPLOAD_BASE +
                "/thumbnails/set?videoId=${YouTubeChatApi.urlEncode(videoId)}&uploadType=media",
            authHeaders(accessToken),
            contentType,
            imageBytes
        ) ?: return YouTubeChatApi.ApiOutcome.TransportFailed
        if (result.code != 200) {
            return YouTubeChatApi.ApiOutcome.Error(
                YouTubeChatApi.parseApiError(result.body, result.code, "thumbnails.set", YouTubeChatApi.transportMetaOf(result))
            )
        }
        return YouTubeChatApi.ApiOutcome.Ok(videoId)
    }

    /**
     * P5 session chat binding (1 unit): the liveChatId + lifecycle of
     * the EXACT broadcast this session provisioned — never an
     * independent pick over the channel's broadcast history. Null
     * value = the broadcast is gone (empty `items`); null liveChatId
     * inside a value = chat not attached yet (pre-ingest/testing).
     */
    fun fetchBroadcastChat(
        transport: HttpTransport,
        accessToken: String,
        broadcastId: String
    ): YouTubeChatApi.ApiOutcome<BroadcastChat?> {
        if (broadcastId.isBlank()) {
            return YouTubeChatApi.ApiOutcome.Error(
                YouTubeChatApi.ApiError(0, "invalid_parameter", "Broadcast id is blank.")
            )
        }
        val result = transport.get(
            YouTubeChatApi.API_BASE + "/liveBroadcasts" +
                "?part=snippet,status" +
                "&id=${YouTubeChatApi.urlEncode(broadcastId)}" +
                "&maxResults=1",
            authHeaders(accessToken)
        ) ?: return YouTubeChatApi.ApiOutcome.TransportFailed
        if (result.code != 200) {
            return YouTubeChatApi.ApiOutcome.Error(
                YouTubeChatApi.parseApiError(result.body, result.code, "liveBroadcasts.getChat", YouTubeChatApi.transportMetaOf(result))
            )
        }
        val root = JsonLite.parse(result.body)
        val item = root?.arr("items")?.firstOrNull() ?: root
        val chatId = item?.obj("snippet")?.str("liveChatId")?.ifBlank { null }
        val lifecycle = item?.obj("status")?.str("lifeCycleStatus")?.ifBlank { null }
        if (item == null || (root?.arr("items") != null && root.arr("items").isNullOrEmpty())) {
            return YouTubeChatApi.ApiOutcome.Ok(null)
        }
        return YouTubeChatApi.ApiOutcome.Ok(BroadcastChat(chatId, lifecycle))
    }

    /** One envelope-or-resource parse (null = absent id or empty list). */
    fun parseSingleBroadcast(root: JsonLite.Value?): DirectBroadcast? {
        if (root == null) return null
        val items = root.arr("items")
        if (items != null) {
            val first = items.firstOrNull() ?: return null
            return parseBroadcast(first)
        }
        return parseBroadcast(root)
    }

    /** Parse a liveBroadcast resource (null when the id is missing). */
    fun parseBroadcast(root: JsonLite.Value?): DirectBroadcast? {
        val id = root?.str("id")?.ifBlank { null } ?: return null
        val snippet = root.obj("snippet")
        val status = root.obj("status")
        val details = root.obj("contentDetails")
        val lifecycle = status?.str("lifeCycleStatus")?.ifBlank { null }
        return DirectBroadcast(
            id = id,
            title = snippet?.str("title").orEmpty(),
            description = snippet?.str("description").orEmpty(),
            privacy = status?.str("privacyStatus")?.ifBlank { null } ?: Privacy.PRIVATE,
            lifeCycleStatus = lifecycle,
            boundStreamId = details?.str("boundStreamId")?.ifBlank { null },
            scheduledStart = snippet?.str("scheduledStartTime")?.ifBlank { null },
            streamable = lifecycle == null || lifecycle in STREAMABLE_LIFECYCLES,
            // Unstated (an older broadcast created without
            // contentDetails) reads as YouTube's documented default
            // of false: it needs an explicit transition.
            autoStart = details?.bool("enableAutoStart") ?: false,
            monitorStreamEnabled =
                details?.obj("monitorStream")?.bool("enableMonitorStream") ?: true,
            monitorStreamStated =
                details?.obj("monitorStream")?.bool("enableMonitorStream") != null
        )
    }

    /** Parse a liveStream resource (null when id or ingestion is missing). */
    fun parseStream(root: JsonLite.Value?): DirectStream? {
        val id = root?.str("id")?.ifBlank { null } ?: return null
        val snippet = root.obj("snippet")
        val cdn = root.obj("cdn")
        val declaredResolution = cdn?.str("resolution")?.ifBlank { null }
        val declaredFrameRate = cdn?.str("frameRate")?.ifBlank { null }
        val ingestion = cdn?.obj("ingestionInfo")
        val address = ingestion?.str("ingestionAddress")?.ifBlank { null } ?: return null
        return DirectStream(
            id = id,
            title = snippet?.str("title").orEmpty(),
            ingestionAddress = address,
            backupAddress = ingestion.str("backupIngestionAddress")?.ifBlank { null },
            streamKey = ingestion.str("streamName").orEmpty(),
            streamStatus = root.obj("status")?.str("streamStatus")?.ifBlank { null },
            declaredResolution = declaredResolution,
            declaredFrameRate = declaredFrameRate
        )
    }
}

/**
 * P5 session chat truth: the liveChatId + lifecycle of the exact
 * provisioned broadcast. Null chat id = chat not attached yet
 * (pre-ingest/testing — keep waiting, never guess another chat).
 */
data class BroadcastChat(
    val liveChatId: String?,
    val lifeCycleStatus: String?
)

/** One liveBroadcast resource (selection/creation/binding truth). */
data class DirectBroadcast(
    val id: String,
    val title: String,
    val description: String,
    val privacy: String,
    /** ready/testStarting/testing/liveStarting/live/complete/revoked (null = unstated). */
    val lifeCycleStatus: String?,
    val boundStreamId: String?,
    val scheduledStart: String?,
    /** False only for complete/revoked (a stream can still attach otherwise). */
    val streamable: Boolean,
    /**
     * `contentDetails.enableAutoStart`: does YouTube start this
     * broadcast on ingest by itself? YouTube's documented default is
     * FALSE, so an API-created broadcast without it stays `ready`
     * until an explicit `live` transition. Unstated reads as false.
     */
    val autoStart: Boolean = false,
    /**
     * `contentDetails.monitorStream.enableMonitorStream`: when on,
     * the broadcast must pass through `testing` before `live`.
     * YouTube's documented default is TRUE; unstated reads as true.
     */
    val monitorStreamEnabled: Boolean = true,
    /**
     * Whether the API payload actually STATED a monitor-stream value.
     *
     * The distinction matters: unstated is not the same as "on". A
     * read of a broadcast created before this app sent contentDetails
     * (or any partial payload) must not be treated as YouTube
     * contradicting the request — that would turn an unknown into a
     * fabricated failure. Only an explicit `enableMonitorStream: true`
     * is evidence the requested settings were not applied.
     */
    val monitorStreamStated: Boolean = false
)

/**
 * One liveStream resource. [streamKey] is key material: toString is
 * redacted, and nothing in this file logs request/response bodies.
 */
class DirectStream(
    val id: String,
    val title: String,
    val ingestionAddress: String,
    val backupAddress: String?,
    val streamKey: String,
    val streamStatus: String?,
    /**
     * `cdn.resolution` this stream was created with ("1440p", unset on
     * streams minted before the field existed). Reuse compares it with
     * the session's real profile so a 1080p stream is never silently
     * reused for a 1440p60 session (declared ≠ encoded is a silent,
     * late failure).
     */
    val declaredResolution: String? = null,
    /** `cdn.frameRate` this stream was created with ("60fps"). */
    val declaredFrameRate: String? = null
) {
    override fun toString(): String {
        return "DirectStream(id=$id, title=$title, ingestionAddress=$ingestionAddress, " +
            "backupAddress=$backupAddress, streamKey=<redacted>, streamStatus=$streamStatus)"
    }
}
