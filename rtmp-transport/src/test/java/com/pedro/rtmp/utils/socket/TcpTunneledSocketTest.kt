package com.pedro.rtmp.utils.socket

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TcpTunneledSocketTest {
  @Test fun productionHttpTunnelConnectsFlushesLowTrafficAndReadsIdleData() = runBlocking {
    val server = LocalTunnelServer.http { request ->
      when {
        request.path == "/fcs/ident2" -> Reply(404)
        request.path == "/open/1" -> Reply(body = "session-1".toByteArray())
        request.path == "/idle/session-1/0" -> Reply(body = byteArrayOf(0))
        request.path == "/send/session-1/1" -> Reply(body = byteArrayOf(0))
        request.path == "/idle/session-1/2" -> Reply(body = byteArrayOf(0, 0x12, 0x34))
        request.path == "/close/session-1" -> Reply(body = byteArrayOf(0))
        else -> Reply(404)
      }
    }
    val client = TcpTunneledSocket("127.0.0.1", server.port, secured = false)
    try {
      client.connect()
      assertTrue(client.isConnected())
      val delivered = mutableListOf<Int>()
      client.beginPacketWrite()
      client.write(byteArrayOf(0x41, 0x42))
      client.flushPacket(2) { delivered += it }
      client.endPacketWrite()
      assertTrue("a deferred batch must not claim wire delivery", delivered.isEmpty())

      assertEquals(0x1234, client.readUInt16())
      assertEquals(listOf(2), delivered)
      val requests = server.requests.toList()
      assertEquals(listOf("/fcs/ident2", "/open/1", "/idle/session-1/0", "/send/session-1/1", "/idle/session-1/2"),
        requests.map { it.path })
      assertEquals("POST", requests.first().method)
      assertEquals("application/x-fcs", requests.first().headers["content-type"])
      assertEquals(listOf(0x41, 0x42), requests.first { it.path.startsWith("/send/") }.body.map { it.toInt() and 0xff })
    } finally {
      client.close()
      server.close()
    }
    assertFalse(client.isConnected())
    assertTrue(server.requests.any { it.path == "/close/session-1" })
  }

  @Test fun mediaBatchReportsEachPacketOnlyAfterOneSuccessfulHttpSend() = runBlocking {
    val server = LocalTunnelServer.http { request ->
      when (request.path) {
        "/fcs/ident2" -> Reply(body = byteArrayOf(0))
        "/open/1" -> Reply(body = "batch-1".toByteArray())
        "/idle/batch-1/0" -> Reply(body = byteArrayOf(0))
        else -> if (request.path.startsWith("/send/batch-1/")) Reply(body = byteArrayOf(0)) else Reply(404)
      }
    }
    val client = TcpTunneledSocket("127.0.0.1", server.port, secured = false)
    val delivered = mutableListOf<Int>()
    try {
      client.connect()
      for (value in 1..9) writePacket(client, byteArrayOf(value.toByte()), value, delivered)
      assertEquals(0, server.requests.count { it.path.startsWith("/send/") })
      assertTrue(delivered.isEmpty())

      writePacket(client, byteArrayOf(10), 10, delivered)
      assertEquals(1, server.requests.count { it.path.startsWith("/send/") })
      assertEquals((1..10).toList(), delivered)
      val batch = server.requests.single { it.path.startsWith("/send/") }
      assertEquals((1..10).toList(), batch.body.map { it.toInt() and 0xff })
    } finally {
      client.close()
      server.close()
    }
  }

  @Test fun deferredMediaIsNotReportedWhenTheHttpSendFails() = runBlocking {
    val server = LocalTunnelServer.http { request ->
      when {
        request.path == "/fcs/ident2" -> Reply(body = byteArrayOf(0))
        request.path == "/open/1" -> Reply(body = "failed-1".toByteArray())
        request.path == "/idle/failed-1/0" -> Reply(body = byteArrayOf(0))
        request.path.startsWith("/send/failed-1/") -> Reply(500)
        else -> Reply(404)
      }
    }
    val client = TcpTunneledSocket("127.0.0.1", server.port, secured = false)
    val delivered = mutableListOf<Int>()
    try {
      client.connect()
      client.beginPacketWrite()
      client.write(byteArrayOf(0x33))
      client.flushPacket(1) { delivered += it }
      client.endPacketWrite()
      try {
        client.flush()
        throw AssertionError("an HTTP send failure must propagate")
      } catch (_: RtmpTunnelWriteException) { }
      assertTrue(delivered.isEmpty())
    } finally {
      client.close()
      server.close()
    }
  }

  @Test fun productionHttpsTunnelVerifiesHostAndUsesProvidedTrustManager() = runBlocking {
    val identity = TlsTestFixtures.create()
    val server = LocalTunnelServer.https(identity) { request ->
      when {
        request.path == "/fcs/ident2" -> Reply(body = byteArrayOf(0))
        request.path == "/open/1" -> Reply(body = "secure-1".toByteArray())
        request.path == "/idle/secure-1/0" -> Reply(body = byteArrayOf(0))
        request.path.startsWith("/send/secure-1/") -> Reply(body = byteArrayOf(0))
        request.path == "/close/secure-1" -> Reply(body = byteArrayOf(0))
        else -> Reply(404)
      }
    }
    val client = TcpTunneledSocket("localhost", server.port, secured = true, certificates = identity.trustManager)
    try {
      client.connect()
      assertTrue(client.isConnected())
      val delivered = mutableListOf<Int>()
      client.beginPacketWrite()
      client.write(byteArrayOf(0x55))
      client.flushPacket(1) { delivered += it }
      client.endPacketWrite()
      client.flush()
      assertEquals(listOf(1), delivered)
      assertEquals(listOf("/fcs/ident2", "/open/1", "/idle/secure-1/0", "/send/secure-1/1"),
        server.requests.map { it.path })
      assertTrue(server.requests.all { it.headers["host"]?.startsWith("localhost:") == true })
    } finally {
      client.close()
      server.close()
    }
  }

  @Test fun httpsTunnelRejectsWrongHostnameBeforeSendingAnyHttpRequest() = runBlocking {
    val identity = TlsTestFixtures.create()
    val server = LocalTunnelServer.https(identity) { Reply(body = byteArrayOf(0)) }
    val client = TcpTunneledSocket("127.0.0.1", server.port, secured = true, certificates = identity.trustManager)
    try {
      try {
        client.connect()
        throw AssertionError("RTMPTS must reject a trusted certificate for the wrong hostname")
      } catch (_: IOException) {
        // TLS validation failed before HTTP request data could be sent.
      }
      assertTrue(server.requests.isEmpty())
      assertFalse(client.isConnected())
    } finally {
      client.close()
      server.close()
    }
  }

  @Test fun redirectsAreNotFollowedByTheTunnelHttpClient() = runBlocking {
    val server = LocalTunnelServer.httpWithServer { localServer, request ->
      if (request.path == "/fcs/ident2") Reply(404)
      else Reply(302, headers = mapOf("Location" to "http://127.0.0.1:${localServer.port}/redirected"))
    }
    val client = TcpTunneledSocket("127.0.0.1", server.port, secured = false)
    try {
      try {
        client.connect()
        throw AssertionError("a redirect from open/1 must not be followed")
      } catch (_: RtmpTunnelHttpException) { }
      assertFalse(server.requests.any { it.path == "/redirected" })
      assertEquals(listOf("/fcs/ident2", "/open/1"), server.requests.map { it.path })
    } finally {
      client.close()
      server.close()
    }
  }

  @Test fun closeInterruptsAConnectRequestAndJoinsItsOwner() = runBlocking {
    val blockedRequest = CountDownLatch(1)
    val releaseResponse = CountDownLatch(1)
    val server = LocalTunnelServer.http { request ->
      when {
        request.path == "/fcs/ident2" -> Reply(404)
        request.path == "/open/1" -> Reply(body = "closing-1".toByteArray())
        request.path == "/idle/closing-1/0" -> {
          blockedRequest.countDown()
          releaseResponse.await(5, TimeUnit.SECONDS)
          Reply(body = byteArrayOf(0))
        }
        request.path == "/close/closing-1" -> Reply(body = byteArrayOf(0))
        else -> Reply(404)
      }
    }
    val client = TcpTunneledSocket("127.0.0.1", server.port, secured = false)
    val connectionScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val connection = connectionScope.async { client.connect() }
    try {
      assertTrue("connect did not reach the blocked idle request", blockedRequest.await(5, TimeUnit.SECONDS))
      withTimeout(3_000) { client.close() }
      try {
        connection.await()
      } catch (_: CancellationException) {
        // Cancellation is one valid way to interrupt the blocking HTTP request.
      } catch (_: IOException) {
        // Disconnecting HttpURLConnection can surface SocketException before cancellation.
      }
      assertFalse(client.isConnected())
      assertTrue(server.requests.any { it.path == "/close/closing-1" })
    } finally {
      releaseResponse.countDown()
      connection.cancel()
      connectionScope.cancel()
      server.close()
    }
  }

  private suspend fun writePacket(
    client: TcpTunneledSocket,
    bytes: ByteArray,
    evidence: Int,
    delivered: MutableList<Int>
  ) {
    client.beginPacketWrite()
    try {
      client.write(bytes)
      client.flushPacket(evidence) { delivered += it }
    } finally {
      client.endPacketWrite()
    }
  }

  private data class Request(
    val method: String,
    val path: String,
    val headers: Map<String, String>,
    val body: ByteArray
  )

  private data class Reply(
    val status: Int = 200,
    val body: ByteArray = byteArrayOf(),
    val headers: Map<String, String> = emptyMap()
  )

  private class LocalTunnelServer private constructor(
    private val listener: ServerSocket,
    private val requestHandler: (LocalTunnelServer, Request) -> Reply
  ) : AutoCloseable {
    @Volatile private var stopped = false
    val requests = CopyOnWriteArrayList<Request>()
    private val clientSockets = java.util.Collections.newSetFromMap(
      java.util.concurrent.ConcurrentHashMap<Socket, Boolean>()
    )
    val port: Int get() = listener.localPort
    private val acceptThread = Thread {
      while (!stopped) {
        try {
          val accepted = listener.accept()
          clientSockets.add(accepted)
          Thread({ serve(accepted) }, "rtmp-tunnel-test-request").apply {
            isDaemon = true
            start()
          }
        } catch (_: IOException) {
          if (!stopped) throw RuntimeException("local test server accept failed")
        }
      }
    }.apply { isDaemon = true; name = "rtmp-tunnel-test-accept"; start() }

    private fun serve(socket: Socket) {
      try {
        socket.soTimeout = 5_000
        if (socket is SSLSocket) socket.startHandshake()
        val input = BufferedInputStream(socket.getInputStream())
        val requestLine = readAsciiLine(input) ?: return
        val parts = requestLine.split(' ')
        if (parts.size < 2) return
        val headers = linkedMapOf<String, String>()
        while (true) {
          val line = readAsciiLine(input) ?: return
          if (line.isEmpty()) break
          val separator = line.indexOf(':')
          if (separator > 0) headers[line.substring(0, separator).trim().lowercase()] =
            line.substring(separator + 1).trim()
        }
        val body = if (headers["transfer-encoding"]?.equals("chunked", true) == true) {
          readChunked(input)
        } else {
          readExact(input, headers["content-length"]?.toIntOrNull() ?: 0)
        }
        val path = try {
          java.net.URI(parts[1]).rawPath ?: parts[1].substringBefore('?')
        } catch (_: Exception) {
          parts[1].substringBefore('?')
        }
        val request = Request(parts[0], path, headers, body)
        requests += request
        val reply = requestHandler(this, request)
        val reason = when (reply.status) {
          200 -> "OK"
          302 -> "Found"
          404 -> "Not Found"
          else -> "Status"
        }
        val output = socket.getOutputStream()
        output.write("HTTP/1.1 ${reply.status} $reason\r\n".toByteArray(Charsets.US_ASCII))
        val responseHeaders = linkedMapOf("Content-Length" to reply.body.size.toString(),
          "Connection" to "close", "Content-Type" to "application/x-fcs")
        responseHeaders.putAll(reply.headers)
        responseHeaders.forEach { (name, value) ->
          output.write("$name: $value\r\n".toByteArray(Charsets.US_ASCII))
        }
        output.write("\r\n".toByteArray(Charsets.US_ASCII))
        output.write(reply.body)
        output.flush()
      } catch (_: Exception) {
        // Wrong-host TLS and client-close tests intentionally terminate requests.
      } finally {
        clientSockets.remove(socket)
        try { socket.close() } catch (_: Exception) { }
      }
    }

    override fun close() {
      stopped = true
      try { listener.close() } catch (_: Exception) { }
      clientSockets.forEach { try { it.close() } catch (_: Exception) { } }
      acceptThread.join(5_000)
    }

    companion object {
      fun http(handler: (Request) -> Reply): LocalTunnelServer =
        LocalTunnelServer(ServerSocket(0)) { _, request -> handler(request) }

      fun httpWithServer(handler: (LocalTunnelServer, Request) -> Reply): LocalTunnelServer =
        LocalTunnelServer(ServerSocket(0), handler)

      fun https(identity: TlsTestIdentity, handler: (Request) -> Reply): LocalTunnelServer =
        LocalTunnelServer(identity.serverContext.serverSocketFactory.createServerSocket(0) as SSLServerSocket) { _, request ->
          handler(request)
        }

      private fun readAsciiLine(input: BufferedInputStream): String? {
        val bytes = ByteArrayOutputStream()
        while (bytes.size() < 32_768) {
          val value = input.read()
          if (value < 0) return if (bytes.size() == 0) null else bytes.toString(Charsets.US_ASCII.name())
          if (value == '\n'.code) break
          if (value != '\r'.code) bytes.write(value)
        }
        if (bytes.size() >= 32_768) throw IOException("test request header exceeded limit")
        return bytes.toString(Charsets.US_ASCII.name())
      }

      private fun readExact(input: BufferedInputStream, size: Int): ByteArray {
        if (size < 0 || size > 16 * 1024 * 1024) throw IOException("invalid test request body length")
        val bytes = ByteArray(size)
        var offset = 0
        while (offset < size) {
          val count = input.read(bytes, offset, size - offset)
          if (count < 0) throw EOFException("truncated test request body")
          offset += count
        }
        return bytes
      }

      private fun readChunked(input: BufferedInputStream): ByteArray {
        val body = ByteArrayOutputStream()
        while (true) {
          val sizeLine = readAsciiLine(input)?.substringBefore(';') ?: throw EOFException("missing chunk size")
          val size = sizeLine.trim().toIntOrNull(16) ?: throw IOException("invalid chunk size")
          if (size == 0) {
            while (readAsciiLine(input)?.isNotEmpty() == true) { }
            break
          }
          body.write(readExact(input, size))
          readAsciiLine(input)
        }
        return body.toByteArray()
      }
    }
  }

}
