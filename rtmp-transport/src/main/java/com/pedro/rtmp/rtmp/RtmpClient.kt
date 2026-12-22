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

package com.pedro.rtmp.rtmp

import android.media.MediaCodec
import android.util.Log
import com.pedro.common.AudioCodec
import com.pedro.common.ConnectChecker
import com.pedro.common.TimeUtils
import com.pedro.common.UrlParser
import com.pedro.common.VideoCodec
import com.pedro.common.frame.MediaFrame
import com.pedro.common.onMainThread
import com.pedro.common.socket.base.SocketType
import com.pedro.common.socket.base.StreamSocket
import com.pedro.common.toMediaFrameInfo
import com.pedro.rtmp.rtmp.message.Abort
import com.pedro.rtmp.rtmp.message.Acknowledgement
import com.pedro.rtmp.rtmp.message.Aggregate
import com.pedro.rtmp.rtmp.message.MessageType
import com.pedro.rtmp.rtmp.message.SetChunkSize
import com.pedro.rtmp.rtmp.message.SetPeerBandwidth
import com.pedro.rtmp.rtmp.message.WindowAcknowledgementSize
import com.pedro.rtmp.rtmp.message.Command
import com.pedro.rtmp.rtmp.message.control.Type
import com.pedro.rtmp.rtmp.message.control.UserControl
import com.pedro.rtmp.utils.AuthUtil
import com.pedro.rtmp.utils.socket.RtmpSocket
import com.pedro.rtmp.utils.socket.TcpSocket
import com.pedro.rtmp.utils.socket.TcpTunneledSocket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.TrustManager
import kotlin.time.Duration.Companion.milliseconds

/**
 * Created by pedro on 8/04/21.
 */
class RtmpClient(private val connectChecker: ConnectChecker) {

  private val TAG = "RtmpClient"

  private val validSchemes = arrayOf("rtmp", "rtmps", "rtmpt", "rtmpts")

  private var socket: RtmpSocket? = null
  private var scope = CoroutineScope(Dispatchers.IO)
  private var scopeRetry = CoroutineScope(Dispatchers.IO)
  private var scopePing = CoroutineScope(Dispatchers.IO)
  private var job: Job? = null
  private var jobRetry: Job? = null
  private val commandsManager = CommandsManagerImp()
  private val rtmpSender = RtmpSender(connectChecker, commandsManager)

  @Volatile
  var isStreaming = false
    private set

  private var url: String? = null
  private var sessionRequiresTlsScheme: String? = null
  private var tlsEnabled = false
  private var certificates: TrustManager? = null
  private var tunneled = false

  private var doingRetry = false
  private var numRetry = 0
  private var reTries = 0
  private var checkServerAlive = false
  private var publishPermitted = false
  private var ignoredCommandReceived: ((String) -> Unit)? = null

  val droppedAudioFrames: Long
    get() = rtmpSender.getDroppedAudioFrames()
  val droppedVideoFrames: Long
    get() = rtmpSender.getDroppedVideoFrames()

  val cacheSize: Int
    get() = rtmpSender.getCacheSize()
  val sentAudioFrames: Long
    get() = rtmpSender.getSentAudioFrames()
  val sentVideoFrames: Long
    get() = rtmpSender.getSentVideoFrames()
  val bytesSend: Long
    get() = rtmpSender.getBytesSend()
  var socketType = SocketType.JAVA
  /** Legacy control retained for API compatibility; RTMPS verification is always enforced. */
  var tlsHostVerification = true
  var socketTimeout = StreamSocket.DEFAULT_TIMEOUT
  // EOF/read failure after publish must never silently leave the app LIVE.
  var shouldFailOnRead = true
  val deliveryStats: DeliveryStats get() = rtmpSender.deliveryStats
  var shouldSendPings = false
  var rtt = 0 //in micro
    private set
  private val pingTs = AtomicLong(0)

  /**
   * Add certificates for TLS connection
   */
  fun addCertificates(certificates: TrustManager?) {
    this.certificates = certificates
  }

