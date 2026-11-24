package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.HttpTransport
import com.jubersaleem.mobilegamingstreamer.chat.YouTubeChatApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `liveStreams.insert` cdn declaration (prompt §3.2).
 *
 * The app used to send the DEPRECATED `cdn.format` string. That field
 * accepts any value and carries no frame rate, so YouTube could not
 * tell a 1440p60 stream from a 1080p30 one — and because the old mock
 * answered 200 to every body, no test ever noticed. These pins assert
 * the exact request body for every profile the app can select, and
 * that a legacy or incomplete declaration is refused rather than
 * silently accepted.
 */
class CdnProfileTest {

    private class RecordingTransport(
        var response: (String) -> HttpTransport.Result = {
            HttpTransport.Result(
                200,
                "{\"id\":\"s1\",\"snippet\":{\"title\":\"T\"},\"cdn\":{" +
                    "\"ingestionInfo\":{\"ingestionAddress\":\"rtmp://a.rtmp.youtube.com/live2\"," +
                    "\"streamName\":\"k\"}}}"
            )
        }
    ) : HttpTransport {
        val bodies = mutableListOf<String>()
        var lastUrl: String = ""
        override fun wallMs(): Long = System.currentTimeMillis()
        override fun get(url: String, headers: Map<String, String>): HttpTransport.Result? =
            HttpTransport.Result(404, "{}")

        override fun postForm(url: String, fields: Map<String, String>): HttpTransport.Result? =
            null

        override fun postJson(
            url: String,
            headers: Map<String, String>,
            body: String
        ): HttpTransport.Result? {
            lastUrl = url
            bodies += body
            return response(body)
        }
    }

    // ---- the profile table itself -------------------------------------

    @Test
    fun profileTableMatchesTheDocumentedValues() {
        assertEquals(
            listOf("1440p", "1080p", "720p", "480p", "360p", "240p"),
            CdnProfile.RESOLUTIONS
        )
        assertEquals(listOf("60fps", "30fps"), CdnProfile.FRAME_RATES)
        assertEquals("rtmp", CdnProfile.INGESTION_TYPE_RTMP)
    }

    @Test
    fun frameRateSnapsToTheDocumentedLadder() {
        // Everything the app can select lands on 30 or 60.
        assertEquals("30fps", CdnProfile.frameRateOf(30))
        assertEquals("60fps", CdnProfile.frameRateOf(60))
        // Off-ladder inputs snap rather than inventing a value.
        assertEquals("30fps", CdnProfile.frameRateOf(24))
        assertEquals("30fps", CdnProfile.frameRateOf(0))
        assertEquals("60fps", CdnProfile.frameRateOf(120))
    }

    @Test
    fun everySelectableComboDeclaresItself() {
        // The app's selectable matrix (VideoCapabilityGate): 720p/1080p/1440p
        // at 30 and 60. Every one must produce a VALID declaration whose
        // resolution and frame rate are exactly what was selected.
        for (quality in listOf("720p", "1080p", "1440p")) {
            for (fps in listOf(30, 60)) {
                val profile = CdnProfile.of(quality, fps)
                assertTrue("$quality@$fps must be valid: $profile", profile.valid)
                assertEquals(quality, profile.resolution)
                assertEquals(if (fps == 60) "60fps" else "30fps", profile.frameRate)
            }
        }
    }

    @Test
    fun invalidProfilesAreRejectedNotCoerced() {
        assertFalse(CdnProfile("4k", "60fps").valid)
        assertFalse(CdnProfile("1440p", "24fps").valid)
        assertFalse(CdnProfile("1440p", "60fps", ingestionType = "rtsp").valid)
    }

    @Test
    fun encodeDecodeRoundTripsAndDegradesSafely() {
        val profile = CdnProfile.of("1440p", 60)
        assertEquals(profile, CdnProfile.decode(CdnProfile.encode(profile)))
        // Garbage never throws and never invents a declaration.
        val fallback = CdnProfile.of("1080p", 30)
        assertEquals(fallback, CdnProfile.decode(null))
        assertEquals(fallback, CdnProfile.decode(""))
        assertEquals(fallback, CdnProfile.decode("nonsense"))
        assertEquals(fallback, CdnProfile.decode("4k|60fps"))
    }

    // ---- the exact request body --------------------------------------

    @Test
    fun insertSendsResolutionFrameRateAndIngestionType() {
        val transport = RecordingTransport()
        YouTubeDirectApi.insertStream(
            transport, "tok", "Title", CdnProfile.of("1440p", 60)
        )
        val body = transport.bodies.single()
        assertTrue("must send resolution: $body", body.contains("\"resolution\":\"1440p\""))
        assertTrue("must send frameRate: $body", body.contains("\"frameRate\":\"60fps\""))
        assertTrue("must send ingestionType: $body", body.contains("\"ingestionType\":\"rtmp\""))
        assertTrue("must keep the snippet title: $body", body.contains("\"title\":\"Title\""))
    }

