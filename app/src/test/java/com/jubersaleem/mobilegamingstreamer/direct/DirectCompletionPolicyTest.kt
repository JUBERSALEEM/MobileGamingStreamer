package com.jubersaleem.mobilegamingstreamer.direct

import org.junit.Assert.assertEquals
import org.junit.Test

class DirectCompletionPolicyTest {
    @Test fun scheduledBroadcastIsNotCompletedAsThoughItWereLive() {
        listOf("created", "ready").forEach {
            assertEquals(DirectCompletionPolicy.Action.NOT_ON_AIR, DirectCompletionPolicy.action(it))
        }
    }
    @Test fun alreadyEndedIsIdempotent() {
        listOf("complete", "revoked").forEach {
            assertEquals(DirectCompletionPolicy.Action.ALREADY_ENDED, DirectCompletionPolicy.action(it))
        }
    }
    @Test fun onlyOnAirStatesRequestCompletion() {
        listOf("testing", "live").forEach {
            assertEquals(DirectCompletionPolicy.Action.REQUEST_COMPLETE, DirectCompletionPolicy.action(it))
        }
    }
    @Test fun missingAndTransitionalStatesAreNotGuessed() {
        listOf(null, "", "testStarting", "liveStarting", "unknown").forEach {
            assertEquals(DirectCompletionPolicy.Action.WAIT, DirectCompletionPolicy.action(it))
        }
    }
}