  fun setVideoCodec(videoCodec: VideoCodec) {
    if (!isStreaming) {
      commandsManager.videoCodec = videoCodec
    }
  }

  fun setAudioCodec(audioCodec: AudioCodec) {
    if (!isStreaming) {
      commandsManager.audioCodec = audioCodec
    }
  }

  fun setIgnoredCommandCallback(callback: ((String) -> Unit)?) {
    ignoredCommandReceived = callback
  }

  /**
   * Check periodically if server is alive using Echo protocol.
   */
  fun setCheckServerAlive(enabled: Boolean) {
    checkServerAlive = enabled
  }

  fun shouldSendPings(enabled: Boolean) {
    shouldSendPings = enabled
  }

  /**
   * Must be called before connect
   */
  fun setOnlyAudio(onlyAudio: Boolean) {
    commandsManager.audioDisabled = false
    commandsManager.videoDisabled = onlyAudio
  }

  /**
   * Must be called before connect
   */
  fun setOnlyVideo(onlyVideo: Boolean) {
    commandsManager.videoDisabled = false
    commandsManager.audioDisabled = onlyVideo
  }

  fun forceIncrementalTs(enabled: Boolean) {
    if (enabled) setDelay(300)
  }

  fun setDelay(millis: Long) {
    rtmpSender.setDelay(millis)
  }

  fun setWriteChunkSize(chunkSize: Int) {
    if (!isStreaming) {
      commandsManager.config.writeChunkSize = chunkSize
    }
  }

  fun setCustomAmfObject(amfObject: Map<String, Any>) {
    commandsManager.customAmfObject = amfObject
  }

  fun setCustomMetadata(metadata: Map<String, Any>) {
    commandsManager.customMetadata = metadata
  }

  fun setAuthorization(user: String?, password: String?) {
    commandsManager.setAuth(user, password)
  }

  fun setReTries(reTries: Int) {
    numRetry = reTries
    this.reTries = reTries
  }

  fun shouldRetry(reason: String): Boolean {
    val terminal = listOf(
      "ENDPOINT_INVALID",
      "TLS_DOWNGRADE_BLOCKED",
      "TLS_CERTIFICATE_HOSTNAME_VALIDATION_FAILED"
    ).any { reason.contains(it) }
    return doingRetry && !terminal && reTries > 0
  }

  fun setAudioInfo(sampleRate: Int, isStereo: Boolean) {
    commandsManager.setAudioInfo(sampleRate, isStereo)
    rtmpSender.setAudioInfo(sampleRate, isStereo)
  }

  fun setVideoInfo(sps: ByteBuffer, pps: ByteBuffer?, vps: ByteBuffer?) {
    Log.i(TAG, "send sps and pps")
    rtmpSender.setVideoInfo(sps, pps, vps)
  }

  fun setVideoResolution(width: Int, height: Int) {
    commandsManager.setVideoResolution(width, height)
  }

  fun setFps(fps: Int) {
    commandsManager.fps = fps
  }

  fun setFlashVersion(flashVersion: String) {
    commandsManager.flashVersion = flashVersion
  }

  private suspend fun onCurrentMainThread(generation: Long, action: () -> Unit) {
    onMainThread { if (deliveryStats.isCurrent(generation)) action() }
  }

  fun connect(url: String?) {
    connect(url, false)
  }

