package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.BroadcastMetadata
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Non-secret identity of one destination as shown in the pre-publication review. */
internal data class StartupReviewOutputInput(
    val id: String,
    val label: String,
    val saved: DestinationProfile,
    val requested: DestinationProfile,
    /** Process-local keyed fingerprint of the assigned scene, not scene contents. */
    val sceneFingerprint: String
)

/**
 * Every input that can change what the consent dialog means. Stream endpoints and
 * scene contents are represented only by process-local keyed fingerprints; raw endpoint
 * text, keys, and scene contents are never retained by [StartupReviewTransaction].
 */
internal data class StartupReviewInputs(
    val outputs: List<StartupReviewOutputInput>,
    val streamingMode: String,
    val sessionSettings: StartupSessionSettings,
    val broadcastMetadata: BroadcastMetadata,
    val directTitle: String,
    val directPrivacy: String,
    val endpointFingerprints: Map<String, String>,
    val preflightConditions: StartupPreflightConditions,
    val encoderEvidenceGeneration: Long,
    val uploadEvidenceState: String,
    val uploadEvidenceRateBps: Int?,
    val uploadEvidenceNetworkIdentity: Long?,
    val uploadEvidenceNetworkGeneration: Long?,
    val uploadEvidenceMeasuredAtElapsedMs: Long?,
    val uploadEvidenceBytesSent: Int,
    val uploadEvidenceSampleCount: Int,
    val currentNetworkIdentity: Long?,
    val currentNetworkGeneration: Long,
    val currentNetworkState: String
)

/** Immutable report, route and user-confirmed input identity for a single start attempt. */
internal data class StartupReviewTransaction(
    val report: StreamingSelectionReport,
    val routed: DestinationRouting.Routed,
    val requestedProfiles: Map<String, DestinationProfile>,
    val selectedProfiles: Map<String, DestinationProfile>,
    val inputFingerprint: String,
    val transactionFingerprint: String,
    val createdAtElapsedMs: Long
)

/**
 * Builds the fingerprint and enforces a short monotonic review lifetime. A caller
 * compares current inputs before consent, before provisioning, and after Android's
 * projection picker. Handoff uses the frozen report and route; it does not rerun selection.
 */
internal object StartupReviewTransactionPolicy {
    const val MAX_REVIEW_AGE_MS = 30_000L
    /**
     * Interactive Google sign-in is outside the app's control (account picker,
     * password and 2FA can take minutes). While an auth handoff is genuinely in
     * flight the monotonic review bound is extended, then rebased to the moment
     * the grant lands — without ever accepting a changed publication plan.
     */
    const val MAX_AUTH_WAIT_REVIEW_AGE_MS = 600_000L

