/*
 * Copyright (C) 2024 pedroSG94.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.pedro.rtmp.utils.socket

import android.util.Log
import com.pedro.common.TimeUtils
import com.pedro.common.readUInt16
import com.pedro.common.readUInt24
import com.pedro.common.readUInt32
import com.pedro.common.readUInt32LittleEndian
import com.pedro.common.readUntil
import com.pedro.common.writeUInt16
import com.pedro.common.writeUInt24
import com.pedro.common.writeUInt32
import com.pedro.common.writeUInt32LittleEndian
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.SecureRandom
import java.util.IdentityHashMap
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory

/** An HTTP response rejected by the RTMPT endpoint, with no peer-controlled text. */
internal class RtmpTunnelHttpException(val statusCode: Int) : IOException("RTMP tunnel request failed")

/** Distinguishes a deferred RTMPT send failure from a server read failure. */
internal class RtmpTunnelWriteException(cause: IOException) : IOException("RTMP tunnel write failed", cause)

/**
 * RTMPT/RTMPTS socket. Each instance owns one HTTP tunnel generation. HTTPS
 * requests independently enforce the supplied trust manager and SAN hostname
 * verification; redirects are never followed. Buffered media writes are
 * accounted only after the containing HTTP send request succeeds.
 */
class TcpTunneledSocket(
  private val host: String,
  private val port: Int,
  private val secured: Boolean,
  private val certificates: TrustManager? = null
) : RtmpSocket() {

  private val TAG = "TcpTunneledSocket"
  private val headers = mapOf(
    "Content-Type" to "application/x-fcs",
    "User-Agent" to "Shockwave Flash"
  )
  private val timeoutMs = 5_000
  private val maxRequestBytes = 16 * 1024 * 1024
  private val maxResponseBytes = 16 * 1024 * 1024
  private val maxStoredPackets = 10
  private val ioLock = Any()
  private val lifecycleLock = Any()
  private val requestLock = Mutex()
  // Ensure and consume must be one logical read: concurrent readers may not
  // both observe the same bytes as available and then split/lose the response.
  private val readLock = Mutex()
  private val activeRequests = java.util.Collections.newSetFromMap(
    IdentityHashMap<HttpURLConnection, Boolean>()
  )
  private val index = java.util.concurrent.atomic.AtomicLong(0)
  private var connectionId = ""
  @Volatile private var connecting = false
  @Volatile private var closing = false
  @Volatile private var closed = false
  @Volatile private var connected = false
  private var connectJob: Job? = null
  private var packetWritesInProgress = 0
  private var storedPackets = 0
  private val pendingPacketWrites = ArrayList<PendingPacketWrite>()
  private var output = ByteArrayOutputStream()
  private var input = ByteArrayInputStream(byteArrayOf())

  private data class PendingPacketWrite(
    val packetBytes: Int,
    val onWritten: suspend (Int) -> Unit
  )

  private data class FlushBatch(
    val id: String,
    val payload: ByteArray,
    val packetWrites: List<PendingPacketWrite>
  )

  private val tlsSocketFactory: SSLSocketFactory? by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
    if (!secured) null else {
      try {
        val trustManagers = certificates?.let { arrayOf(it) } ?:
          TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
            init(null as KeyStore?)
          }.trustManagers
        SSLContext.getInstance("TLS").apply {
          init(null, trustManagers, SecureRandom())
        }.socketFactory
      } catch (error: GeneralSecurityException) {
        throw IOException("RTMP tunnel TLS setup failed", error)
      }
    }
  }

  override suspend fun connect() {
    val ownerJob = currentCoroutineContext()[Job]
    synchronized(lifecycleLock) {
      if (closed || closing || connecting || connected) throw IOException("RTMP tunnel cannot be reused")
      connecting = true
      connectJob = ownerJob
      connectionId = ""
    }
    synchronized(ioLock) {
      output.reset()
      input = ByteArrayInputStream(byteArrayOf())
      storedPackets = 0
      pendingPacketWrites.clear()
      packetWritesInProgress = 0
      index.set(0)
    }
    try {
      withContext(Dispatchers.IO) {
        try {
          // Some servers do not implement this optional probe. Only its HTTP
          // status may be ignored; TLS, DNS and transport errors fail closed.
          requestWrite("fcs/ident2", byteArrayOf(0x00), captureResponse = false)
        } catch (_: RtmpTunnelHttpException) {
          // Optional RTMPT capability probe.
        }

        val openResult = requestRead("open/1")
        val id = String(openResult, Charsets.UTF_8).trim()
        if (!id.matches(Regex("[A-Za-z0-9_-]{1,128}"))) {
          throw IOException("RTMP tunnel returned an invalid session identifier")
        }
        synchronized(lifecycleLock) {
          if (closed || closing) throw IOException("RTMP tunnel closed during connect")
          connectionId = id
        }
        requestWrite("idle/$id/${index.get()}", byteArrayOf(0x00), captureResponse = true)
        synchronized(lifecycleLock) {
          if (closed || closing || connectionId != id) throw IOException("RTMP tunnel closed during connect")
          connected = true
          connecting = false
        }
        Log.i(TAG, "RTMP HTTP tunnel connected")
      }
    } finally {
      synchronized(lifecycleLock) {
        connecting = false
        if (connectJob === ownerJob) connectJob = null
      }
    }
  }

  override suspend fun flush(isPacket: Boolean) {
    val batch = synchronized(ioLock) {
      if (!connected || closed || closing) return
      if (packetWritesInProgress > 0) return
      if (isPacket) {
        storedPackets++
        if (storedPackets < maxStoredPackets) return
      }
      takeFlushBatchLocked()
    } ?: return
    withContext(Dispatchers.IO) { sendBatch(batch) }
  }

  override suspend fun beginPacketWrite() {
    synchronized(ioLock) {
      ensureWritable()
      packetWritesInProgress++
    }
  }

  override suspend fun endPacketWrite() {
    synchronized(ioLock) {
      if (packetWritesInProgress > 0) packetWritesInProgress--
    }
  }

  override suspend fun flushPacket(packetBytes: Int, onWritten: suspend (Int) -> Unit) {
    require(packetBytes > 0) { "packetBytes must be positive" }
    val batch = synchronized(ioLock) {
      ensureWritable()
      pendingPacketWrites.add(PendingPacketWrite(packetBytes, onWritten))
      storedPackets++
      if (storedPackets < maxStoredPackets) null else takeFlushBatchLocked()
    } ?: return
    withContext(Dispatchers.IO) { sendBatch(batch) }
  }

  /** A caller-side read flushes a low-traffic batch before issuing an RTMPT idle poll. */
  private suspend fun flushPendingBeforeRead() {
    val batch = synchronized(ioLock) {
      if (!connected || closed || closing || packetWritesInProgress > 0) return
      if (storedPackets == 0 && output.size() == 0) return
      takeFlushBatchLocked()
    } ?: return
    try {
      sendBatch(batch)
    } catch (error: IOException) {
      throw if (error is RtmpTunnelWriteException) error else RtmpTunnelWriteException(error)
    }
  }

  private fun takeFlushBatchLocked(): FlushBatch? {
    val id = synchronized(lifecycleLock) {
      if (closed || closing || connectionId.isEmpty()) return null
      connectionId
    }
    if (output.size() == 0) {
      storedPackets = 0
      pendingPacketWrites.clear()
      return null
    }
    val batch = FlushBatch(id, output.toByteArray(), pendingPacketWrites.toList())
    output.reset()
    storedPackets = 0
    pendingPacketWrites.clear()
    return batch
  }

  private suspend fun sendBatch(batch: FlushBatch) {
    try {
      requestLock.withLock {
        val sequence = index.incrementAndGet()
        performWriteRequest("send/${batch.id}/$sequence", batch.payload, captureResponse = true)
      }
    } catch (error: IOException) {
      throw RtmpTunnelWriteException(error)
    }
    batch.packetWrites.forEach { it.onWritten(it.packetBytes) }
  }

  private suspend fun requestWrite(path: String, data: ByteArray, captureResponse: Boolean): ByteArray =
    requestLock.withLock {
      performWriteRequest(path, data, captureResponse)
    }

  private suspend fun requestRead(path: String): ByteArray = requestLock.withLock {
    performReadRequest(path)
  }

  private suspend fun requestIdle(id: String) = requestLock.withLock {
    val sequence = index.incrementAndGet()
    val response = performReadRequest("idle/$id/$sequence")
    if (response.isEmpty()) throw IOException("RTMP tunnel idle response is empty")
    // Keep request order and response append order under the same mutex. The
    // HTTP request itself is serial; appending after releasing this lock would
    // let concurrent pollers reverse their response bytes.
    appendTunnelPayload(response)
  }

  private fun performReadRequest(path: String): ByteArray {
    val request = configureSocket(path, allowClosing = false)
    try {
      val status = request.responseCode
      val stream = if (status in 200..299) request.inputStream else request.errorStream
      val response = stream?.let(::readBounded) ?: byteArrayOf()
      if (status != HttpURLConnection.HTTP_OK) throw RtmpTunnelHttpException(status)
      return response
    } finally {
      finishRequest(request)
    }
  }

  private fun readBounded(stream: InputStream): ByteArray {
    stream.use { response ->
      val output = ByteArrayOutputStream()
      val buffer = ByteArray(8 * 1024)
      while (true) {
        val count = response.read(buffer)
        if (count < 0) break
        if (count == 0) continue
        if (output.size().toLong() + count > maxResponseBytes) {
          throw IOException("RTMP tunnel response exceeded its size limit")
        }
        output.write(buffer, 0, count)
      }
      return output.toByteArray()
    }
  }

  private fun configureSocket(path: String, allowClosing: Boolean): HttpURLConnection {
    val scheme = if (secured) "https" else "http"
    val urlHost = if (host.contains(":")) "[$host]" else host
    val url = URL("$scheme://$urlHost:$port/$path")
    val request = if (secured) {
      (url.openConnection() as HttpsURLConnection).apply {
        sslSocketFactory = tlsSocketFactory ?: throw IOException("RTMP tunnel TLS socket is unavailable")
        hostnameVerifier = TlsPeerHostnameVerifier
      }
    } else {
      url.openConnection() as HttpURLConnection
    }
    request.instanceFollowRedirects = false
    request.useCaches = false
    request.requestMethod = "POST"
    headers.forEach { (key, value) -> request.setRequestProperty(key, value) }
    request.doOutput = true
    request.connectTimeout = timeoutMs
    request.readTimeout = timeoutMs
    val registered = synchronized(lifecycleLock) {
      val permitted = if (allowClosing) closing && closed else !closing && !closed
      if (permitted) activeRequests.add(request) else false
    }
    if (!registered) {
      request.disconnect()
      throw IOException("RTMP tunnel is closed")
    }
    Log.i(TAG, "open RTMP HTTP tunnel request")
    return request
  }

  private fun appendTunnelPayload(response: ByteArray) {
    if (response.isEmpty()) throw IOException("RTMP tunnel response is missing its framing byte")
    if (response.size == 1) return
    val payload = response.copyOfRange(1, response.size)
    synchronized(ioLock) {
      if (closed || closing) return
      val unread = ByteArray(input.available())
      val copied = input.read(unread)
      val existing = if (copied == unread.size) unread else unread.copyOf(copied.coerceAtLeast(0))
      if (existing.size.toLong() + payload.size > maxResponseBytes) {
        throw IOException("RTMP tunnel buffered response exceeded its size limit")
      }
      input = ByteArrayInputStream(existing + payload)
    }
  }

  private fun finishRequest(request: HttpURLConnection) {
    try { request.disconnect() } catch (_: Exception) { }
    synchronized(lifecycleLock) { activeRequests.remove(request) }
  }

  private suspend fun ensureInputAvailable(requiredBytes: Int) = withContext(Dispatchers.IO) {
    require(requiredBytes >= 0) { "requiredBytes must not be negative" }
    if (requiredBytes > maxResponseBytes) throw IOException("RTMP tunnel read exceeded its size limit")
    val startedAt = TimeUtils.getCurrentTimeMillis()
    while (true) {
      if (closed || closing || !connected) throw IOException("RTMP tunnel is closed")
      synchronized(ioLock) {
        if (closed || closing || !connected) throw IOException("RTMP tunnel is closed")
        if (input.available() >= requiredBytes) return@withContext
      }
      val id = synchronized(lifecycleLock) {
        if (closed || closing || !connected || connectionId.isEmpty()) {
          throw IOException("RTMP tunnel is closed")
        }
        connectionId
      }
      flushPendingBeforeRead()
      synchronized(ioLock) {
        if (input.available() >= requiredBytes) return@withContext
      }
      requestIdle(id)
      synchronized(ioLock) {
        if (input.available() >= requiredBytes) return@withContext
      }
      if (TimeUtils.getCurrentTimeMillis() - startedAt >= timeoutMs) {
        throw SocketTimeoutException("RTMP tunnel read timed out")
      }
    }
  }

  /** Serialize ensure+consume so concurrent fixed-width reads cannot race. */
  private suspend fun <T> readInput(requiredBytes: Int, consume: (ByteArrayInputStream) -> T): T =
    readLock.withLock {
      ensureInputAvailable(requiredBytes)
      synchronized(ioLock) {
        if (closed || closing || !connected) throw IOException("RTMP tunnel is closed")
        if (input.available() < requiredBytes) {
          throw IOException("RTMP tunnel buffered input changed during read")
        }
        consume(input)
      }
    }

  override suspend fun close() {
    val currentJob = currentCoroutineContext()[Job]
    val (id, requests, ownerJob) = synchronized(lifecycleLock) {
      if (closed || closing) return
      closing = true
      closed = true
      connected = false
      val oldId = connectionId
      connectionId = ""
      Triple(oldId, activeRequests.toList(), connectJob)
    }
    requests.forEach { try { it.disconnect() } catch (_: Exception) { } }
    if (ownerJob != null && ownerJob !== currentJob) {
      ownerJob.cancel()
      ownerJob.join()
    }
    synchronized(ioLock) {
      output.reset()
      input = ByteArrayInputStream(byteArrayOf())
      storedPackets = 0
      pendingPacketWrites.clear()
      packetWritesInProgress = 0
      index.set(0)
    }
    if (id.isNotEmpty()) {
      withContext(Dispatchers.IO) {
        try {
          requestLock.withLock {
            performWriteRequest("close/$id", byteArrayOf(0x00), captureResponse = false, allowClosing = true)
          }
          Log.i(TAG, "RTMP HTTP tunnel closed")
        } catch (_: IOException) {
          Log.e(TAG, "RTMP HTTP tunnel close request failed")
        }
      }
    }
    synchronized(lifecycleLock) {
      activeRequests.clear()
      closing = false
    }
  }

  private fun performWriteRequest(
    path: String,
    data: ByteArray,
    captureResponse: Boolean,
    allowClosing: Boolean = false
  ): ByteArray {
    val request = configureSocket(path, allowClosing)
    try {
      request.outputStream.use { it.write(data) }
      val status = request.responseCode
      val stream = if (status in 200..299) request.inputStream else request.errorStream
      val response = stream?.let(::readBounded) ?: byteArrayOf()
      if (status != HttpURLConnection.HTTP_OK) throw RtmpTunnelHttpException(status)
      if (captureResponse) appendTunnelPayload(response)
      return response
    } finally {
      finishRequest(request)
    }
  }

  override fun isConnected(): Boolean = connected

  override fun isReachable(): Boolean = connected

  private fun ensureWritable(additionalBytes: Int = 0) {
    if (!connected || closing || closed) throw IOException("RTMP tunnel is not connected")
    if (additionalBytes < 0 || output.size().toLong() + additionalBytes > maxRequestBytes) {
      throw IOException("RTMP tunnel request exceeded its size limit")
    }
  }

  override suspend fun write(b: Int) = withContext(Dispatchers.IO) {
    synchronized(ioLock) { ensureWritable(1); output.write(b) }
  }

  override suspend fun write(b: ByteArray) = withContext(Dispatchers.IO) {
    synchronized(ioLock) { ensureWritable(b.size); output.write(b) }
  }

  override suspend fun write(b: ByteArray, offset: Int, size: Int) = withContext(Dispatchers.IO) {
    synchronized(ioLock) {
      if (offset < 0 || size < 0 || offset > b.size - size) throw IndexOutOfBoundsException()
      ensureWritable(size)
      output.write(b, offset, size)
    }
  }

  override suspend fun writeUInt16(b: Int) = withContext(Dispatchers.IO) {
    synchronized(ioLock) { ensureWritable(2); output.writeUInt16(b) }
  }

  override suspend fun writeUInt24(b: Int) = withContext(Dispatchers.IO) {
    synchronized(ioLock) { ensureWritable(3); output.writeUInt24(b) }
  }

  override suspend fun writeUInt32(b: Int) = withContext(Dispatchers.IO) {
    synchronized(ioLock) { ensureWritable(4); output.writeUInt32(b) }
  }

  override suspend fun writeUInt32LittleEndian(b: Int) = withContext(Dispatchers.IO) {
    synchronized(ioLock) { ensureWritable(4); output.writeUInt32LittleEndian(b) }
  }

  override suspend fun read(): Int = readInput(1) { it.read() }
  override suspend fun readUInt16(): Int = readInput(2) { it.readUInt16() }
  override suspend fun readUInt24(): Int = readInput(3) { it.readUInt24() }
  override suspend fun readUInt32(): Int = readInput(4) { it.readUInt32() }
  override suspend fun readUInt32LittleEndian(): Int = readInput(4) { it.readUInt32LittleEndian() }
  override suspend fun readUntil(b: ByteArray) = readInput(b.size) { it.readUntil(b) }
}