  fun connect(url: String?, isRetry: Boolean) {
    if (!isRetry) {
      doingRetry = true
      sessionRequiresTlsScheme = null
    }
    if (!isStreaming || isRetry) {
      deliveryStats.reset()
      val generation = deliveryStats.generation()
      isStreaming = true
      publishPermitted = false
      tlsEnabled = false
      tunneled = false
      deliveryStats.stageIfCurrent(generation, DeliveryStats.Stage.IDLE)

      job = scope.launch {
        if (url == null) {
          isStreaming = false
          onCurrentMainThread(generation) {
            connectChecker.onConnectionFailed("RTMP endpoint rejected (ENDPOINT_INVALID)")
          }
          return@launch
        }
        this@RtmpClient.url = url
        onCurrentMainThread(generation) {
          connectChecker.onConnectionStarted(url)
        }

        val endpoint = RtmpEndpointPolicy.parse(url, allowTunneled = true)
        if (endpoint == null) {
          isStreaming = false
          onCurrentMainThread(generation) {
            connectChecker.onConnectionFailed("RTMP endpoint rejected (ENDPOINT_INVALID)")
          }
          return@launch
        }
        deliveryStats.stageIfCurrent(generation, DeliveryStats.Stage.ENDPOINT_VALIDATED)
        val originalScheme = sessionRequiresTlsScheme
        if (originalScheme == null) {
          sessionRequiresTlsScheme = endpoint.scheme
        } else if (!RtmpEndpointPolicy.permitsReconnect(originalScheme, endpoint.scheme)) {
          isStreaming = false
          onCurrentMainThread(generation) {
            connectChecker.onConnectionFailed("RTMP reconnect rejected (TLS_DOWNGRADE_BLOCKED)")
          }
          return@launch
        } else if (endpoint.isSecure && !originalScheme.endsWith('s')) {
          // Once a retry has moved a session to TLS, later retries may not fall back to cleartext.
          sessionRequiresTlsScheme = endpoint.scheme
        }
        val urlParser = try {
          UrlParser.parse(endpoint.normalizedUrl, validSchemes)
        } catch (_: Exception) {
          isStreaming = false
          onCurrentMainThread(generation) {
            connectChecker.onConnectionFailed("RTMP endpoint rejected (ENDPOINT_INVALID)")
          }
          return@launch
        }

        tunneled = endpoint.isTunneled
        tlsEnabled = endpoint.isSecure
        commandsManager.host = endpoint.host
        val defaultPort = if (tlsEnabled) 443 else if (tunneled) 80 else 1935
        commandsManager.port = endpoint.port ?: defaultPort
        commandsManager.appName = urlParser.getAppName()
        commandsManager.streamName = urlParser.getStreamName()
        commandsManager.tcUrl = urlParser.getTcUrl()
        if (commandsManager.appName.isEmpty()) {
          isStreaming = false
          onCurrentMainThread(generation) {
            connectChecker.onConnectionFailed("RTMP endpoint rejected (ENDPOINT_INVALID)")
          }
          return@launch
        }

        val user = urlParser.getAuthUser()
        val password = urlParser.getAuthPassword()
        if (user != null && password != null) setAuthorization(user, password)

        val error = runCatching {
          establishConnection(generation)
          val socket = this@RtmpClient.socket ?: throw IOException("RTMP socket unavailable")
          commandsManager.sendChunkSize(socket)
          commandsManager.sendConnect("", socket)
          deliveryStats.stageIfCurrent(generation, DeliveryStats.Stage.CONNECT_REQUEST_SENT)
          // Read until the server accepts publish or this generation is retired.
          while (scope.isActive && deliveryStats.isCurrent(generation) && !publishPermitted) {
            handleMessages(generation)
          }
          if (!deliveryStats.isCurrent(generation)) return@launch
          if (shouldSendPings) {
            pingTs.set(TimeUtils.getCurrentTimeMicro())
            commandsManager.sendPing(socket)
          }
          handleServerPackets(generation)
        }.exceptionOrNull()
        if (error != null) {
          if (error is java.util.concurrent.CancellationException ||
            !deliveryStats.isCurrent(generation) || !isStreaming) return@launch
          val message = RtmpConnectionFailure.safeMessage(error, deliveryStats.currentStage())
          Log.e(TAG, "RTMP connection failure: $message")
          onCurrentMainThread(generation) {
            connectChecker.onConnectionFailed(message)
          }
          return@launch
        }
      }
    }
  }