    private val fingerprintKey: ByteArray by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        ByteArray(32).also { SecureRandom().nextBytes(it) }
    }

    fun create(
        inputs: StartupReviewInputs,
        report: StreamingSelectionReport,
        routed: DestinationRouting.Routed,
        nowElapsedMs: Long
    ): StartupReviewTransaction {
        val inputSnapshot = inputs.copy(
            outputs = immutableList(inputs.outputs),
            endpointFingerprints = immutableMap(inputs.endpointFingerprints)
        )
        val outputIds = inputSnapshot.outputs.map { it.id }
        require(outputIds.distinct().size == outputIds.size) { "Reviewed outputs must be unique" }
        require(outputIds == report.selections.map { it.destinationId }) {
            "Reviewed outputs do not match the selection report"
        }
        require(inputSnapshot.streamingMode == inputSnapshot.sessionSettings.streamingMode &&
            report.selections.all { it.mode.name == inputSnapshot.streamingMode }) {
            "Reviewed streaming mode does not match the selection report"
        }
        require(inputSnapshot.outputs.zip(report.selections).all { (input, selection) ->
            input.label == selection.label && input.requested == selection.requested
        }) { "Reviewed output inputs do not match the selection report" }
        val routedIds = routed.bound.map { it.destinationId }
        require(routedIds.distinct().size == routedIds.size && routedIds.all { it in outputIds }) {
            "Reviewed route contains an unknown or duplicate output"
        }
        require(!report.startable || !routed.isStartable || routedIds == outputIds) {
            "Reviewed route order does not match the selected outputs"
        }
        val selectedById = report.selections.mapNotNull { row -> row.selected?.let { row.destinationId to it } }.toMap()
        require(routed.bound.all { bound -> selectedById[bound.destinationId] == bound.profile }) {
            "Reviewed route profile does not match the selection report"
        }

        val reportSnapshot = report.copy(selections = immutableList(report.selections))
        val refusalSnapshot = when (val refusal = routed.refusal) {
            is DestinationRouting.Refusal.TooManyOutputs -> refusal.copy(extraLabels = immutableList(refusal.extraLabels))
            else -> refusal
        }
        val routeSnapshot = routed.copy(
            bound = immutableList(routed.bound),
            refusal = refusalSnapshot
        )
        val inputFingerprint = fingerprint(inputSnapshot)
        val transactionFingerprint = fingerprintTransaction(inputFingerprint, reportSnapshot, routeSnapshot)
        return StartupReviewTransaction(
            report = reportSnapshot,
            routed = routeSnapshot,
            requestedProfiles = immutableMap(reportSnapshot.selections.associate { it.destinationId to it.requested }),
            selectedProfiles = immutableMap(reportSnapshot.selections.mapNotNull { row ->
                row.selected?.let { row.destinationId to it }
            }.toMap()),
            inputFingerprint = inputFingerprint,
            transactionFingerprint = transactionFingerprint,
            createdAtElapsedMs = nowElapsedMs
        )
    }

    fun isCurrent(
        transaction: StartupReviewTransaction,
        current: StartupReviewInputs,
        nowElapsedMs: Long,
        maxAgeMs: Long = MAX_REVIEW_AGE_MS
    ): Boolean {
        val age = nowElapsedMs - transaction.createdAtElapsedMs
        return age in 0..maxAgeMs && transaction.inputFingerprint == fingerprint(current)
    }

    /**
     * Re-anchor the review clock once an interactive Google sign-in completes.
     * Fails closed (returns null) if ANY consent-meaning input changed while the
     * user was in the external sign-in UI; only the clock is refreshed, never the
     * reviewed plan. Evidence/safety is evaluated separately by admission and
     * the runtime policies, not by the consent snapshot.
     */
    fun rebaseAfterAuth(
        transaction: StartupReviewTransaction,
        current: StartupReviewInputs,
        nowElapsedMs: Long
    ): StartupReviewTransaction? {
        if (nowElapsedMs < transaction.createdAtElapsedMs) return null
        if (transaction.inputFingerprint != fingerprint(current)) return null
        return transaction.copy(createdAtElapsedMs = nowElapsedMs)
    }

    /** Used transiently to compare an endpoint without retaining or displaying it. */
    fun endpointFingerprint(destinationId: String, endpoint: String): String = opaqueFingerprint(buildString {
        field(destinationId)
        field(endpoint)
    })

    /** Full scene state is fed directly into the keyed digest and is never stored. */
    fun sceneFingerprint(sceneSnapshot: String): String = opaqueFingerprint(sceneSnapshot)

    /**
     * Identity of what the user actually consented to publish: destinations,
     * profiles, scenes, endpoints, mode, session settings and publication metadata.
     *
     * Volatile device/network/evidence readings (thermal status, battery, memory,
     * upload probe samples, encoder probe generation, instantaneous network state)
     * are deliberately NOT part of consent identity. They are re-read live by
     * startup conditions, pre-start admission and the runtime thermal policies;
     * fingerprinting them invalidated an unchanged review every five seconds on a
     * warming phone or during Google sign-in, producing a false "stream setup
     * changed" failure with no actual setup change. Safety is checked from fresh
     * evidence, never inferred from a stale consent snapshot.
     */
    private fun fingerprint(inputs: StartupReviewInputs): String = opaqueFingerprint(buildString {
        field(inputs.streamingMode)
        field(inputs.sessionSettings.audioMode)
        field(inputs.sessionSettings.iframeSeconds.toString())
        field(inputs.sessionSettings.visualMode)
        field(inputs.sessionSettings.visualCustom)
        field(inputs.sessionSettings.streamingMode)
        field(inputs.broadcastMetadata.title)
        field(inputs.broadcastMetadata.description)
        field(inputs.broadcastMetadata.tags)
        field(inputs.broadcastMetadata.category)
        field(inputs.broadcastMetadata.gameName)
        field(inputs.broadcastMetadata.thumbnailRef)
        field(inputs.broadcastMetadata.privacy)
        field(inputs.directTitle)
        field(inputs.directPrivacy)
        inputs.outputs.forEach { output ->
            field(output.id)
            field(output.label)
            field(output.saved.toString())
            field(output.requested.toString())
            field(output.sceneFingerprint)
        }
        inputs.endpointFingerprints.toSortedMap().forEach { (id, digest) ->
            field(id)
            field(digest)
        }
    })

    private fun fingerprintTransaction(
        inputFingerprint: String,
        report: StreamingSelectionReport,
        routed: DestinationRouting.Routed
    ): String = opaqueFingerprint(buildString {
        field(inputFingerprint)
        field(report.iframeSeconds.toString())
        field(report.concurrency?.name.orEmpty())
        field(report.concurrencyReason.orEmpty())
        field(report.configurationRefusal?.toString().orEmpty())
        report.selections.forEach { selection -> field(selection.toString()) }
        routed.bound.forEach { bound -> field(bound.toString()) }
        field(routed.refusal?.toString().orEmpty())
    })

    private fun StringBuilder.field(value: String) {
        append(value.length).append(':').append(value).append(';')
    }

    private fun opaqueFingerprint(value: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(fingerprintKey.copyOf(), "HmacSHA256"))
        val bytes = mac.doFinal(value.toByteArray(Charsets.UTF_8))
        val hex = "0123456789abcdef"
        return buildString(bytes.size * 2) {
            bytes.forEach { byte ->
                val unsigned = byte.toInt() and 0xff
                append(hex[unsigned ushr 4])
                append(hex[unsigned and 0x0f])
            }
        }
    }

    private fun <T> immutableList(values: Collection<T>): List<T> =
        java.util.Collections.unmodifiableList(ArrayList(values))

    private fun <K, V> immutableMap(values: Map<K, V>): Map<K, V> =
        java.util.Collections.unmodifiableMap(LinkedHashMap(values))
}
