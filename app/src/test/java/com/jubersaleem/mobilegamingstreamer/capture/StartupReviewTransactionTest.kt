package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.BroadcastMetadata
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StartupReviewTransactionTest {
    private val profile = DestinationProfile(quality = "720p", fps = 30, sceneId = "scene-a")

    private fun inputs(): StartupReviewInputs = StartupReviewInputs(
        outputs = listOf(StartupReviewOutputInput(
            id = "output-a",
            label = "Primary",
            saved = profile,
            requested = profile,
            sceneFingerprint = StartupReviewTransactionPolicy.sceneFingerprint("scene revision one")
        )),
        streamingMode = StreamingMode.AUTO.name,
        sessionSettings = StartupSessionSettings("BALANCED", 2, "STANDARD", "default", "AUTO"),
        broadcastMetadata = BroadcastMetadata(title = "Reviewed title", description = "Description"),
        directTitle = "Reviewed title",
        directPrivacy = "public",
        endpointFingerprints = mapOf(
            "output-a" to StartupReviewTransactionPolicy.endpointFingerprint(
                "output-a", "rtmp://server.example/live/very-private-stream-key"
            )
        ),
        preflightConditions = StartupPreflightConditions(estimatedUploadBps = 5_000_000),
        encoderEvidenceGeneration = 8L,
        uploadEvidenceState = "COMPLETE:MEASURED",
        uploadEvidenceRateBps = 6_000_000,
        uploadEvidenceNetworkIdentity = 71L,
        uploadEvidenceNetworkGeneration = 9L,
        uploadEvidenceMeasuredAtElapsedMs = 10_000L,
        uploadEvidenceBytesSent = StartupUploadCapacityPolicy.MAX_TOTAL_BYTES,
        uploadEvidenceSampleCount = StartupUploadCapacityPolicy.SAMPLE_COUNT,
        currentNetworkIdentity = 71L,
        currentNetworkGeneration = 9L,
        currentNetworkState = "VALIDATED|metered=true|internet=true|validated=true|captive=false|notMetered=false|transport=CELLULAR"
    )

    private fun report(): StreamingSelectionReport = StreamingSelectionReport(
        selections = listOf(StreamingSelection(
            destinationId = "output-a",
            label = "Primary",
            mode = StreamingMode.AUTO,
            requested = profile,
            selected = profile,
            requestedText = "720p30",
            selectedText = "720p30",
            state = CapabilityState.SUPPORTED,
            reason = "Advertised"
        )),
        concurrency = null,
        concurrencyReason = null,
        iframeSeconds = 2
    )

    private fun routed(): DestinationRouting.Routed = DestinationRouting.route(listOf(
        DestinationRouting.Requested("output-a", "Primary", profile, endpointConfigured = true)
    ))

    @Test fun reviewIsCurrentOnlyForIdenticalInputsAndWithinMonotonicLifetime() {
        val now = 10_000L
        val current = inputs()
        val transaction = StartupReviewTransactionPolicy.create(current, report(), routed(), now)

        assertTrue(StartupReviewTransactionPolicy.isCurrent(transaction, current, now))
        assertTrue(StartupReviewTransactionPolicy.isCurrent(
            transaction, current, now + StartupReviewTransactionPolicy.MAX_REVIEW_AGE_MS
        ))
        assertFalse(StartupReviewTransactionPolicy.isCurrent(
            transaction, current, now + StartupReviewTransactionPolicy.MAX_REVIEW_AGE_MS + 1L
        ))
        assertFalse(StartupReviewTransactionPolicy.isCurrent(transaction, current, now - 1L))
    }

    @Test fun selectionInputsAndPublicationMetadataChangesInvalidateConsent() {
        val current = inputs()
        val transaction = StartupReviewTransactionPolicy.create(current, report(), routed(), 10_000L)
        val output = current.outputs.single()
        val changes = listOf(
            current.copy(streamingMode = StreamingMode.CUSTOM.name),
            current.copy(sessionSettings = current.sessionSettings.copy(audioMode = "MIC")),
            current.copy(broadcastMetadata = current.broadcastMetadata.copy(title = "Changed title")),
            current.copy(directTitle = "Different title"),
            current.copy(directPrivacy = "private"),
            current.copy(outputs = listOf(output.copy(saved = profile.copy(fps = 60)))),
            current.copy(outputs = listOf(output.copy(requested = profile.copy(quality = "1440p")))),
            current.copy(outputs = listOf(output.copy(sceneFingerprint = "different-scene"))),
            current.copy(endpointFingerprints = mapOf("output-a" to "different-endpoint-fingerprint"))
        )

        changes.forEach { changed ->
            assertFalse(StartupReviewTransactionPolicy.isCurrent(transaction, changed, 10_001L))
        }
    }

    @Test fun volatileDeviceNetworkAndEvidenceDriftDoesNotInvalidateConsent() {
        val current = inputs()
        val transaction = StartupReviewTransactionPolicy.create(current, report(), routed(), 10_000L)
        val drift = current.copy(
            preflightConditions = current.preflightConditions.copy(
                thermalStatus = 3, batteryTempDeciC = 465, availMemoryBytes = 900_000_000L),
            encoderEvidenceGeneration = current.encoderEvidenceGeneration + 1L,
            uploadEvidenceState = "CHECKING:NONE",
            uploadEvidenceRateBps = 4_000_000,
            uploadEvidenceNetworkIdentity = 72L,
            uploadEvidenceNetworkGeneration = 10L,
            uploadEvidenceMeasuredAtElapsedMs = 19_000L,
            uploadEvidenceBytesSent = 12,
            uploadEvidenceSampleCount = 1,
            currentNetworkIdentity = 72L,
            currentNetworkGeneration = 10L,
            currentNetworkState = "INTERNET_UNVALIDATED"
        )
        assertTrue(StartupReviewTransactionPolicy.isCurrent(transaction, drift, 20_000L))
    }

    @Test fun authWaitExtendsReviewAndRebaseRequiresIdenticalConsent() {
        val createdAt = 10_000L
        val current = inputs()
        val transaction = StartupReviewTransactionPolicy.create(current, report(), routed(), createdAt)
        val afterSignIn = createdAt + StartupReviewTransactionPolicy.MAX_AUTH_WAIT_REVIEW_AGE_MS
        assertFalse(StartupReviewTransactionPolicy.isCurrent(transaction, current, afterSignIn))
        assertTrue(StartupReviewTransactionPolicy.isCurrent(
            transaction, current, afterSignIn,
            StartupReviewTransactionPolicy.MAX_AUTH_WAIT_REVIEW_AGE_MS))
        assertFalse(StartupReviewTransactionPolicy.isCurrent(
            transaction, current, afterSignIn + 1L,
            StartupReviewTransactionPolicy.MAX_AUTH_WAIT_REVIEW_AGE_MS))

        val evidenceDrift = current.copy(preflightConditions = current.preflightConditions.copy(batteryTempDeciC = 470))
        val rebased = StartupReviewTransactionPolicy.rebaseAfterAuth(transaction, evidenceDrift, afterSignIn)
        assertNotNull(rebased)
        assertEquals(afterSignIn, rebased!!.createdAtElapsedMs)
        assertTrue(StartupReviewTransactionPolicy.isCurrent(rebased, current, afterSignIn + 25_000L))
        assertFalse(StartupReviewTransactionPolicy.isCurrent(rebased, current, afterSignIn + 30_001L))

        val changedPlan = current.copy(endpointFingerprints = mapOf("output-a" to "different-endpoint-fingerprint"))
        assertNull(StartupReviewTransactionPolicy.rebaseAfterAuth(transaction, changedPlan, afterSignIn))
    }

    @Test fun endpointAndSceneFingerprintsAreOpaqueAndChangeWhenTheirInputsChange() {
        val endpoint = "rtmp://server.example/live/very-private-stream-key"
        val endpointFingerprint = StartupReviewTransactionPolicy.endpointFingerprint("output-a", endpoint)
        assertNotEquals(endpoint, endpointFingerprint)
        assertFalse(endpointFingerprint.contains("very-private-stream-key"))
        assertNotEquals(endpointFingerprint,
            StartupReviewTransactionPolicy.endpointFingerprint("output-a", endpoint + "-changed"))
        assertNotEquals(
            StartupReviewTransactionPolicy.sceneFingerprint("scene revision one"),
            StartupReviewTransactionPolicy.sceneFingerprint("scene revision two")
        )
    }

    @Test fun transactionFreezesItsReportAndRouteCollections() {
        val outputRows = inputs().outputs.toMutableList()
        val selections = report().selections.toMutableList()
        val bound = routed().bound.toMutableList()
        val transaction = StartupReviewTransactionPolicy.create(
            inputs().copy(outputs = outputRows),
            report().copy(selections = selections),
            routed().copy(bound = bound),
            1L
        )

        outputRows.clear()
        selections.clear()
        bound.clear()
        assertEquals(listOf("output-a"), transaction.report.selections.map { it.destinationId })
        assertEquals(listOf("output-a"), transaction.routed.bound.map { it.destinationId })
        assertEquals(mapOf("output-a" to profile), transaction.selectedProfiles)
        assertEquals(mapOf("output-a" to profile), transaction.requestedProfiles)
        assertTrue(transaction.transactionFingerprint.isNotBlank())
        assertTrue(runCatching { (transaction.report.selections as MutableList<*>).clear() }.isFailure)
        assertTrue(runCatching { (transaction.routed.bound as MutableList<*>).clear() }.isFailure)
    }
}