  private suspend fun handleServerPackets(generation: Long) {
    while (scope.isActive && deliveryStats.isCurrent(generation) && isStreaming) {
      val error = runCatching {
        if (isAlive()) {
          // Direct sockets block in the read. The tunnel branch previously
          // spun without a suspension after publish, consuming an IO core.
          // No HTTP idle requests or synthetic delivery evidence are generated.
          if (!tunneled) handleMessages(generation) else delay(250.milliseconds)
        } else {
          onCurrentMainThread(generation) {
            connectChecker.onConnectionFailed("No response from server")
          }
          if (deliveryStats.isCurrent(generation)) scope.cancel()
        }
      }.exceptionOrNull()
      if (error != null && reportReadFailure(error,
          RtmpConnectionFailure.isTimeout(error), shouldFailOnRead, deliveryStats, generation) {
          val message = RtmpConnectionFailure.safeMessage(error, deliveryStats.currentStage())
          onCurrentMainThread(generation) { connectChecker.onConnectionFailed(message) }
        } && deliveryStats.isCurrent(generation)) scope.cancel()
    }
  }

  /*
    Send a heartbeat to know if server is alive using Echo Protocol.
    Your firewall could block it.
   */
  private fun isAlive(): Boolean {
    val connected = socket?.isConnected() ?: false
    if (!checkServerAlive) return connected
    val reachable = socket?.isReachable() ?: false
    return if (connected && !reachable) false else connected
  }

  @Throws(IOException::class)
  private suspend fun establishConnection(generation: Long) {
    deliveryStats.stageIfCurrent(generation, DeliveryStats.Stage.SOCKET_CONNECTING)
    val socket = if (tunneled) {
      TcpTunneledSocket(commandsManager.host, commandsManager.port, tlsEnabled)
    } else {
      TcpSocket(socketType, commandsManager.host, commandsManager.port, tlsEnabled,
        socketTimeout, tlsHostVerification, certificates)
    }
    this.socket = socket
    socket.connect()
    if (!socket.isConnected()) throw IOException("RTMP transport did not connect")
    deliveryStats.stageIfCurrent(generation, DeliveryStats.Stage.TRANSPORT_ESTABLISHED)
    if (tlsEnabled) deliveryStats.stageIfCurrent(generation, DeliveryStats.Stage.TLS_VERIFIED)
    val timestamp = TimeUtils.getCurrentTimeMillis() / 1000
    val handshake = Handshake()
    if (!handshake.sendHandshake(socket)) throw IOException("RTMP handshake failed")
    deliveryStats.stageIfCurrent(generation, DeliveryStats.Stage.RTMP_HANDSHAKE_COMPLETE)
    commandsManager.timestamp = timestamp.toInt()
    commandsManager.startTs = TimeUtils.getCurrentTimeNano() / 1000
  }