    @Test
    fun insertNeverSendsTheDeprecatedFormatField() {
        val transport = RecordingTransport()
        for (quality in listOf("720p", "1080p", "1440p")) {
            for (fps in listOf(30, 60)) {
                transport.bodies.clear()
                YouTubeDirectApi.insertStream(
                    transport, "tok", "T", CdnProfile.of(quality, fps)
                )
                val body = transport.bodies.single()
                assertFalse(
                    "deprecated cdn.format must be absent: $body",
                    body.contains("\"format\"")
                )
            }
        }
    }

    @Test
    fun insertDeclaresTheProfileItWasGivenNotADefault() {
        // The whole point: 1440p60 must be declared as 1440p60, never
        // silently downgraded to the app default.
        val transport = RecordingTransport()
        YouTubeDirectApi.insertStream(transport, "tok", "T", CdnProfile.of("1440p", 60))
        val body = transport.bodies.single()
        assertTrue(body.contains("1440p"))
        assertTrue(body.contains("60fps"))
        assertFalse("must not declare the 1080p default", body.contains("1080p"))
    }

    @Test
    fun insertRefusesAnUndocumentedProfileBeforeTheNetwork() {
        val transport = RecordingTransport()
        val outcome = YouTubeDirectApi.insertStream(
            transport, "tok", "T",
            CdnProfile(resolution = "4k", frameRate = "60fps")
        )
        assertTrue(outcome is YouTubeChatApi.ApiOutcome.Error)
        val error = (outcome as YouTubeChatApi.ApiOutcome.Error).error
        assertEquals("invalidIngestProfile", error.reason)
        assertEquals("must fail before spending 50 quota units", 0, transport.bodies.size)
    }

    @Test
    fun insertStillHitsTheStreamsEndpoint() {
        val transport = RecordingTransport()
        YouTubeDirectApi.insertStream(transport, "tok", "T", CdnProfile.of("1080p", 30))
        assertTrue(transport.lastUrl.contains("/liveStreams"))
        assertTrue(transport.lastUrl.contains("part=snippet,cdn,status"))
    }

    // ---- provisioning carries the declaration -------------------------

    @Test
    fun provisioningSendsTheCallersProfileAndRecordsIt() {
        val transport = RecordingTransport { body ->
            when {
                body.contains("\"cdn\"") -> HttpTransport.Result(
                    200,
                    "{\"id\":\"st1\",\"snippet\":{\"title\":\"T\"},\"cdn\":{" +
                        "\"ingestionInfo\":{\"ingestionAddress\":\"rtmp://x/live\"," +
                        "\"streamName\":\"kk\"}}}"
                )
                else -> HttpTransport.Result(
                    200,
                    "{\"id\":\"bc1\",\"snippet\":{\"title\":\"B\"},\"status\":{" +
                        "\"lifeCycleStatus\":\"ready\",\"privacyStatus\":\"private\"}," +
                        "\"contentDetails\":{\"boundStreamId\":\"st1\"}}"
                )
            }
        }
        // Also answer the two list calls provisioning makes first.
        val fake = object : HttpTransport {
            override fun wallMs(): Long = System.currentTimeMillis()
            override fun get(url: String, headers: Map<String, String>): HttpTransport.Result? =
                HttpTransport.Result(200, "{\"items\":[]}")

            override fun postForm(url: String, fields: Map<String, String>): HttpTransport.Result? =
                null

            override fun postJson(
                url: String,
                headers: Map<String, String>,
                body: String
            ): HttpTransport.Result? = transport.postJson(url, headers, body)
        }
        val outcome = DirectProvisioning.provision(
            transport = fake,
            accessToken = "tok",
            title = "Session",
            privacy = "private",
            scheduledStartIso = "2026-01-01T00:00:00Z",
            profile = CdnProfile.of("1440p", 60)
        ) { true }

        assertTrue("expected Ok, got $outcome", outcome is DirectProvisioning.Outcome.Ok)
        val provisioned = (outcome as DirectProvisioning.Outcome.Ok).provisioned
        assertEquals("1440p", provisioned.declaredProfile?.resolution)
        assertEquals("60fps", provisioned.declaredProfile?.frameRate)
        // And the wire actually carried it.
        val streamBody = transport.bodies.firstOrNull { it.contains("\"cdn\"") }
        assertNotNull("stream insert must have happened", streamBody)
        assertTrue(streamBody!!.contains("\"resolution\":\"1440p\""))
        assertTrue(streamBody.contains("\"frameRate\":\"60fps\""))
    }

