package com.jubersaleem.mobilegamingstreamer.capture

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.SystemClock
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.HttpsURLConnection

/**
 * Bounded startup upload probe. It sends only deterministic, non-content bytes to
 * Cloudflare's public speed-test upload endpoint; it never sends stream keys,
 * selected destination URLs, screen/audio data, or account identifiers. A validated default network
 * is pinned for the whole attempt. Wi-Fi, cellular/mobile data and other default
 * transports are eligible, including metered connections. Any identity, generation,
 * validation or relevant-capability change discards the result.
 *
 * This is a short path sample, not a measurement of a selected RTMP destination or
 * sustained gameplay. The selector applies its existing 25% headroom and accounts
 * for the aggregate bitrate of all selected outputs.
 */
internal class StartupUploadCapacityProbe {
    fun interface Completion { fun onComplete(evidence: StartupUploadCapacityPolicy.Evidence) }

    data class Progress(val bytesSent: Int, val completedSamples: Int)

    private sealed interface UploadAttempt {
        data class Complete(val sample: StartupUploadCapacityPolicy.Sample) : UploadAttempt
        data class Failed(val bytesSent: Int) : UploadAttempt
        data class TimedOut(val bytesSent: Int) : UploadAttempt
        data class NetworkChanged(val bytesSent: Int) : UploadAttempt
        data class Cancelled(val bytesSent: Int) : UploadAttempt
    }

    private data class NetworkState(
        val internet: Boolean,
        val validated: Boolean,
        val captive: Boolean,
        val notMetered: Boolean,
        val metered: Boolean?,
        val transport: String
    ) {
        val eligible: Boolean get() = internet && validated && !captive
        val fingerprint: String get() = listOf(
            "internet=$internet",
            "validated=$validated",
            "captive=$captive",
            "notMetered=$notMetered",
            "metered=${metered?.toString() ?: "unknown"}",
            "transport=$transport"
        ).joinToString("|")
    }

    private val generation = AtomicLong(0L)
    private val activeConnection = AtomicReference<HttpURLConnection?>(null)
    private val bytesSent = java.util.concurrent.atomic.AtomicInteger(0)
    private val completedSamples = java.util.concurrent.atomic.AtomicInteger(0)
    @Volatile private var worker: Thread? = null

    @Synchronized
    fun start(
        context: Context,
        expectedNetworkIdentity: Long,
        expectedNetworkGeneration: Long,
        currentNetworkGeneration: () -> Long,
        completion: Completion
    ): Long {
        val previousWorker = worker
        cancelLocked()
        val ticket = generation.incrementAndGet()
        // A disconnect normally releases a cancelled request immediately. If a
        // platform stack still has the prior worker alive, do not create a queue
        // of probes or multiply background work; return honest UNKNOWN instead.
        if (previousWorker?.isAlive == true) {
            completion.onComplete(StartupUploadCapacityPolicy.unknown(
                state = StartupUploadCapacityPolicy.State.UNKNOWN,
                networkIdentity = expectedNetworkIdentity,
                networkGeneration = expectedNetworkGeneration,
                measuredAtElapsedMs = SystemClock.elapsedRealtime()
            ))
            return ticket
        }
        bytesSent.set(0)
        completedSamples.set(0)
        val appContext = context.applicationContext
        worker = Thread({
            val result = measure(appContext, expectedNetworkIdentity, expectedNetworkGeneration,
                currentNetworkGeneration)
            if (generation.get() == ticket && !Thread.currentThread().isInterrupted) {
                completion.onComplete(result)
            }
        }, "MGS-UploadPreflight").apply {
            isDaemon = true
            start()
        }
        return ticket
    }

    @Synchronized
    fun cancel(): Progress {
        cancelLocked()
        return Progress(
            bytesSent = bytesSent.get().coerceIn(0, StartupUploadCapacityPolicy.MAX_TOTAL_BYTES),
            completedSamples = completedSamples.get().coerceIn(0, StartupUploadCapacityPolicy.SAMPLE_COUNT)
        )
    }

    private fun cancelLocked() {
        generation.incrementAndGet()
        activeConnection.getAndSet(null)?.disconnect()
        val activeWorker = worker
        activeWorker?.interrupt()
        if (activeWorker?.isAlive != true) worker = null
    }