  /**
   * Read all messages from server and response to it
   */
  @Throws(IOException::class)
  private suspend fun handleMessages(generation: Long) {
    var socket = this.socket ?: throw IOException("Invalid socket, Connection failed")

    val message = commandsManager.readMessageResponse(socket)
    if (!deliveryStats.isCurrent(generation)) return
    commandsManager.checkAndSendAcknowledgement(socket)
    when (message.getType()) {
      MessageType.SET_CHUNK_SIZE -> {
        val setChunkSize = message as SetChunkSize
        commandsManager.config.readChunkSize = setChunkSize.chunkSize
        Log.i(TAG, "chunk size configured to ${setChunkSize.chunkSize}")
      }
      MessageType.ACKNOWLEDGEMENT -> {
        val acknowledgement = message as Acknowledgement
      }
      MessageType.WINDOW_ACKNOWLEDGEMENT_SIZE -> {
        val windowAcknowledgementSize = message as WindowAcknowledgementSize
        commandsManager.config.acknowledgementWindowSize = windowAcknowledgementSize.acknowledgementWindowSize
      }
      MessageType.SET_PEER_BANDWIDTH -> {
        val setPeerBandwidth = message as SetPeerBandwidth
        commandsManager.sendWindowAcknowledgementSize(socket)
      }
      MessageType.ABORT -> {
        val abort = message as Abort
      }
      MessageType.AGGREGATE -> {
        val aggregate = message as Aggregate
      }
      MessageType.USER_CONTROL -> {
        val userControl = message as UserControl
        when (val type = userControl.type) {
          Type.PING_REQUEST -> {
            commandsManager.sendPong(userControl.event, socket)
          }
          Type.PONG_REPLY -> {
            Log.i(TAG, "pong received: ${userControl.event.data}")
            if (shouldSendPings) {
              rtt = (TimeUtils.getCurrentTimeMicro() - pingTs.get()).toInt()
              scopePing.launch {
                delay(1000.milliseconds)
                if (isStreaming) {
                  pingTs.set(TimeUtils.getCurrentTimeMicro())
                  commandsManager.sendPing(socket)
                }
              }
            }
          }
          else -> {
            Log.i(TAG, "user control command $type ignored")
          }
        }
      }
      MessageType.COMMAND_AMF0, MessageType.COMMAND_AMF3 -> {
        val command = message as Command
        val commandName = commandsManager.sessionHistory.getName(command.commandId)
        when (command.name) {
          "_result" -> {
            when (commandName) {
              "connect" -> {
                deliveryStats.stageIfCurrent(generation, DeliveryStats.Stage.CONNECT_ACCEPTED)
                if (commandsManager.onAuth) {
                  onCurrentMainThread(generation) { connectChecker.onAuthSuccess() }
                  commandsManager.onAuth = false
                  deliveryStats.stageIfCurrent(generation, DeliveryStats.Stage.AUTHENTICATED)
                }
                commandsManager.createStream(socket)
              }
              "createStream" -> {
                try {
                  commandsManager.streamId = command.getStreamId()
                  deliveryStats.stageIfCurrent(generation, DeliveryStats.Stage.STREAM_CREATED)
                  commandsManager.sendPublish(socket)
                  deliveryStats.stageIfCurrent(generation, DeliveryStats.Stage.PUBLISH_REQUEST_SENT)
                } catch (_: Exception) {
                  Log.e(TAG, "failed to parse createStream response")
                }
              }
            }
            Log.i(TAG, "success response received from ${commandName ?: "unknown command"}")
          }
          "_error" -> {
            try {
              val description = command.getDescription()
              when (commandName) {
                "connect" -> {
                  if (description.contains("reason=authfail") || description.contains("reason=nosuchuser")) {
                    onCurrentMainThread(generation) {
                      connectChecker.onAuthError()
                    }
                  } else if ((commandsManager.user != null && commandsManager.password != null) &&
                    ((description.contains("challenge=") && description.contains("salt=")) //adobe response
                      || description.contains("nonce="))) { //llnw response
                    closeConnection()
                    establishConnection(generation)
                    socket = this.socket ?: throw IOException("RTMP socket unavailable")
                    commandsManager.onAuth = true
                    if (description.contains("challenge=") && description.contains("salt=")) { //create adobe auth
                      val salt = AuthUtil.getSalt(description)
                      val challenge = AuthUtil.getChallenge(description)
                      val opaque = AuthUtil.getOpaque(description)
                      commandsManager.sendConnect(AuthUtil.getAdobeAuthUserResult(commandsManager.user
                          ?: "", commandsManager.password ?: "",
                          salt, challenge, opaque), socket)
                      deliveryStats.stageIfCurrent(generation, DeliveryStats.Stage.CONNECT_REQUEST_SENT)
                    } else if (description.contains("nonce=")) { //create llnw auth
                      val nonce = AuthUtil.getNonce(description)
                      commandsManager.sendConnect(AuthUtil.getLlnwAuthUserResult(commandsManager.user
                          ?: "", commandsManager.password ?: "",
                          nonce, commandsManager.appName), socket)
                      deliveryStats.stageIfCurrent(generation, DeliveryStats.Stage.CONNECT_REQUEST_SENT)
                    }
                  } else if (description.contains("code=403")) {
                    if (description.contains("authmod=adobe")) {
                      closeConnection()
                      establishConnection(generation)
                      socket = this.socket ?: throw IOException("RTMP socket unavailable")
                      Log.i(TAG, "sending auth mode adobe")
                      commandsManager.sendConnect("?authmod=adobe&user=${commandsManager.user}", socket)
                      deliveryStats.stageIfCurrent(generation, DeliveryStats.Stage.CONNECT_REQUEST_SENT)
                    } else if (description.contains("authmod=llnw")) {
                      Log.i(TAG, "sending auth mode llnw")
                      commandsManager.sendConnect("?authmod=llnw&user=${commandsManager.user}", socket)
                      deliveryStats.stageIfCurrent(generation, DeliveryStats.Stage.CONNECT_REQUEST_SENT)
                    }
                  } else {
                    onCurrentMainThread(generation) {
                      connectChecker.onAuthError()
                    }
                  }
                }
                //We can ignore this errors. Some servers fail if this stream is not in use or don't implement this methods.
                "releaseStream", "FCPublish" -> {
                  Log.e(TAG, "server rejected an optional RTMP command")
                }
                else -> {
                  onCurrentMainThread(generation) {
                    connectChecker.onConnectionFailed("RTMP server rejected a command")
                  }
                }
              }
            } catch (_: Exception) {
              Log.e(TAG, "failed to parse server error response")
            }
          }
          "onStatus" -> {
            try {
              when (val code = command.getCode()) {
                "NetStream.Publish.Start" -> {
                  deliveryStats.stageIfCurrent(generation, DeliveryStats.Stage.PUBLISH_ACCEPTED)
                  deliveryStats.eventIfCurrent(generation, DeliveryStats.Event.PUBLISH_ACCEPTED)
                  commandsManager.sendMetadata(socket)
                  onCurrentMainThread(generation) {
                    connectChecker.onConnectionSuccess()
                  }
                  if (!deliveryStats.isCurrent(generation)) return
                  rtmpSender.socket = socket
                  rtmpSender.start()
                  publishPermitted = true
                }
                "NetConnection.Connect.Rejected", "NetStream.Publish.BadName", "NetConnection.Connect.Closed", "NetStream.Publish.Failed",
                "NetConnection.Connect.Failed", "NetStream.Publish.Denied", "NetStream.Publish.Rejected",
                "NetStream.Failed", "NetStream.Unpublish.Success", "NetStream.Play.UnpublishNotify" -> {
                  PublishStatus.failure(code)?.let { deliveryStats.eventIfCurrent(generation, it) }
                  onCurrentMainThread(generation) {
                    connectChecker.onConnectionFailed("RTMP server rejected ($code)")
                  }
                }
                else -> {
                  val message = "RTMP server sent an unrecognized status"
                  Log.i(TAG, message)
                  ignoredCommandReceived?.let { onCurrentMainThread(generation) { it.invoke(message) } }
                }
              }
            } catch (_: Exception) {
              Log.e(TAG, "failed to parse server status response")
            }
          }
          else -> {
            val message = "RTMP server sent an unsupported command"
            Log.i(TAG, message)
            ignoredCommandReceived?.let { onCurrentMainThread(generation) { it.invoke(message) } }
          }
        }
      }
      MessageType.VIDEO, MessageType.AUDIO, MessageType.DATA_AMF0, MessageType.DATA_AMF3,
      MessageType.SHARED_OBJECT_AMF0, MessageType.SHARED_OBJECT_AMF3 -> {
        Log.e(TAG, "unimplemented response for ${message.getType()}. Ignored")
      }
    }
  }

