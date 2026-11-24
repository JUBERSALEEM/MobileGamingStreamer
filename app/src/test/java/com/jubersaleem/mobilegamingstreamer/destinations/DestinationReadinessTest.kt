package com.jubersaleem.mobilegamingstreamer.destinations

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationReadiness.Connection
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationReadiness.EndpointState
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationReadiness.Platform
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationReadiness.Readiness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 4 acceptance: the three states that must never be conflated
 * (connected / enabled / selected) and the rule that the UI may not claim
 * a connection it cannot substantiate.
 */
class DestinationReadinessTest {

    // ---- no false "connected" -------------------------------------

    @Test
    fun aCheckingAccountIsNeverPresentedAsConnected() {
        val readiness = DestinationReadiness.youTube(
            connection = Connection.CHECKING,
            hasChannel = true,
            enabled = true
        )
        assertFalse(readiness.claimsConnected())
        assertFalse(readiness.isSelectable())
        assertTrue(readiness is Readiness.NeedsAttention)
    }

    @Test
    fun aRestoredButUnverifiedAccountIsNotTreatedAsConnected() {
        // Restored from disk last launch: not evidence of anything now.
        val readiness = DestinationReadiness.youTube(
            connection = Connection.UNVERIFIED,
            hasChannel = true,
            enabled = true
        )
        assertFalse("disk state is not proof of connection", readiness.claimsConnected())
        assertFalse(DestinationReadiness.isStreamable(readiness))
        val message = (readiness as Readiness.NeedsAttention).reason
        assertTrue(message.contains("Reconnect"))
    }

    @Test
    fun aDisconnectedAccountExplainsWhereToFixIt() {
        val readiness = DestinationReadiness.youTube(
            connection = Connection.DISCONNECTED,
            hasChannel = true,
            enabled = true
        )
        assertFalse(readiness.isSelectable())
        assertTrue((readiness as Readiness.NeedsAttention).reason.contains("Settings"))
    }

    @Test
    fun aConnectedAccountWithoutAChannelIsNotReadyBecauseBroadcastsWouldFail() {
        val readiness = DestinationReadiness.youTube(
            connection = Connection.CONNECTED,
            hasChannel = false,
            enabled = true
        )
        assertFalse(readiness.isSelectable())
        assertTrue((readiness as Readiness.NeedsAttention).reason.contains("channel"))
    }

    @Test
    fun aVerifiedAccountWithAChannelAndTheSwitchOnIsReady() {
        val readiness = DestinationReadiness.youTube(
            connection = Connection.CONNECTED,
            hasChannel = true,
            enabled = true
        )
        assertTrue(readiness.isSelectable())
        assertTrue(readiness.claimsConnected())
        assertTrue(DestinationReadiness.isStreamable(readiness))
    }

    // ---- connected and enabled are different questions -----------

    @Test
    fun aConnectedButSwitchedOffDestinationIsReadyYetNotStreamable() {
        val readiness = DestinationReadiness.youTube(
            connection = Connection.CONNECTED,
            hasChannel = true,
            enabled = false
        )
        assertTrue("the connection is real", readiness.isSelectable())
        assertFalse("but it is switched off", DestinationReadiness.isStreamable(readiness))
    }

    // ---- RTMP endpoint validity ----------------------------------

    @Test
    fun everyIncompleteEndpointHasItsOwnActionableReason() {
        val missing = DestinationReadiness.rtmp(EndpointState.MISSING, enabled = true)
        val invalid = DestinationReadiness.rtmp(EndpointState.INVALID, enabled = true)
        val noKey = DestinationReadiness.rtmp(EndpointState.NO_KEY, enabled = true)

        for (readiness in listOf(missing, invalid, noKey)) {
            assertFalse(readiness.isSelectable())
            assertTrue(readiness is Readiness.NeedsAttention)
        }
        assertTrue((missing as Readiness.NeedsAttention).reason.contains("server URL"))
        assertTrue((invalid as Readiness.NeedsAttention).reason.contains("valid"))
        assertTrue((noKey as Readiness.NeedsAttention).reason.contains("stream key"))
    }

    @Test
    fun noEndpointReasonEverContainsAStreamKeyOrUrl() {
        val all = listOf(
            EndpointState.MISSING,
            EndpointState.INVALID,
            EndpointState.NO_KEY,
            EndpointState.VALID
        ).map { DestinationReadiness.rtmp(it, enabled = false) }

        for (readiness in all) {
            val text = (readiness as? Readiness.NeedsAttention)?.reason.orEmpty()
            assertFalse("no URL", text.contains("rtmp://"))
            assertFalse("no key material", text.contains("key="))
        }
    }

    @Test
    fun aValidEndpointWithTheSwitchOnIsStreamable() {
        val readiness = DestinationReadiness.rtmp(EndpointState.VALID, enabled = true)
        assertTrue(DestinationReadiness.isStreamable(readiness))
    }

    @Test
    fun aValidEndpointWithTheSwitchOffIsNotStreamable() {
        val readiness = DestinationReadiness.rtmp(EndpointState.VALID, enabled = false)
        assertFalse(DestinationReadiness.isStreamable(readiness))
    }

    // ---- Facebook and Twitch -------------------------------------

    @Test
    fun facebookAndTwitchAreShownButNeverUsable() {
        for (platform in listOf(Platform.FACEBOOK, Platform.TWITCH)) {
            val readiness = DestinationReadiness.comingSoon(platform)
            assertTrue(readiness is Readiness.ComingSoon)
            val comingSoon = readiness as Readiness.ComingSoon
            assertFalse("toggle must be disabled", comingSoon.toggleAvailable)
            assertFalse("toggle must be OFF", comingSoon.isEnabled)
            assertFalse("must never be selectable", readiness.isSelectable())
            assertFalse("must never claim connected", readiness.claimsConnected())
            assertFalse("toggle not interactive", readiness.toggleInteractive())
            assertEquals(platform.displayName, comingSoon.platform.displayName)
        }
    }