    private fun measure(
        context: Context,
        expectedNetworkIdentity: Long,
        expectedNetworkGeneration: Long,
        currentNetworkGeneration: () -> Long
    ): StartupUploadCapacityPolicy.Evidence {
        val manager = try { context.getSystemService(ConnectivityManager::class.java) }
            catch (_: RuntimeException) { null }
            ?: return unknownFor(expectedNetworkIdentity, expectedNetworkGeneration)
        val network = try { manager.activeNetwork } catch (_: RuntimeException) { null }
            ?: return unknownFor(expectedNetworkIdentity, expectedNetworkGeneration)
        val networkId = try { network.networkHandle } catch (_: RuntimeException) { null }
            ?: return unknownFor(expectedNetworkIdentity, expectedNetworkGeneration)
        val now = SystemClock.elapsedRealtime()
        if (networkId != expectedNetworkIdentity || readGeneration(currentNetworkGeneration) != expectedNetworkGeneration) {
            return StartupUploadCapacityPolicy.unknown(
                StartupUploadCapacityPolicy.State.NETWORK_CHANGED, expectedNetworkIdentity,
                expectedNetworkGeneration, now)
        }
        val initial = readNetworkState(manager, network)
            ?: return StartupUploadCapacityPolicy.unknown(
                StartupUploadCapacityPolicy.State.UNKNOWN, networkId, expectedNetworkGeneration, now)
        if (!initial.eligible) return StartupUploadCapacityPolicy.unknown(
            StartupUploadCapacityPolicy.State.UNVALIDATED, networkId, expectedNetworkGeneration, now,
            initial.metered, initial.transport)
        if (!stillSameDefaultNetwork(manager, network, networkId, expectedNetworkGeneration,
                currentNetworkGeneration, initial.fingerprint)) return StartupUploadCapacityPolicy.unknown(
            StartupUploadCapacityPolicy.State.NETWORK_CHANGED, networkId, expectedNetworkGeneration,
            SystemClock.elapsedRealtime(), initial.metered, initial.transport)

        val samples = mutableListOf<StartupUploadCapacityPolicy.Sample>()
        var bytesSent = 0
        for (index in 0 until StartupUploadCapacityPolicy.SAMPLE_COUNT) {
            if (Thread.currentThread().isInterrupted) return StartupUploadCapacityPolicy.unknown(
                StartupUploadCapacityPolicy.State.CANCELLED, networkId, expectedNetworkGeneration,
                SystemClock.elapsedRealtime(), initial.metered, initial.transport, bytesSent, samples.size)
            if (!stillSameDefaultNetwork(manager, network, networkId, expectedNetworkGeneration,
                    currentNetworkGeneration, initial.fingerprint)) return StartupUploadCapacityPolicy.unknown(
                StartupUploadCapacityPolicy.State.NETWORK_CHANGED, networkId, expectedNetworkGeneration,
                SystemClock.elapsedRealtime(), initial.metered, initial.transport, bytesSent, samples.size)

            when (val attempt = uploadSample(network, manager, networkId, expectedNetworkGeneration,
                currentNetworkGeneration, initial.fingerprint, index)) {
                is UploadAttempt.Complete -> {
                    samples += attempt.sample
                    bytesSent += attempt.sample.bytesUploaded
                    completedSamples.incrementAndGet()
                }
                is UploadAttempt.Failed -> return StartupUploadCapacityPolicy.unknown(
                    StartupUploadCapacityPolicy.State.FAILED, networkId, expectedNetworkGeneration,
                    SystemClock.elapsedRealtime(), initial.metered, initial.transport,
                    bytesSent + attempt.bytesSent, samples.size)
                is UploadAttempt.TimedOut -> return StartupUploadCapacityPolicy.unknown(
                    StartupUploadCapacityPolicy.State.TIMED_OUT, networkId, expectedNetworkGeneration,
                    SystemClock.elapsedRealtime(), initial.metered, initial.transport,
                    bytesSent + attempt.bytesSent, samples.size)
                is UploadAttempt.NetworkChanged -> return StartupUploadCapacityPolicy.unknown(
                    StartupUploadCapacityPolicy.State.NETWORK_CHANGED, networkId, expectedNetworkGeneration,
                    SystemClock.elapsedRealtime(), initial.metered, initial.transport,
                    bytesSent + attempt.bytesSent, samples.size)
                is UploadAttempt.Cancelled -> return StartupUploadCapacityPolicy.unknown(
                    StartupUploadCapacityPolicy.State.CANCELLED, networkId, expectedNetworkGeneration,
                    SystemClock.elapsedRealtime(), initial.metered, initial.transport,
                    bytesSent + attempt.bytesSent, samples.size)
            }
            if (!stillSameDefaultNetwork(manager, network, networkId, expectedNetworkGeneration,
                    currentNetworkGeneration, initial.fingerprint)) return StartupUploadCapacityPolicy.unknown(
                StartupUploadCapacityPolicy.State.NETWORK_CHANGED, networkId, expectedNetworkGeneration,
                SystemClock.elapsedRealtime(), initial.metered, initial.transport, bytesSent, samples.size)
        }
        val sameNetwork = stillSameDefaultNetwork(manager, network, networkId, expectedNetworkGeneration,
            currentNetworkGeneration, initial.fingerprint)
        val currentGeneration = readGeneration(currentNetworkGeneration)
        return StartupUploadCapacityPolicy.measured(
            samples = samples,
            networkIdentity = networkId,
            networkGeneration = expectedNetworkGeneration,
            currentNetworkGeneration = currentGeneration,
            validated = initial.eligible,
            sameNetwork = sameNetwork,
            metered = initial.metered,
            networkTransport = initial.transport,
            nowElapsedMs = SystemClock.elapsedRealtime()
        )
    }