  private suspend fun closeConnection() {
    socket?.close()
    commandsManager.reset()
  }

  @JvmOverloads
  fun reConnect(delay: Long, backupUrl: String? = null) {
    jobRetry = scopeRetry.launch {
      reTries--
      disconnect(false)
      delay(delay.milliseconds)
      val reconnectUrl = backupUrl ?: url
      connect(reconnectUrl, true)
    }
  }

  fun disconnect() {
    CoroutineScope(Dispatchers.IO).launch {
      disconnect(true)
    }
  }

  private suspend fun disconnect(clear: Boolean) {
    val generation = deliveryStats.generation()
    if (isStreaming) rtmpSender.stop(clear)
    runCatching {
      withTimeoutOrNull(100.milliseconds) {
        socket?.let { commandsManager.sendClose(it) }
      }
    }
    closeConnection()
    if (clear) {
      reTries = numRetry
      doingRetry = false
      isStreaming = false
      onCurrentMainThread(generation) {
        deliveryStats.eventIfCurrent(generation, DeliveryStats.Event.DISCONNECTED)
        connectChecker.onDisconnect()
      }
      jobRetry?.cancelAndJoin()
      jobRetry = null
      scopeRetry.cancel()
      scopeRetry = CoroutineScope(Dispatchers.IO)
      scopePing.cancel()
      scopePing = CoroutineScope(Dispatchers.IO)
    }
    job?.cancelAndJoin()
    job = null
    scope.cancel()
    scope = CoroutineScope(Dispatchers.IO)
    publishPermitted = false
    commandsManager.reset()
    rtt = 0
  }