    @Test
    fun youtubeAndRtmpAreTheImplementedPlatforms() {
        assertTrue(Platform.YOUTUBE.isImplemented)
        assertTrue(Platform.RTMP.isImplemented)
        assertFalse(Platform.FACEBOOK.isImplemented)
        assertFalse(Platform.TWITCH.isImplemented)
    }

    // ---- the selection gate --------------------------------------

    @Test
    fun aSelectionContainingAComingSoonPlatformIsRefusedNotSilentlyTrimmed() {
        val gate = DestinationReadiness.gateSelection(
            listOf(
                "youtube" to DestinationReadiness.youTube(Connection.CONNECTED, true, true),
                "twitch" to DestinationReadiness.comingSoon(Platform.TWITCH)
            )
        )
        assertTrue(gate.hasRefusals)
        assertFalse("must not quietly stream to fewer places", gate.canStart)
        assertEquals(listOf("youtube"), gate.streamable)
        assertTrue(gate.refusalMessage()!!.contains("coming soon"))
    }

    @Test
    fun aFullyUsableSelectionStarts() {
        val gate = DestinationReadiness.gateSelection(
            listOf(
                "youtube" to DestinationReadiness.youTube(Connection.CONNECTED, true, true),
                "default" to DestinationReadiness.rtmp(EndpointState.VALID, true)
            )
        )
        assertFalse(gate.hasRefusals)
        assertTrue(gate.canStart)
        assertEquals(2, gate.streamable.size)
        assertEquals(null, gate.refusalMessage())
    }

    @Test
    fun anEmptySelectionCannotStart() {
        val gate = DestinationReadiness.gateSelection(emptyList())
        assertTrue(gate.isEmpty)
        assertFalse("nothing to stream to", gate.canStart)
    }

    @Test
    fun aSelectionOfOnlySwitchedOffDestinationsCannotStart() {
        val gate = DestinationReadiness.gateSelection(
            listOf(
                "youtube" to DestinationReadiness.youTube(Connection.CONNECTED, true, false),
                "default" to DestinationReadiness.rtmp(EndpointState.VALID, false)
            )
        )
        assertTrue(gate.isEmpty)
        assertFalse(gate.canStart)
        assertTrue(gate.hasRefusals)
        assertEquals(2, gate.refused.size)
        assertTrue(gate.refusalMessage()!!.contains("turned off"))
    }

    @Test
    fun everyRefusalCarriesAReasonTheUserCanActOn() {
        val gate = DestinationReadiness.gateSelection(
            listOf(
                "a" to DestinationReadiness.youTube(Connection.CHECKING, true, true),
                "b" to DestinationReadiness.rtmp(EndpointState.INVALID, true),
                "c" to DestinationReadiness.comingSoon(Platform.FACEBOOK),
                "d" to DestinationReadiness.youTube(Connection.DISCONNECTED, true, true)
            )
        )
        assertEquals(4, gate.refused.size)
        for ((_, reason) in gate.refused) {
            assertNotNull(reason)
            assertTrue("reason must be non-empty", reason.isNotBlank())
            assertFalse("no URL leaks", reason.contains("rtmp://"))
            assertFalse("no key leaks", reason.contains("key="))
        }
    }

    // ---- adapter from the existing account-link model -------------

    @Test
    fun onlyAVerifiedLinkStatusBecomesConnected() {
        val status = com.jubersaleem.mobilegamingstreamer.studio.accounts.AccountLinkStatus
        assertEquals(
            Connection.CONNECTED,
            DestinationReadiness.connectionFromLinkStatus(status.CONNECTED)
        )
        assertEquals(
            Connection.DISCONNECTED,
            DestinationReadiness.connectionFromLinkStatus(status.NOT_CONNECTED)
        )
    }

    @Test
    fun signedInWithoutAChannelCountsAsConnectedSoTheUserIsNotSentToSignInAgain() {
        // Re-authenticating would change nothing; the channel is the fix.
        // The channel problem is reported by youTube(hasChannel = false).
        assertEquals(
            Connection.CONNECTED,
            DestinationReadiness.connectionFromLinkStatus(
                com.jubersaleem.mobilegamingstreamer.studio.accounts.AccountLinkStatus.NO_CHANNEL
            )
        )
        val readiness = DestinationReadiness.youTube(
            connection = Connection.CONNECTED,
            hasChannel = false,
            enabled = true
        )
        assertFalse(readiness.isSelectable())
        assertTrue((readiness as Readiness.NeedsAttention).reason.contains("channel"))
    }

    @Test
    fun anErrorOrAuthStateNeverBecomesConnected() {
        val status = com.jubersaleem.mobilegamingstreamer.studio.accounts.AccountLinkStatus
        for (source in listOf(
            status.AUTH_REQUIRED,
            status.CONFIG_REQUIRED,
            status.CONNECTION_ERROR
        )) {
            val mapped = DestinationReadiness.connectionFromLinkStatus(source)
            assertEquals(Connection.UNVERIFIED, mapped)
            assertFalse("$source must not look connected", mapped.isConfirmedConnected())
        }
    }

    @Test
    fun inFlightStatesMapToChecking() {
        val status = com.jubersaleem.mobilegamingstreamer.studio.accounts.AccountLinkStatus
        assertEquals(
            Connection.CHECKING,
            DestinationReadiness.connectionFromLinkStatus(status.CONNECTING)
        )
        assertEquals(
            Connection.CHECKING,
            DestinationReadiness.connectionFromLinkStatus(status.RECONNECTING)
        )
    }
}