    private fun unknownFor(identity: Long, networkGeneration: Long): StartupUploadCapacityPolicy.Evidence =
        StartupUploadCapacityPolicy.unknown(
            state = StartupUploadCapacityPolicy.State.UNKNOWN,
            networkIdentity = identity,
            networkGeneration = networkGeneration,
            measuredAtElapsedMs = SystemClock.elapsedRealtime()
        )

    private fun stillSameDefaultNetwork(
        manager: ConnectivityManager,
        network: Network,
        networkId: Long,
        expectedNetworkGeneration: Long,
        currentNetworkGeneration: () -> Long,
        expectedFingerprint: String
    ): Boolean {
        return try {
            if (readGeneration(currentNetworkGeneration) != expectedNetworkGeneration) return false
            val active = manager.activeNetwork
            if (active != network || active?.networkHandle != networkId) return false
            val current = readNetworkState(manager, network) ?: return false
            current.eligible && current.fingerprint == expectedFingerprint &&
                readGeneration(currentNetworkGeneration) == expectedNetworkGeneration
        } catch (_: RuntimeException) { false }
    }

    private fun readNetworkState(manager: ConnectivityManager, network: Network): NetworkState? {
        return try {
            val capabilities = manager.getNetworkCapabilities(network) ?: return null
            val internet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            val validated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            val captive = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)
            val notMetered = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            val activeIsThisNetwork = manager.activeNetwork == network
            val metered = if (activeIsThisNetwork) {
                try { manager.isActiveNetworkMetered } catch (_: RuntimeException) { null }
            } else null
            NetworkState(internet, validated, captive, notMetered, metered, transportOf(capabilities))
        } catch (_: RuntimeException) { null }
    }

    private fun transportOf(capabilities: NetworkCapabilities): String = when {
        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WIFI"
        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "CELLULAR"
        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ETHERNET"
        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
        else -> "OTHER"
    }

    private fun readGeneration(currentNetworkGeneration: () -> Long): Long? =
        try { currentNetworkGeneration() } catch (_: RuntimeException) { null }

    private fun uploadSample(
        network: Network,
        manager: ConnectivityManager,
        networkId: Long,
        expectedNetworkGeneration: Long,
        currentNetworkGeneration: () -> Long,
        expectedFingerprint: String,
        sampleIndex: Int
    ): UploadAttempt {
        val connection = try {
            network.openConnection(URL(UPLOAD_ENDPOINT)) as? HttpsURLConnection
        } catch (_: Exception) { null } ?: return UploadAttempt.Failed(0)
        activeConnection.set(connection)
        var timeout: ScheduledFuture<*>? = null
        val startedAt = SystemClock.elapsedRealtime()
        var bytesSent = 0
        return try {
            if (Thread.currentThread().isInterrupted) return UploadAttempt.Cancelled(bytesSent)
            timeout = timeoutExecutor.schedule({ connection.disconnect() },
                REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(StartupUploadCapacityPolicy.BYTES_PER_SAMPLE)
            connection.setRequestProperty("Content-Type", "application/octet-stream")
            connection.setRequestProperty("Cache-Control", "no-store")
            connection.setRequestProperty("Accept-Encoding", "identity")
            // This connection uses only the fixed test endpoint; it carries no
            // stream key, selected destination URL, account token or capture payload.
            if (!stillSameDefaultNetwork(manager, network, networkId, expectedNetworkGeneration,
                    currentNetworkGeneration, expectedFingerprint)) return UploadAttempt.NetworkChanged(bytesSent)

            val payload = testPayload(sampleIndex)
            connection.outputStream.use { output ->
                var offset = 0
                while (offset < payload.size) {
                    if (Thread.currentThread().isInterrupted) return UploadAttempt.Cancelled(bytesSent)
                    if (!stillSameDefaultNetwork(manager, network, networkId, expectedNetworkGeneration,
                            currentNetworkGeneration, expectedFingerprint)) return UploadAttempt.NetworkChanged(bytesSent)
                    val count = minOf(16 * 1024, payload.size - offset)
                    output.write(payload, offset, count)
                    offset += count
                    bytesSent = offset
                    this@StartupUploadCapacityProbe.bytesSent.addAndGet(count)
                }
                output.flush()
            }
            if (Thread.currentThread().isInterrupted) return UploadAttempt.Cancelled(bytesSent)
            if (!stillSameDefaultNetwork(manager, network, networkId, expectedNetworkGeneration,
                    currentNetworkGeneration, expectedFingerprint)) return UploadAttempt.NetworkChanged(bytesSent)
            val response = connection.responseCode
            if (response !in 200..299) return UploadAttempt.Failed(bytesSent)
            // Consume only a tiny response prefix; never accept an unbounded body.
            connection.inputStream?.use { input ->
                val discard = ByteArray(256)
                input.read(discard, 0, discard.size)
            }
            val elapsed = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(1L)
            if (elapsed > REQUEST_TIMEOUT_MS) return UploadAttempt.TimedOut(bytesSent)
            if (!stillSameDefaultNetwork(manager, network, networkId, expectedNetworkGeneration,
                    currentNetworkGeneration, expectedFingerprint)) return UploadAttempt.NetworkChanged(bytesSent)
            UploadAttempt.Complete(StartupUploadCapacityPolicy.Sample(
                bytesUploaded = bytesSent,
                elapsedMs = elapsed,
                responseCode = response
            ))
        } catch (failure: Exception) {
            when {
                Thread.currentThread().isInterrupted -> UploadAttempt.Cancelled(bytesSent)
                failure is SocketTimeoutException ||
                    SystemClock.elapsedRealtime() - startedAt >= REQUEST_TIMEOUT_MS -> UploadAttempt.TimedOut(bytesSent)
                !stillSameDefaultNetwork(manager, network, networkId, expectedNetworkGeneration,
                    currentNetworkGeneration, expectedFingerprint) -> UploadAttempt.NetworkChanged(bytesSent)
                else -> UploadAttempt.Failed(bytesSent)
            }
        } finally {
            timeout?.cancel(false)
            if (activeConnection.compareAndSet(connection, null)) connection.disconnect()
        }
    }

    /** Incompressible-looking fixed test data; never derived from user or capture content. */
    private fun testPayload(sampleIndex: Int): ByteArray {
        val bytes = ByteArray(StartupUploadCapacityPolicy.BYTES_PER_SAMPLE)
        var value = 0x6D2B79F5 xor (sampleIndex * 0x45D9F3B)
        for (i in bytes.indices) {
            value = value xor (value shl 13)
            value = value xor (value ushr 17)
            value = value xor (value shl 5)
            bytes[i] = value.toByte()
        }
        return bytes
    }

    companion object {
        private const val UPLOAD_ENDPOINT = "https://speed.cloudflare.com/__up"
        private const val CONNECT_TIMEOUT_MS = 2_000
        private const val READ_TIMEOUT_MS = 2_000
        private const val REQUEST_TIMEOUT_MS = 3_000L
        private val timeoutExecutor = Executors.newSingleThreadScheduledExecutor { task ->
            Thread(task, "MGS-UploadProbeTimeout").apply { isDaemon = true }
        }
    }
}