  /** Direct surface pipeline only: its video timestamps are unique and monotonic. */
  fun enableVideoOwnership() = rtmpSender.enableVideoOwnership()

  /** Non-blocking video-only publication barrier; audio is unaffected. */
  fun pauseVideoPublication(): Boolean = rtmpSender.pauseVideoPublication()
  fun videoPublicationIdle(): Boolean = rtmpSender.videoPublicationIdle()
  fun resumeVideoPublication() = rtmpSender.resumeVideoPublication()
  fun invalidatePausedVideoPublication() = rtmpSender.invalidatePausedVideoPublication()

  fun sendVideo(videoBuffer: ByteBuffer, info: MediaCodec.BufferInfo) {
    if (!commandsManager.videoDisabled) {
      rtmpSender.enqueueVideo(videoBuffer, info.toMediaFrameInfo())
    }
  }

  fun sendAudio(audioBuffer: ByteBuffer, info: MediaCodec.BufferInfo) {
    if (!commandsManager.audioDisabled) {
      rtmpSender.sendMediaFrame(audioBuffer, info.toMediaFrameInfo(), MediaFrame.Type.AUDIO)
    }
  }

  @JvmOverloads
  @Throws(IllegalArgumentException::class)
  fun hasCongestion(percentUsed: Float = 20f): Boolean {
    return rtmpSender.hasCongestion(percentUsed)
  }

  fun resetSentAudioFrames() {
    rtmpSender.resetSentAudioFrames()
  }

  fun resetSentVideoFrames() {
    rtmpSender.resetSentVideoFrames()
  }

  fun resetDroppedAudioFrames() {
    rtmpSender.resetDroppedAudioFrames()
  }

  fun resetDroppedVideoFrames() {
    rtmpSender.resetDroppedVideoFrames()
  }

  fun resetBytesSend() {
    rtmpSender.resetBytesSend()
  }

  @Throws(RuntimeException::class)
  fun resizeCache(newSize: Int) {
    rtmpSender.resizeCache(newSize)
  }

  fun setLogs(enable: Boolean) {
    rtmpSender.setLogs(enable)
  }

  fun clearCache() {
    rtmpSender.clearCache()
  }

  fun getItemsInCache(): Int = rtmpSender.getItemsInCache()

  fun getQueueBytesOut(): Long = rtmpSender.getQueueBytesOut()

  /**
   * @param factor values from 0.1f to 1f
   * Set an exponential factor to the bitrate calculation to avoid bitrate spikes
   */
  fun setBitrateExponentialFactor(factor: Float) {
    rtmpSender.setBitrateExponentialFactor(factor)
  }

  /**
   * Get the exponential factor used to calculate the bitrate. Default 1f
   */
  fun getBitrateExponentialFactor() = rtmpSender.getBitrateExponentialFactor()
}