    // ---- profile-aware stream reuse -----------------------------------

    private fun stream(
        status: String? = "inactive",
        resolution: String? = null,
        frameRate: String? = null
    ) = DirectStream(
        id = "st", title = "t",
        ingestionAddress = "rtmp://x/live", backupAddress = null,
        streamKey = "k", streamStatus = status,
        declaredResolution = resolution, declaredFrameRate = frameRate
    )

    @Test
    fun reuseAcceptsAMatchingDeclaration() {
        assertTrue(
            DirectProvisioning.isReusableStream(
                stream(resolution = "1440p", frameRate = "60fps"),
                CdnProfile.of("1440p", 60)
            )
        )
    }

    @Test
    fun reuseRejectsAConflictingResolution() {
        // A 1080p stream must not serve a 1440p session.
        assertFalse(
            DirectProvisioning.isReusableStream(
                stream(resolution = "1080p", frameRate = "30fps"),
                CdnProfile.of("1440p", 60)
            )
        )
    }

    @Test
    fun reuseRejectsAConflictingFrameRate() {
        assertFalse(
            DirectProvisioning.isReusableStream(
                stream(resolution = "1080p", frameRate = "30fps"),
                CdnProfile.of("1080p", 60)
            )
        )
    }

    @Test
    fun reuseKeepsAnUnstatedDeclarationReusable() {
        // Streams minted before the field existed carry no declaration;
        // that is unknown, not contradictory, and replacing one would
        // cost 50 quota units for nothing.
        assertTrue(
            DirectProvisioning.isReusableStream(stream(), CdnProfile.of("1440p", 60))
        )
    }

    @Test
    fun reuseStillRejectsBusyOrBrokenStreams() {
        assertFalse(
            DirectProvisioning.isReusableStream(
                stream(status = "active"), CdnProfile.of("1080p", 30)
            )
        )
        assertFalse(
            DirectProvisioning.isReusableStream(
                stream(status = "error"), CdnProfile.of("1080p", 30)
            )
        )
    }

    @Test
    fun reuseWithoutAProfileKeepsTheHistoricalBehaviour() {
        // Existing callers/tests pass no profile: status/address rules only.
        assertTrue(DirectProvisioning.isReusableStream(stream(resolution = "720p")))
    }

    @Test
    fun reusedStreamIsNotMisreportedAsCarryingThisSessionsProfile() {
        // A reused stream keeps whatever declaration it was created
        // with; claiming otherwise would be a false statement about
        // what YouTube was told for THIS session.
        val reused = object : HttpTransport {
            override fun wallMs(): Long = System.currentTimeMillis()
            override fun get(url: String, headers: Map<String, String>): HttpTransport.Result? {
                return when {
                    url.contains("/liveStreams") -> HttpTransport.Result(
                        200,
                        "{\"items\":[{\"id\":\"st-old\",\"snippet\":{\"title\":\"old\"}," +
                            "\"cdn\":{\"ingestionInfo\":{" +
                            "\"ingestionAddress\":\"rtmp://x/live\",\"streamName\":\"kk\"}}," +
                            "\"status\":{\"streamStatus\":\"inactive\"}}]}"
                    )
                    else -> HttpTransport.Result(200, "{\"items\":[]}")
                }
            }

            override fun postForm(url: String, fields: Map<String, String>): HttpTransport.Result? =
                null

            override fun postJson(
                url: String,
                headers: Map<String, String>,
                body: String
            ): HttpTransport.Result? = HttpTransport.Result(
                200,
                // Go-live-now contentDetails: insertBroadcast rejects a
                // stored monitor stream (the service only ever requests
                // the LIVE transition, so it could never go live).
                "{\"id\":\"bc1\",\"snippet\":{\"title\":\"B\"},\"status\":{" +
                    "\"lifeCycleStatus\":\"ready\"}," +
                    "\"contentDetails\":{\"enableAutoStart\":true," +
                    "\"monitorStream\":{\"enableMonitorStream\":false}} }"
            )
        }
        val outcome = DirectProvisioning.provision(
            transport = reused,
            accessToken = "tok",
            title = "S",
            privacy = "private",
            scheduledStartIso = "2026-01-01T00:00:00Z",
            profile = CdnProfile.of("1440p", 60)
        ) { true }
        val ok = outcome as DirectProvisioning.Outcome.Ok
        assertTrue("stream should have been reused", ok.provisioned.reused)
        assertEquals(null, ok.provisioned.declaredProfile)
    }
}
