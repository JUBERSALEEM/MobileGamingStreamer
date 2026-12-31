package com.jubersaleem.mobilegamingstreamer.destinations

import org.junit.Assert.assertEquals
import org.junit.Test

class RtmpProviderIdentityTest {
    @Test
    fun endpointHostDeterminesProviderInsteadOfEditableName() {
        assertEquals(RtmpProviderIdentity.TWITCH,
            RtmpProviderResolver.fromServerUrl("rtmp://LIVE.TWITCH.TV/app"))
        assertEquals(RtmpProviderIdentity.YOUTUBE,
            RtmpProviderResolver.fromServerUrl("rtmps://a.rtmps.youtube.com:443/live2"))
        assertEquals(RtmpProviderIdentity.KICK,
            RtmpProviderResolver.fromServerUrl("rtmp://ingest.kick.com/live"))
    }

    @Test
    fun supportedProviderHostsAndHostlessYouTubeDirectHaveStableMarks() {
        assertEquals(RtmpProviderIdentity.TIKTOK,
            RtmpProviderResolver.fromServerUrl("rtmp://live.tiktok.com/app"))
        assertEquals(RtmpProviderIdentity.FACEBOOK,
            RtmpProviderResolver.fromServerUrl("rtmps://live-api-s.facebook.com:443/rtmp"))
        assertEquals(RtmpProviderIdentity.INSTAGRAM,
            RtmpProviderResolver.fromServerUrl("rtmps://ingest.instagram.com/live"))
        assertEquals(RtmpProviderIdentity.YOUTUBE,
            RtmpProviderResolver.forDestination(CustomDestinationPolicy.YOUTUBE_ID, null))
    }

    @Test
    fun suffixLookalikesAndUnknownEndpointsUseTheDistinctGenericMark() {
        assertEquals("RT", RtmpProviderIdentity.GENERIC_RTMP.badge)
        assertEquals(RtmpProviderIdentity.GENERIC_RTMP,
            RtmpProviderResolver.fromServerUrl("rtmp://twitch.tv.attacker.example/live"))
        assertEquals(RtmpProviderIdentity.GENERIC_RTMP,
            RtmpProviderResolver.fromServerUrl("rtmp://myyoutube.com/live"))
        assertEquals(RtmpProviderIdentity.GENERIC_RTMP,
            RtmpProviderResolver.fromServerUrl("rtmp://ingest.example.net/live"))
        assertEquals(RtmpProviderIdentity.GENERIC_RTMP,
            RtmpProviderResolver.fromServerUrl("https://live.twitch.tv/app"))
    }

    @Test
    fun eachPersistedDestinationReconstructsItsOwnHostMarkAfterReload() {
        val records = listOf(
            CustomRtmpDestination("youtube-host", "Twitch backup", "rtmps://a.rtmps.youtube.com:443/live2", 10L, 11L),
            CustomRtmpDestination("twitch-host", "Backup RTMP", "rtmp://live.twitch.tv/app", 20L, 21L),
            CustomRtmpDestination("generic-host", "Kick", "rtmp://ingest.example.net/live", 30L, 31L)
        )

        val restored = CustomDestinationCodec.decode(CustomDestinationCodec.encode(records))

        assertEquals(records.map { it.id }, restored.map { it.id })
        assertEquals(records.map { it.serverUrl }, restored.map { it.serverUrl })
        assertEquals(
            listOf(
                RtmpProviderIdentity.YOUTUBE,
                RtmpProviderIdentity.TWITCH,
                RtmpProviderIdentity.GENERIC_RTMP
            ),
            restored.map { RtmpProviderResolver.forDestination(it.id, it.serverUrl) }
        )
    }

    @Test
    fun presetLabelOrIdNeverOverridesHostnameIdentity() {
        assertEquals(RtmpProviderIdentity.YOUTUBE,
            RtmpProviderResolver.fromPresetEndpoint("rtmp://a.rtmp.youtube.com/live2"))
        assertEquals(RtmpProviderIdentity.GENERIC_RTMP,
            RtmpProviderResolver.fromPresetEndpoint(""))
        assertEquals(RtmpProviderIdentity.GENERIC_RTMP,
            RtmpProviderResolver.fromPresetEndpoint("rtmp://ingest.example.net/live"))
        assertEquals(RtmpProviderIdentity.GENERIC_RTMP,
            RtmpProviderResolver.fromPresetEndpoint("https://live.twitch.tv/app"))
        assertEquals(RtmpProviderIdentity.GENERIC_RTMP,
            RtmpProviderResolver.fromServerUrl("rtmp://user:password@live.twitch.tv/app"))
        assertEquals(RtmpProviderIdentity.GENERIC_RTMP,
            RtmpProviderResolver.fromServerUrl("rtmp://live.twitch.tv/app%2fkey"))
        assertEquals(RtmpProviderIdentity.TWITCH,
            RtmpProviderResolver.forDestination("custom-id", "rtmp://live.twitch.tv/app"))
        assertEquals(RtmpProviderIdentity.TWITCH,
            RtmpProviderResolver.fromServerUrl("rtmp://live-tyo.twitch.tv./app"))
        assertEquals(RtmpProviderIdentity.TIKTOK,
            RtmpProviderResolver.fromServerUrl("rtmps://push-rtmp-us-east.tiktokcdn.com:443/live"))
        assertEquals(RtmpProviderIdentity.FACEBOOK,
            RtmpProviderResolver.fromServerUrl("rtmp://live-api-s.facebook.com/rtmp"))
    }

    @Test
    fun malformedAndHostLookalikesStayGenericAfterNormalization() {
        listOf(
            "rtmp://twitch.tv.attacker.example/live",
            "rtmp://twitch.tv../live",
            "rtmp://twitch.tv..attacker.example/live",
            "rtmp://twitchevil.com/live",
            "rtmp://-twitch.tv/live",
            "rtmp://twitch_.tv/live",
            "rtmp://[2001:db8::1]/live",
            "rtmp://live.twitch.tv/live%2fsecret",
            "https://live.twitch.tv/app",
            "not a url",
            null
        ).forEach { endpoint ->
            assertEquals("$endpoint must not claim a provider", RtmpProviderIdentity.GENERIC_RTMP,
                RtmpProviderResolver.fromServerUrl(endpoint))
        }
    }
}
