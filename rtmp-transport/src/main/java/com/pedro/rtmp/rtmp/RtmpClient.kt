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
import com.pedro.rtmp.utils.socket.RtmpTunnelWriteException
import com.pedro.rtmp.utils.socket.TcpSocket
import com.pedro.rtmp.utils.socket.TcpTunneledSocket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

  private val lifecycleLock = Any()
  private val socketLock = Any()
  private val lifecycleScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  @Volatile private var socket: RtmpSocket? = null
  @Volatile private var socketGeneration = -1L
  private var scope = CoroutineScope(Dispatchers.IO)
  private var scopePing = CoroutineScope(Dispatchers.IO)
  private var job: Job? = null
  private var jobRetry: Job? = null
  private var disconnectJob: Job? = null
  @Volatile private var disconnecting = false
  @Volatile private var shutdownRequested = false
  private val authorizationState = RtmpAuthorizationState()
  private data class DisconnectState(
    val generation: Long,
    val wasStreaming: Boolean,
    val connectionJob: Job?,
    val retryJob: Job?,
    val currentSocket: RtmpSocket?,
    val connectionScope: CoroutineScope,
    val pingScope: CoroutineScope
  )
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

  @Volatile private var doingRetry = false
  private var numRetry = 0
  private var reTries = 0
  private var checkServerAlive = false
  @Volatile private var publishPermitted = false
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
  // Controls read-failure notifications only; transport write failures are always terminal.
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

  /**
   * Stage credentials for a fresh connection. When called during a live/retrying
   * session, the credentials are bound to that session's exact endpoint and are
   * discarded rather than forwarded to a different backup destination.
   */
  fun setAuthorization(user: String?, password: String?) {
    synchronized(lifecycleLock) {
      val sessionBound = isStreaming || jobRetry?.isActive == true
      val destination = if (sessionBound) url else null
      if (sessionBound && destination == null) {
        authorizationState.clear()
        commandsManager.setAuth(null, null)
      } else {
        authorizationState.stage(user, password, destination)
        // Clearing is immediate as well as staged: an auth challenge arriving
        // before the next retry must not reuse the previous command-manager pair.
        if (user == null || password == null) commandsManager.setAuth(null, null)
      }
    }
  }

  fun setReTries(reTries: Int) {
    synchronized(lifecycleLock) {
      numRetry = reTries.coerceAtLeast(0)
      this.reTries = numRetry
    }
  }

  fun shouldRetry(reason: String): Boolean {
    val terminal = RtmpConnectionFailure.isTerminalReason(reason)
    return synchronized(lifecycleLock) {
      doingRetry && !terminal && reTries > 0 && !shutdownRequested && !disconnecting
    }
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

  private fun isCurrentAttempt(generation: Long): Boolean =
    !shutdownRequested && !disconnecting && isStreaming && deliveryStats.isCurrent(generation)

  private suspend fun onCurrentMainThread(generation: Long, action: () -> Unit) {
    onMainThread { if (isCurrentAttempt(generation)) action() }
  }

  private suspend fun onGenerationMainThread(generation: Long, action: () -> Unit) {
    onMainThread { if (deliveryStats.isCurrent(generation)) action() }
  }

  fun connect(url: String?) {
    connect(url, false)
  }

  fun connect(url: String?, isRetry: Boolean) {
    val startingJob = synchronized(lifecycleLock) {
      if (disconnecting) return
      if (isRetry) {
        if (shutdownRequested || !doingRetry || isStreaming || job?.isActive == true) return
        // Keep authentication only for the same complete ingest route. A
        // backup/destination replacement must not inherit another destination's
        // username/password unless the caller staged replacement credentials.
        val sameDestination = RtmpEndpointPolicy.sameDestination(this.url, url)
        val authorization = authorizationState.credentialsForAttempt(
          url, retainActiveForSameDestination = sameDestination
        )
        commandsManager.reset(clearCredentials = true)
        commandsManager.setAuth(authorization?.user, authorization?.password)
      } else {
        if (isStreaming || job?.isActive == true) return
        shutdownRequested = false
        doingRetry = true
        reTries = numRetry
        sessionRequiresTlsScheme = null
        val authorization = authorizationState.credentialsForAttempt(
          url, retainActiveForSameDestination = false
        )
        commandsManager.reset(clearCredentials = true)
        commandsManager.setAuth(authorization?.user, authorization?.password)
      }

      if (!scope.isActive) scope = CoroutineScope(Dispatchers.IO)
      deliveryStats.reset()
      val generation = deliveryStats.generation()
      isStreaming = true
      publishPermitted = false
      tlsEnabled = false
      tunneled = false
      rtmpSender.socket = null
      deliveryStats.stageIfCurrent(generation, DeliveryStats.Stage.IDLE)
      scope.launch(start = CoroutineStart.LAZY) {
        runConnection(url, isRetry, generation)
      }.also { job = it }
    }
    startingJob.start()
  }

  private suspend fun runConnection(url: String?, isRetry: Boolean, generation: Long) {
    if (!isCurrentAttempt(generation)) return
    if (url == null) {
      failEndpoint(generation, "RTMP endpoint rejected (ENDPOINT_INVALID)")
      return
    }
    this.url = url
    // ConnectChecker's legacy argument is named URL; never pass it a publish key,
    // custom query, credentials, or any caller-controlled URL component.
    onCurrentMainThread(generation) { connectChecker.onConnectionStarted("RTMP endpoint") }

    val endpoint = RtmpEndpointPolicy.parse(url, allowTunneled = true)
    if (endpoint == null) {
      failEndpoint(generation, "RTMP endpoint rejected (ENDPOINT_INVALID)")
      return
    }
    deliveryStats.stageIfCurrent(generation, DeliveryStats.Stage.ENDPOINT_VALIDATED)
    val retryPermitted = synchronized(lifecycleLock) {
      if (!isCurrentAttempt(generation)) return@synchronized false
      val requiredScheme = sessionRequiresTlsScheme
      if (requiredScheme == null) {
        sessionRequiresTlsScheme = endpoint.scheme
        true
      } else if (!RtmpEndpointPolicy.permitsReconnect(requiredScheme, endpoint.scheme)) {
        false
      } else {
        if (endpoint.isSecure && !requiredScheme.endsWith('s')) {
          // Once a retry has moved a session to TLS, later retries may not fall back to cleartext.
          sessionRequiresTlsScheme = endpoint.scheme
        }
        true
      }
    }
    if (!retryPermitted) {
      failEndpoint(generation, "RTMP reconnect rejected (TLS_DOWNGRADE_BLOCKED)")
      return
    }

    val urlParser = try {
      UrlParser.parse(endpoint.normalizedUrl, validSchemes)
    } catch (_: Exception) {
      failEndpoint(generation, "RTMP endpoint rejected (ENDPOINT_INVALID)")
      return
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
      failEndpoint(generation, "RTMP endpoint rejected (ENDPOINT_INVALID)")
      return
    }

    try {
      establishConnection(generation)
      val activeSocket = ownedSocket(generation)
      commandsManager.sendChunkSize(activeSocket)
      commandsManager.sendConnect("", activeSocket)
      deliveryStats.stageIfCurrent(generation, DeliveryStats.Stage.CONNECT_REQUEST_SENT)
      while (isCurrentAttempt(generation) && !publishPermitted) {
        handleMessages(generation)
      }
      if (!isCurrentAttempt(generation)) return
      if (shouldSendPings) {
        pingTs.set(TimeUtils.getCurrentTimeMicro())
        commandsManager.sendPing(ownedSocket(generation))
      }
      handleServerPackets(generation)
    } catch (error: Exception) {
      if (error is java.util.concurrent.CancellationException || !isCurrentAttempt(generation)) return
      val message = RtmpConnectionFailure.safeMessage(error, deliveryStats.currentStage())
      closeOwnedSocket(generation)
      rtmpSender.socket = null
      Log.e(TAG, "RTMP connection failure: $message")
      onCurrentMainThread(generation) { connectChecker.onConnectionFailed(message) }
    }
  }

  private suspend fun failEndpoint(generation: Long, message: String) {
    val failed = synchronized(lifecycleLock) {
      if (!deliveryStats.isCurrent(generation) || shutdownRequested || disconnecting) return
      isStreaming = false
      publishPermitted = false
      authorizationState.clear()
      commandsManager.reset(clearCredentials = true)
      true
    }
    if (failed) onGenerationMainThread(generation) { connectChecker.onConnectionFailed(message) }
  }

  private suspend fun handleServerPackets(generation: Long) {
    while (scope.isActive && isCurrentAttempt(generation)) {
      val error = runCatching {
        if (isAlive(generation)) {
          // The RTMPT idle request is the transport's receive path as well as
          // its bounded wait; processing it prevents both a spin loop and
          // missed server-side close/unpublish messages.
          handleMessages(generation)
        } else {
          deliveryStats.eventIfCurrent(generation, DeliveryStats.Event.READ_FAILED)
          onCurrentMainThread(generation) {
            connectChecker.onConnectionFailed("No response from server")
          }
          closeOwnedSocket(generation)
          rtmpSender.socket = null
          scope.cancel()
        }
      }.exceptionOrNull()
      if (error != null && isCurrentAttempt(generation)) {
        if (error is RtmpTunnelWriteException) {
          deliveryStats.eventIfCurrent(generation, DeliveryStats.Event.WRITE_FAILED)
          val message = RtmpConnectionFailure.safeMessage(error, deliveryStats.currentStage())
          onCurrentMainThread(generation) {
            connectChecker.onConnectionFailed(message)
          }
          closeOwnedSocket(generation)
          rtmpSender.socket = null
          scope.cancel()
        } else if (reportReadFailure(error,
            RtmpConnectionFailure.isTimeout(error), shouldFailOnRead, deliveryStats, generation) {
            val message = RtmpConnectionFailure.safeMessage(error, deliveryStats.currentStage())
            onCurrentMainThread(generation) { connectChecker.onConnectionFailed(message) }
          } && isCurrentAttempt(generation)) {
          closeOwnedSocket(generation)
          rtmpSender.socket = null
          scope.cancel()
        }
      }
    }
  }

  /*
    Send a heartbeat to know if server is alive using Echo Protocol.
    Your firewall could block it.
   */
  private fun isAlive(generation: Long): Boolean {
    val current = ownedSocketOrNull(generation) ?: return false
    val connected = current.isConnected()
    if (!checkServerAlive) return connected
    val reachable = current.isReachable()
    return if (connected && !reachable) false else connected
  }

  private fun ownsSocket(generation: Long, candidate: RtmpSocket): Boolean = synchronized(socketLock) {
    socketGeneration == generation && socket === candidate && isCurrentAttempt(generation)
  }

  private fun ownedSocketOrNull(generation: Long): RtmpSocket? {
    if (!isCurrentAttempt(generation)) return null
    return synchronized(socketLock) {
      if (socketGeneration == generation && isCurrentAttempt(generation)) socket else null
    }
  }

  private fun ownedSocket(generation: Long): RtmpSocket = ownedSocketOrNull(generation)
    ?: throw java.util.concurrent.CancellationException("RTMP connection attempt was retired")

  private fun installSocket(generation: Long, candidate: RtmpSocket): Boolean = synchronized(socketLock) {
    if (!isCurrentAttempt(generation) || socket != null) false else {
      socket = candidate
      socketGeneration = generation
      true
    }
  }

  private suspend fun closeOwnedSocket(generation: Long) {
    val current = synchronized(socketLock) {
      if (socketGeneration != generation) null else socket.also {
        socket = null
        socketGeneration = -1L
      }
    }
    current?.close()
  }

  @Throws(IOException::class)
  private suspend fun establishConnection(generation: Long) {
    if (!isCurrentAttempt(generation)) throw java.util.concurrent.CancellationException()
    deliveryStats.stageIfCurrent(generation, DeliveryStats.Stage.SOCKET_CONNECTING)
    val candidate = if (tunneled) {
      TcpTunneledSocket(commandsManager.host, commandsManager.port, tlsEnabled, certificates)
    } else {
      TcpSocket(socketType, commandsManager.host, commandsManager.port, tlsEnabled,
        socketTimeout, tlsHostVerification, certificates)
    }
    if (!installSocket(generation, candidate)) {
      candidate.close()
      throw java.util.concurrent.CancellationException("RTMP connection attempt was superseded")
    }
    try {
      // The socket is registered before DNS/TCP/TLS so shutdown can close the
      // exact connection attempt while those blocking operations are pending.
      candidate.connect()
      if (!ownsSocket(generation, candidate)) throw java.util.concurrent.CancellationException()
      if (!candidate.isConnected()) throw IOException("RTMP transport did not connect")
      deliveryStats.stageIfCurrent(generation, DeliveryStats.Stage.TRANSPORT_ESTABLISHED)
      if (tlsEnabled) deliveryStats.stageIfCurrent(generation, DeliveryStats.Stage.TLS_VERIFIED)
      val timestamp = TimeUtils.getCurrentTimeMillis() / 1000
      val handshake = Handshake()
      if (!handshake.sendHandshake(candidate)) throw IOException("RTMP handshake failed")
      if (!ownsSocket(generation, candidate)) throw java.util.concurrent.CancellationException()
      deliveryStats.stageIfCurrent(generation, DeliveryStats.Stage.RTMP_HANDSHAKE_COMPLETE)
      commandsManager.timestamp = timestamp.toInt()
      commandsManager.startTs = TimeUtils.getCurrentTimeNano() / 1000
    } catch (error: Exception) {
      val owned = synchronized(socketLock) {
        if (socketGeneration == generation && socket === candidate) {
          socket = null
          socketGeneration = -1L
          true
        } else false
      }
      if (owned) candidate.close()
      throw error
    }
  }

  /**
   * Read all messages from server and response to it
   */
  @Throws(IOException::class)
  private suspend fun handleMessages(generation: Long) {
    var socket = ownedSocket(generation)

    val message = commandsManager.readMessageResponse(socket)
    if (!isCurrentAttempt(generation)) return
    commandsManager.checkAndSendAcknowledgement(socket)
    if (!isCurrentAttempt(generation)) return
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
              val pingSocket = socket
              scopePing.launch {
                delay(1000.milliseconds)
                if (ownsSocket(generation, pingSocket)) {
                  pingTs.set(TimeUtils.getCurrentTimeMicro())
                  commandsManager.sendPing(pingSocket)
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
                if (!isCurrentAttempt(generation)) return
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
                    closeOwnedSocket(generation)
                    commandsManager.reset(clearCredentials = false)
                    establishConnection(generation)
                    socket = ownedSocket(generation)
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
                      closeOwnedSocket(generation)
                      commandsManager.reset(clearCredentials = false)
                      establishConnection(generation)
                      socket = ownedSocket(generation)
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
            } catch (error: Exception) {
              if (error is java.util.concurrent.CancellationException) throw error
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
                  if (!isCurrentAttempt(generation)) return
                  rtmpSender.socket = ownedSocket(generation)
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
            } catch (error: Exception) {
              if (error is java.util.concurrent.CancellationException) throw error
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

  private fun beginDisconnectLocked(clear: Boolean): DisconnectState? {
    if (disconnecting) return null
    disconnecting = true
    if (clear) {
      shutdownRequested = true
      doingRetry = false
      authorizationState.clear()
    }
    val wasStreaming = isStreaming
    isStreaming = false
    publishPermitted = false
    val retiredGeneration = deliveryStats.retire()
    val connectionJob = job.also { job = null }
    connectionJob?.cancel()
    val currentSocket = synchronized(socketLock) {
      socket.also {
        socket = null
        socketGeneration = -1L
      }
    }
    rtmpSender.socket = null
    val retryJob = if (clear) jobRetry.also { jobRetry = null } else null
    retryJob?.cancel()
    return DisconnectState(retiredGeneration, wasStreaming, connectionJob, retryJob,
      currentSocket, scope, scopePing)
  }

  private suspend fun performDisconnect(state: DisconnectState, requestedClear: Boolean) {
    val cleanupOwner = currentCoroutineContext()[Job]
    withContext(NonCancellable) {
      var clearAtStop = requestedClear || shutdownRequested
      var shouldNotify = false
      try {
        // Close first: it releases blocking connect/read/write calls before any
        // joins. Each socket instance is detached and owned by this generation.
        try { state.currentSocket?.close() } catch (_: Exception) { }
        state.connectionScope.cancel()
        state.pingScope.cancel()
        state.connectionJob?.cancelAndJoin()
        state.retryJob?.let { retry ->
          if (retry !== currentCoroutineContext()[Job]) retry.cancelAndJoin()
        }
        clearAtStop = requestedClear || shutdownRequested
        if (state.wasStreaming) runCatching { rtmpSender.stop(clearAtStop) }
        else if (clearAtStop) rtmpSender.clearCache()
      } finally {
        synchronized(lifecycleLock) {
          val finalClear = requestedClear || shutdownRequested
          if (finalClear && !clearAtStop) rtmpSender.clearCache()
          commandsManager.reset(clearCredentials = finalClear)
          if (finalClear) {
            reTries = numRetry
            doingRetry = false
            shouldNotify = true
          }
          if (scope === state.connectionScope) scope = CoroutineScope(Dispatchers.IO)
          if (scopePing === state.pingScope) scopePing = CoroutineScope(Dispatchers.IO)
          publishPermitted = false
          isStreaming = false
          disconnecting = false
          if (disconnectJob === cleanupOwner) disconnectJob = null
          rtt = 0
        }
        deliveryStats.eventIfCurrent(state.generation, DeliveryStats.Event.DISCONNECTED)
      }
      if (shouldNotify) {
        runCatching {
          onMainThread {
            if (deliveryStats.isCurrent(state.generation) && shutdownRequested) connectChecker.onDisconnect()
          }
        }
      }
    }
  }

  @JvmOverloads
  fun reConnect(delay: Long, backupUrl: String? = null) {
    val reconnectJob = synchronized(lifecycleLock) {
      if (!doingRetry || shutdownRequested || disconnecting || reTries <= 0 || jobRetry?.isActive == true) return
      reTries--
      val reconnectUrl = backupUrl ?: url
      lifecycleScope.launch(start = CoroutineStart.LAZY) {
        val retryOwner = currentCoroutineContext()[Job]
        try {
          disconnect(clear = false)
          delay(delay.coerceAtLeast(0L).milliseconds)
          if (synchronized(lifecycleLock) { shutdownRequested || !doingRetry }) return@launch
          connect(reconnectUrl, true)
        } finally {
          synchronized(lifecycleLock) {
            if (jobRetry === retryOwner) jobRetry = null
          }
        }
      }.also { jobRetry = it }
    }
    reconnectJob.start()
  }

  fun disconnect() {
    val cleanupJob = synchronized(lifecycleLock) {
      // Even a no-op/already-complete disconnect is an explicit credential
      // retirement boundary for any credentials staged for a future target.
      authorizationState.clear()
      if (shutdownRequested && !isStreaming && !disconnecting && disconnectJob?.isActive != true) return
      shutdownRequested = true
      doingRetry = false
      if (disconnecting) {
        jobRetry?.cancel()
        return
      }
      val state = beginDisconnectLocked(clear = true) ?: return
      lifecycleScope.launch(start = CoroutineStart.LAZY) {
        performDisconnect(state, requestedClear = true)
      }.also { disconnectJob = it }
    }
    cleanupJob.start()
  }

  private suspend fun disconnect(clear: Boolean) {
    val state = synchronized(lifecycleLock) {
      if (disconnecting) return
      if (clear) {
        shutdownRequested = true
        doingRetry = false
      }
      beginDisconnectLocked(clear)
    } ?: return
    performDisconnect(state, requestedClear = clear)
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
