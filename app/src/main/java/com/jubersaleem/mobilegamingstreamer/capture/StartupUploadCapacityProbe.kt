package com.jubersaleem.mobilegamingstreamer.capture

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.SystemClock
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.HttpsURLConnection

/**
 * Bounded startup upload probe. It sends only deterministic, non-content bytes to
 * Cloudflare's public speed-test upload endpoint; it never sends stream keys, URLs,
 * screen/audio data, cookies, or account identifiers. It runs only on a validated,
 * unmetered default network and discards a result if that network changes.
 *
 * This is a short path sample, not a measurement of a selected RTMP destination or
 * sustained gameplay. The selector applies its existing 25% headroom and accounts
 * for the aggregate bitrate of all selected outputs.
 */
internal class StartupUploadCapacityProbe {
    fun interface Completion { fun onComplete(evidence: StartupUploadCapacityPolicy.Evidence) }

    private val generation = AtomicLong(0L)
    private val activeConnection = AtomicReference<HttpURLConnection?>(null)
    @Volatile private var worker: Thread? = null

    @Synchronized
    fun start(context: Context, completion: Completion): Long {
        val previousWorker = worker
        cancelLocked()
        val ticket = generation.incrementAndGet()
        // A disconnect normally releases a cancelled request immediately. If a
        // platform stack still has the prior worker alive, do not create a queue
        // of probes or multiply background work; return honest UNKNOWN instead.
        if (previousWorker?.isAlive == true) {
            completion.onComplete(StartupUploadCapacityPolicy.unknown())
            return ticket
        }
        val appContext = context.applicationContext
        worker = Thread({
            val result = measure(appContext)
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
    fun cancel() {
        cancelLocked()
    }

    private fun cancelLocked() {
        generation.incrementAndGet()
        activeConnection.getAndSet(null)?.disconnect()
        worker?.interrupt()
        worker = null
    }

    private fun measure(context: Context): StartupUploadCapacityPolicy.Evidence {
        val manager = try { context.getSystemService(ConnectivityManager::class.java) }
            catch (_: RuntimeException) { null }
            ?: return StartupUploadCapacityPolicy.unknown()
        val network = try { manager.activeNetwork } catch (_: RuntimeException) { null }
            ?: return StartupUploadCapacityPolicy.unknown()
        val networkId = try { network.networkHandle } catch (_: RuntimeException) { null }
            ?: return StartupUploadCapacityPolicy.unknown()
        val capabilities = try { manager.getNetworkCapabilities(network) } catch (_: RuntimeException) { null }
            ?: return StartupUploadCapacityPolicy.unknown(networkIdentity = networkId)
        val validated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val unmetered = try {
            !manager.isActiveNetworkMetered &&
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        } catch (_: RuntimeException) { false }
        if (!unmetered) return StartupUploadCapacityPolicy.unknown(
            StartupUploadCapacityPolicy.State.SKIPPED_METERED, networkId, SystemClock.elapsedRealtime())
        if (!validated) return StartupUploadCapacityPolicy.unknown(
            StartupUploadCapacityPolicy.State.UNVALIDATED, networkId, SystemClock.elapsedRealtime())

        val samples = mutableListOf<StartupUploadCapacityPolicy.Sample>()
        for (index in 0 until StartupUploadCapacityPolicy.SAMPLE_COUNT) {
            if (Thread.currentThread().isInterrupted) return StartupUploadCapacityPolicy.unknown(
                StartupUploadCapacityPolicy.State.UNKNOWN, networkId, SystemClock.elapsedRealtime(),
                samples.sumOf { it.bytesUploaded }, samples.size)
            if (!stillSameDefaultNetwork(manager, network, networkId)) return StartupUploadCapacityPolicy.unknown(
                StartupUploadCapacityPolicy.State.NETWORK_CHANGED, networkId, SystemClock.elapsedRealtime(),
                samples.sumOf { it.bytesUploaded }, samples.size)
            val sample = uploadSample(network, index)
                ?: return StartupUploadCapacityPolicy.unknown(
                    if (Thread.currentThread().isInterrupted) StartupUploadCapacityPolicy.State.UNKNOWN
                    else StartupUploadCapacityPolicy.State.TIMED_OUT,
                    networkId, SystemClock.elapsedRealtime(), samples.sumOf { it.bytesUploaded }, samples.size)
            samples += sample
            if (!stillSameDefaultNetwork(manager, network, networkId)) return StartupUploadCapacityPolicy.unknown(
                StartupUploadCapacityPolicy.State.NETWORK_CHANGED, networkId, SystemClock.elapsedRealtime(),
                samples.sumOf { it.bytesUploaded }, samples.size)
        }
        return StartupUploadCapacityPolicy.measured(
            samples = samples,
            networkIdentity = networkId,
            validated = validated,
            unmetered = unmetered,
            sameNetwork = stillSameDefaultNetwork(manager, network, networkId),
            nowElapsedMs = SystemClock.elapsedRealtime()
        )
    }

    private fun stillSameDefaultNetwork(manager: ConnectivityManager, network: Network, networkId: Long): Boolean = try {
        val active = manager.activeNetwork
        active == network && active?.networkHandle == networkId &&
            manager.getNetworkCapabilities(network)?.let { caps ->
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) &&
                    !manager.isActiveNetworkMetered
            } == true
    } catch (_: RuntimeException) { false }

    private fun uploadSample(network: Network, sampleIndex: Int): StartupUploadCapacityPolicy.Sample? {
        val connection = try {
            network.openConnection(URL(UPLOAD_ENDPOINT)) as? HttpsURLConnection
        } catch (_: Exception) { null } ?: return null
        activeConnection.set(connection)
        var timeout: ScheduledFuture<*>? = null
        val startedAt = SystemClock.elapsedRealtime()
        return try {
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
            val payload = testPayload(sampleIndex)
            connection.outputStream.use { output ->
                var offset = 0
                while (offset < payload.size) {
                    if (Thread.currentThread().isInterrupted) return null
                    val count = minOf(16 * 1024, payload.size - offset)
                    output.write(payload, offset, count)
                    offset += count
                }
                output.flush()
            }
            val response = connection.responseCode
            if (response !in 200..299) return null
            // Consume only a tiny response prefix; never accept an unbounded body.
            connection.inputStream?.use { input ->
                val discard = ByteArray(256)
                input.read(discard, 0, discard.size)
            }
            val elapsed = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(1L)
            if (elapsed > REQUEST_TIMEOUT_MS) null else StartupUploadCapacityPolicy.Sample(
                bytesUploaded = payload.size,
                elapsedMs = elapsed,
                responseCode = response
            )
        } catch (_: Exception) {
            null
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
