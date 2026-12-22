package com.jubersaleem.mobilegamingstreamer.chat

import com.jubersaleem.mobilegamingstreamer.direct.DirectQuota
import com.jubersaleem.mobilegamingstreamer.direct.DirectStats
import com.jubersaleem.mobilegamingstreamer.direct.YouTubeSessionTelemetry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deterministic virtual-clock simulation of the production chat coordinator,
 * pre-request reservations, REST parser, message replay filter, Direct stats
 * cadence and local daily ledgers. It is a policy estimate, not a device run
 * or a Google Cloud Console receipt.
 */
class SixHourApiUsageSimulationTest {
    private class SimulationTransport : HttpTransport {
        var nowMs = BASE_WALL_MS
        var serverDelayMs = 5_000L
        var failChatCalls = 0
        var paginationEnabled = false
        var chatCalls = 0
        var statsCalls = 0
        val chatUrls = ArrayList<String>()
        val requestedPageTokens = ArrayList<String?>()

        override fun wallMs(): Long = nowMs

        override fun get(url: String, headers: Map<String, String>): HttpTransport.Result? = when {
            url.contains("/channels?") -> HttpTransport.Result(
                200, """{"items":[{"snippet":{"title":"Simulation channel"}}]}"""
            )
            url.contains("/liveBroadcasts?") -> HttpTransport.Result(
                200, """{"items":[{"snippet":{"liveChatId":"CHAT","title":"Simulation"},"status":{"lifeCycleStatus":"live"}}]}"""
            )
            url.contains("/videos?") -> {
                statsCalls += 1
                HttpTransport.Result(
                    200,
                    """{"items":[{"id":"video","liveStreamingDetails":{"concurrentViewers":"12"},"statistics":{"viewCount":"500","likeCount":"7"}}]}"""
                )
            }
            url.contains("/liveChat/messages") -> {
                chatCalls += 1
                chatUrls += url
                val token = if (url.contains("pageToken=")) {
                    url.substringAfter("pageToken=").substringBefore('&')
                } else null
                requestedPageTokens += token
                if (failChatCalls > 0) {
                    failChatCalls -= 1
                    null
                } else {
                    val paginatedSecondPage = paginationEnabled && token == "page-2"
                    val messageId = when {
                        paginatedSecondPage -> "rest-page-2"
                        paginationEnabled && chatCalls == 1 -> "grpc-message" // intentional cross-transport replay
                        else -> "rest-$chatCalls"
                    }
                    val nextPage = if (paginationEnabled && chatCalls == 1) "\"nextPageToken\":\"page-2\"," else ""
                    HttpTransport.Result(
                        200,
                        """{"items":[{"id":"$messageId","snippet":{"type":"textMessageEvent","textMessageDetails":{"messageText":"message-$messageId"}},"authorDetails":{"displayName":"Viewer"}}],$nextPage"pollingIntervalMillis":$serverDelayMs}"""
                    )
                }
            }
            else -> HttpTransport.Result(404, "{}")
        }

        override fun postForm(url: String, fields: Map<String, String>): HttpTransport.Result? = null
        override fun postJson(url: String, headers: Map<String, String>, body: String): HttpTransport.Result? = null
    }

    private data class RestAttempt(
        val reservation: ChatSessionQuotaGuard.Result,
        val outcome: YouTubeChatApi.ApiOutcome<YouTubeChatApi.ChatPage>? = null
    )

    private data class StatsSummary(
        val pollTimesMs: List<Long>,
        val encodedDailyLedger: String?,
        val pollCount: Int
    )

    private class SessionSimulation(
        grpcAvailable: Boolean = true,
        plannedTargetUnits: Int = ChatSessionQuotaGuard.DEFAULT_PLANNED_TARGET_UNITS,
        hardLimitUnits: Int = ChatSessionQuotaGuard.DEFAULT_HARD_LIMIT_UNITS,
        private val dayCap: Int = YouTubeChatApi.DEFAULT_DAY_CAP,
        val transport: SimulationTransport = SimulationTransport()
    ) {
        val coordinator = YouTubeChatTransportCoordinator(grpcAvailable = grpcAvailable)
        val apiLedger = YouTubeApiRequestLedger()
        val quota = ChatSessionQuotaGuard(plannedTargetUnits, hardLimitUnits)
        val messageDeduplicator = ChatMessageDeduplicator()
        var dailyChatLedger = ChatQuotaLedger()
            private set
        var nowMs = 0L
        var deliveredMessages = 0
            private set
        var duplicateDeliveries = 0
            private set
        var restOverlapCount = 0
            private set
        val restAttemptTimesMs = ArrayList<Long>()
        private var restInFlight = false
        private var pageToken: String? = null

        init { quota.bind(SESSION_WALL_MS) }

        fun recordSetup(): Boolean {
            if (start("channels.list", YouTubeChatApi.COST_CHANNEL_LIST) != ChatSessionQuotaGuard.Result.ACCEPTED) return false
            val identity = YouTubeChatApi.fetchOwnChannelTitle(transport, "simulation-token")
            finish("channels.list", identity)
            if (identity !is YouTubeChatApi.ApiOutcome.Ok) return false

            if (start("liveBroadcasts.list", YouTubeChatApi.COST_BROADCAST_LIST) != ChatSessionQuotaGuard.Result.ACCEPTED) return false
            val resolution = YouTubeChatApi.resolveLiveChatId(transport, "simulation-token")
            finish("liveBroadcasts.list", resolution)
            return resolution is YouTubeChatApi.ApiOutcome.Ok && !resolution.value.isNullOrBlank()
        }

        fun openGrpcWithData(messages: List<ChatMessage> = emptyList()): ChatSessionQuotaGuard.Result {
            val reservation = start(
                "liveChatMessages.streamList", YouTubeChatApi.COST_CHAT_LIST,
                ChatSessionQuotaGuard.Priority.RECOVERY_OR_USER_ACTION
            )
            if (reservation != ChatSessionQuotaGuard.Result.ACCEPTED) return reservation
            coordinator.grpcOpenAttemptStarted(nowMs)
            coordinator.grpcConnectionReady()
            nowMs += 1L
            coordinator.grpcPageReceived(nowMs) // actual StreamList page is the success boundary
            apiLedger.responseObserved("liveChatMessages.streamList", success = true)
            deliver("CHAT", messages)
            transport.nowMs = BASE_WALL_MS + nowMs
            return reservation
        }

        /** A later failure on an already-open StreamList RPC is not a new API attempt. */
        fun failCurrentGrpc(kind: YouTubeChatTransportCoordinator.FailureKind):
            YouTubeChatTransportCoordinator.FailureAction {
            coordinator.recordStreamTerminated()
            return coordinator.grpcFailed(nowMs, kind, jitterMs = 0L)
        }

        /** One new streamList call. A quiet READY channel may time out without a data page. */
        fun openGrpcFailure(
            kind: YouTubeChatTransportCoordinator.FailureKind,
            timeoutMs: Long = 0L
        ): Pair<ChatSessionQuotaGuard.Result, YouTubeChatTransportCoordinator.FailureAction?> {
            val reservation = start(
                "liveChatMessages.streamList", YouTubeChatApi.COST_CHAT_LIST,
                ChatSessionQuotaGuard.Priority.RECOVERY_OR_USER_ACTION
            )
            if (reservation != ChatSessionQuotaGuard.Result.ACCEPTED) return reservation to null
            coordinator.grpcOpenAttemptStarted(nowMs)
            coordinator.grpcConnectionReady()
            val failureAt = nowMs + timeoutMs
            if (timeoutMs > 0L) assertTrue(coordinator.grpcConnectionTimedOut(failureAt))
            coordinator.recordStreamTerminated()
            val action = coordinator.grpcFailed(failureAt, kind, jitterMs = 0L)
            if (timeoutMs > 0L) {
                apiLedger.attemptOutcomeUnknown("liveChatMessages.streamList")
            } else {
                apiLedger.responseObserved("liveChatMessages.streamList", success = false)
            }
            nowMs = failureAt
            transport.nowMs = BASE_WALL_MS + nowMs
            return reservation to action
        }

        fun rest(freshnessMs: Long = YouTubeChatApi.FRESHNESS_DEFAULT_MS): RestAttempt {
            val reservation = start("liveChatMessages.list", YouTubeChatApi.COST_CHAT_LIST)
            if (reservation != ChatSessionQuotaGuard.Result.ACCEPTED) return RestAttempt(reservation)
            if (restInFlight) restOverlapCount += 1
            restInFlight = true
            restAttemptTimesMs += nowMs
            coordinator.restRequestStarted()
            transport.nowMs = BASE_WALL_MS + nowMs
            val outcome = try {
                YouTubeChatApi.listMessages(
                    transport, "simulation-token", "CHAT", pageToken, transport.wallMs()
                )
            } catch (_: Exception) {
                YouTubeChatApi.ApiOutcome.TransportFailed
            } finally {
                restInFlight = false
            }
            finish("liveChatMessages.list", outcome)
            when (outcome) {
                is YouTubeChatApi.ApiOutcome.Ok -> {
                    coordinator.restResponseReceived(
                        nowMs,
                        outcome.value.pollDelayMs,
                        freshnessMs,
                        hasNextPageToken = !outcome.value.nextPageToken.isNullOrBlank()
                    )
                    pageToken = outcome.value.nextPageToken
                    deliver("CHAT", outcome.value.messages)
                }
                is YouTubeChatApi.ApiOutcome.Error -> coordinator.restRequestFailed(
                    nowMs, ChatBackoff.delayFor(1)
                )
                YouTubeChatApi.ApiOutcome.TransportFailed -> coordinator.restRequestFailed(
                    nowMs, ChatBackoff.delayFor(1)
                )
            }
            return RestAttempt(reservation, outcome)
        }

        fun deliver(chatId: String, messages: List<ChatMessage>) {
            val accepted = messageDeduplicator.filter(chatId, messages)
            duplicateDeliveries += messages.size - accepted.size
            deliveredMessages += accepted.size
        }

        fun advance(waitMs: Long, limitMs: Long = Long.MAX_VALUE) {
            nowMs = (nowMs + waitMs.coerceAtLeast(1L)).coerceAtMost(limitMs)
            transport.nowMs = BASE_WALL_MS + nowMs
        }

        private fun start(
            method: String,
            cost: Int,
            priority: ChatSessionQuotaGuard.Priority = ChatSessionQuotaGuard.Priority.ROUTINE
        ): ChatSessionQuotaGuard.Result {
            val reservation = quota.reserve(SESSION_WALL_MS, cost, priority) {
                val next = dailyChatLedger.trySpend(BASE_WALL_MS + nowMs, cost, dayCap)
                if (next == null) false else {
                    dailyChatLedger = next
                    true
                }
            }
            if (reservation == ChatSessionQuotaGuard.Result.ACCEPTED) {
                apiLedger.reservationAccepted(method, cost)
                apiLedger.requestStarted(method)
            } else {
                apiLedger.localRefusal(method)
            }
            return reservation
        }

        private fun finish(method: String, outcome: YouTubeChatApi.ApiOutcome<*>) {
            when (outcome) {
                is YouTubeChatApi.ApiOutcome.Ok -> apiLedger.responseObserved(method, success = true)
                is YouTubeChatApi.ApiOutcome.Error -> apiLedger.responseObserved(method, success = false)
                YouTubeChatApi.ApiOutcome.TransportFailed -> apiLedger.attemptOutcomeUnknown(method)
            }
        }
    }

    /** Lower bound only: the official server closes StreamList calls after about ten seconds. */
    @Test
    fun hypotheticalPersistentGrpcSessionIsAOneOpenLowerBoundWithSeparateStats() {
        YouTubeChatApi.resetApiBaseForTestOnly()
        val simulation = SessionSimulation()
        assertTrue(simulation.recordSetup())
        assertEquals(
            ChatSessionQuotaGuard.Result.ACCEPTED,
            simulation.openGrpcWithData(listOf(message("grpc-message", "hello")))
        )
        var at = 20_001L
        while (at < SIX_HOURS_MS) {
            simulation.nowMs = at
            simulation.coordinator.grpcPageReceived(at) // pushed data, no new streamList method call
            at += 20_000L
        }
        val stats = simulateStats(
            simulation.transport, simulation.apiLedger,
            YouTubeSessionTelemetry.StatsMode.NORMAL, SIX_HOURS_MS
        )
        val stream = simulation.coordinator.snapshot(SIX_HOURS_MS)
        val usage = simulation.apiLedger.snapshot()

        assertEquals(1, stream.grpcOpenAttempts)
        assertEquals(0, stream.reconnectAttempts)
        assertEquals(0, stream.restRequests)
        assertEquals(0, stream.fallbackTransitions)
        assertEquals(72, stats.pollCount)
        assertEquals(listOf(0L, 300_000L), stats.pollTimesMs.take(2))
        assertEquals(7, simulation.quota.snapshot().estimatedReservedUnits) // setup 2 + one StreamList open 5
        assertEquals(79, usage.estimatedUnits) // chat setup/open 7 + 72 separate videos.list units
        assertEquals(75, usage.transportAttempts) // channels 1 + broadcasts 1 + streamList 1 + videos.list 72
        assertEquals(0, usage.localRefusals)
        assertEquals(0, usage.externallyConfirmedRequests)
        assertEquals(0, simulation.restOverlapCount)
        assertEquals(0, simulation.duplicateDeliveries)
        assertEquals(72, DirectQuota.spentToday(stats.encodedDailyLedger, BASE_WALL_MS + SIX_HOURS_MS))
        assertEquals(72, usage.methods.getValue("videos.list").transportAttempts)
        assertEquals(1, usage.methods.getValue("channels.list").transportAttempts)
        assertEquals(1, usage.methods.getValue("liveBroadcasts.list").transportAttempts)
        assertEquals(1, usage.methods.getValue("liveChatMessages.streamList").transportAttempts)
        assertEquals(0, usage.methods["liveChatMessages.list"]?.transportAttempts ?: 0)

        println("SIM persistent-grpc-lower-bound: opens=${stream.grpcOpenAttempts}, reconnects=${stream.reconnectAttempts}, REST=0, stats=${stats.pollCount}, chatSessionUnits=${simulation.quota.snapshot().estimatedReservedUnits}, estimatedUnits=${usage.estimatedUnits}, appAttempts=${usage.transportAttempts}, localRefusals=${usage.localRefusals}, googleConfirmed=${usage.externallyConfirmedRequests}, duplicates=${simulation.duplicateDeliveries}, overlap=${simulation.restOverlapCount}")
        println("SIM persistent-grpc-methods: ${formatMethods(usage)}")
    }

    @Test
    fun sixHourDocumentedShortLivedGrpcStreamsUsePacedRestAndBoundedProbes() {
        YouTubeChatApi.resetApiBaseForTestOnly()
        val simulation = SessionSimulation().apply { transport.paginationEnabled = true }
        assertTrue(simulation.recordSetup())
        assertEquals(ChatSessionQuotaGuard.Result.ACCEPTED,
            simulation.openGrpcWithData(listOf(message("grpc-first", "first"))))

        // Google documents StreamList as a short-lived RPC that normally closes
        // around ten seconds. A clean close must not become a rapid reopen loop.
        simulation.nowMs = 10_000L
        assertEquals(YouTubeChatTransportCoordinator.FailureAction.USE_REST,
            simulation.failCurrentGrpc(YouTubeChatTransportCoordinator.FailureKind.SERVER_CLOSED))
        assertTrue(simulation.coordinator.snapshot(simulation.nowMs).fallbackActive)

        var probeIndex = 0
        var steps = 0
        while (simulation.nowMs < SIX_HOURS_MS && steps++ < 10_000) {
            when (val plan = simulation.coordinator.next(simulation.nowMs)) {
                else -> when (plan.transport) {
                    YouTubeChatTransportCoordinator.ReceiveTransport.WAIT ->
                        simulation.advance(plan.waitMs, SIX_HOURS_MS)
                    YouTubeChatTransportCoordinator.ReceiveTransport.REST -> {
                        val attempt = simulation.rest()
                        assertEquals(ChatSessionQuotaGuard.Result.ACCEPTED, attempt.reservation)
                        assertTrue(attempt.outcome is YouTubeChatApi.ApiOutcome.Ok)
                    }
                    YouTubeChatTransportCoordinator.ReceiveTransport.GRPC -> {
                        val opened = simulation.openGrpcWithData(
                            listOf(message("grpc-probe-${++probeIndex}", "probe"))
                        )
                        assertEquals(ChatSessionQuotaGuard.Result.ACCEPTED, opened)
                        simulation.nowMs += 10_000L
                        assertEquals(YouTubeChatTransportCoordinator.FailureAction.USE_REST,
                            simulation.failCurrentGrpc(YouTubeChatTransportCoordinator.FailureKind.SERVER_CLOSED))
                    }
                }
            }
        }

        assertTrue("simulation did not reach six hours", steps < 10_000)
        val stats = simulateStats(
            simulation.transport, simulation.apiLedger,
            YouTubeSessionTelemetry.StatsMode.NORMAL, SIX_HOURS_MS
        )
        val stream = simulation.coordinator.snapshot(SIX_HOURS_MS)
        val usage = simulation.apiLedger.snapshot()
        val chatUsage = usage.methods.getValue("liveChatMessages.list")
        val streamUsage = usage.methods.getValue("liveChatMessages.streamList")
        val sessionBudget = simulation.quota.snapshot()

        assertEquals(1, stream.fallbackTransitions)
        assertTrue(stream.fallbackActive)
        assertTrue(stream.restRequests in 110..120)
        assertTrue(stream.grpcOpenAttempts in 20..40)
        assertEquals(stream.grpcOpenAttempts, streamUsage.transportAttempts)
        assertEquals(stream.grpcOpenAttempts * YouTubeChatApi.COST_CHAT_LIST, streamUsage.estimatedUnits)
        assertEquals(stream.restRequests, chatUsage.transportAttempts)
        assertEquals(stream.restRequests * YouTubeChatApi.COST_CHAT_LIST, chatUsage.estimatedUnits)
        assertTrue(simulation.restAttemptTimesMs.zipWithNext().all { (a, b) ->
            b - a >= YouTubeChatTransportCoordinator.REST_FALLBACK_MIN_POLL_MS
        })
        assertEquals(72, stats.pollCount)
        assertTrue("REST plus probes must fit the routine session plan",
            sessionBudget.estimatedReservedUnits < sessionBudget.plannedTargetUnits)
        assertEquals(sessionBudget.estimatedReservedUnits + stats.pollCount, usage.estimatedUnits)
        assertEquals(0, usage.localRefusals)
        assertEquals(0, usage.externallyConfirmedRequests)
        assertEquals(0, simulation.restOverlapCount)
        assertEquals(0, usage.pendingAttempts)
        assertEquals(0, usage.pendingReservations)

        println("SIM short-lived-streams-6h: opens=${stream.grpcOpenAttempts}, reconnects=${stream.reconnectAttempts}, grpcFailures=${stream.grpcFailures}, REST=${stream.restRequests} (${chatUsage.estimatedUnits} estimated units), fallbackMs=${stream.fallbackDurationMs}, stats=${stats.pollCount}, chatSessionUnits=${sessionBudget.estimatedReservedUnits}/${sessionBudget.plannedTargetUnits}/${sessionBudget.hardLimitUnits}, estimatedUnits=${usage.estimatedUnits}, appAttempts=${usage.transportAttempts}, localRefusals=${usage.localRefusals}, googleConfirmed=${usage.externallyConfirmedRequests}, overlap=${simulation.restOverlapCount}")
    }

    @Test
    fun sixHourRestFallbackPacesPagesAndRecoveryProbesWithAConservativeEstimate() {
        YouTubeChatApi.resetApiBaseForTestOnly()
        val simulation = SessionSimulation().apply { transport.paginationEnabled = true }
        assertTrue(simulation.recordSetup())
        assertEquals(
            ChatSessionQuotaGuard.Result.ACCEPTED,
            simulation.openGrpcWithData(listOf(message("grpc-message", "first")))
        )

        // One interruption schedules a bounded gRPC retry. Its next StreamList
        // attempt fails, so REST becomes eligible only after actual failure.
        simulation.nowMs = 10_000L
        assertEquals(
            YouTubeChatTransportCoordinator.FailureAction.RETRY_GRPC,
            simulation.failCurrentGrpc(YouTubeChatTransportCoordinator.FailureKind.TRANSIENT)
        )
        assertEquals(2_000L, simulation.coordinator.next(simulation.nowMs).waitMs)
        simulation.advance(simulation.coordinator.next(simulation.nowMs).waitMs)
        val retry = simulation.openGrpcFailure(YouTubeChatTransportCoordinator.FailureKind.TRANSIENT)
        assertEquals(ChatSessionQuotaGuard.Result.ACCEPTED, retry.first)
        assertEquals(YouTubeChatTransportCoordinator.FailureAction.USE_REST, retry.second)
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.REST,
            simulation.coordinator.next(simulation.nowMs).transport)

        while (simulation.nowMs < SIX_HOURS_MS) {
            when (val plan = simulation.coordinator.next(simulation.nowMs)) {
                else -> when (plan.transport) {
                    YouTubeChatTransportCoordinator.ReceiveTransport.WAIT ->
                        simulation.advance(plan.waitMs, SIX_HOURS_MS)
                    YouTubeChatTransportCoordinator.ReceiveTransport.GRPC -> {
                        val attempt = simulation.openGrpcFailure(
                            YouTubeChatTransportCoordinator.FailureKind.TRANSIENT,
                            timeoutMs = YouTubeChatTransportCoordinator.GRPC_CONNECT_TIMEOUT_MS
                        )
                        assertEquals(ChatSessionQuotaGuard.Result.ACCEPTED, attempt.first)
                    }
                    YouTubeChatTransportCoordinator.ReceiveTransport.REST -> {
                        val attempt = simulation.rest()
                        assertEquals(ChatSessionQuotaGuard.Result.ACCEPTED, attempt.reservation)
                        assertTrue(attempt.outcome is YouTubeChatApi.ApiOutcome.Ok)
                    }
                }
            }
        }
        val stats = simulateStats(
            simulation.transport, simulation.apiLedger,
            YouTubeSessionTelemetry.StatsMode.NORMAL, SIX_HOURS_MS
        )
        val stream = simulation.coordinator.snapshot(SIX_HOURS_MS)
        val usage = simulation.apiLedger.snapshot()
        val chatUsage = usage.methods.getValue("liveChatMessages.list")
        val sessionBudget = simulation.quota.snapshot()

        assertEquals(1, stream.fallbackTransitions)
        assertTrue(stream.fallbackActive)
        assertTrue(stream.restRequests in 110..120)
        assertTrue(stream.grpcOpenAttempts >= 20)
        assertEquals(stream.grpcOpenAttempts - 1, stream.reconnectAttempts)
        assertEquals(stream.restRequests, chatUsage.transportAttempts)
        assertEquals(stream.restRequests * YouTubeChatApi.COST_CHAT_LIST, chatUsage.estimatedUnits)
        assertEquals(1, stream.restPaginationResponses)
        assertEquals(1, simulation.duplicateDeliveries) // REST replay of the first gRPC message
        assertEquals("page-2", simulation.transport.requestedPageTokens[1])
        assertTrue(simulation.restAttemptTimesMs.zipWithNext().all { (a, b) ->
            b - a >= YouTubeChatTransportCoordinator.REST_FALLBACK_MIN_POLL_MS
        })
        assertEquals(72, stats.pollCount)
        assertTrue(sessionBudget.estimatedReservedUnits < sessionBudget.plannedTargetUnits)
        assertEquals(0, usage.localRefusals)
        assertEquals(0, usage.externallyConfirmedRequests)
        assertEquals(0, simulation.restOverlapCount)
        assertEquals(0, usage.pendingAttempts)
        assertEquals(0, usage.pendingReservations)

        println("SIM fallback-6h: opens=${stream.grpcOpenAttempts}, reconnects=${stream.reconnectAttempts}, grpcFailures=${stream.grpcFailures}, REST=${stream.restRequests} (${chatUsage.estimatedUnits} estimated units), paginationResponses=${stream.restPaginationResponses}, fallbackMs=${stream.fallbackDurationMs}, stats=${stats.pollCount}, chatSessionUnits=${sessionBudget.estimatedReservedUnits}/${sessionBudget.plannedTargetUnits}/${sessionBudget.hardLimitUnits}, estimatedUnits=${usage.estimatedUnits}, appAttempts=${usage.transportAttempts}, ambiguous=${usage.ambiguousAttempts}, localRefusals=${usage.localRefusals}, googleConfirmed=${usage.externallyConfirmedRequests}, duplicates=${simulation.duplicateDeliveries}, overlap=${simulation.restOverlapCount}")
        println("SIM fallback-methods: ${formatMethods(usage)}")
    }

    @Test
    fun temporaryAndRepeatedInterruptionsNetworkHandoffTimeoutAndActualDataRecoveryStayBounded() {
        YouTubeChatApi.resetApiBaseForTestOnly()
        val simulation = SessionSimulation()
        assertTrue(simulation.recordSetup())
        simulation.openGrpcWithData(listOf(message("m0", "first")))

        simulation.nowMs = 60_000L
        assertEquals(
            YouTubeChatTransportCoordinator.FailureAction.RETRY_GRPC,
            simulation.failCurrentGrpc(YouTubeChatTransportCoordinator.FailureKind.TRANSIENT)
        )
        simulation.advance(simulation.coordinator.next(simulation.nowMs).waitMs)
        simulation.openGrpcWithData(listOf(message("m1", "recovered after temporary blip")))

        simulation.nowMs = 100_000L
        simulation.coordinator.networkChanged(simulation.nowMs)
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.GRPC,
            simulation.coordinator.next(simulation.nowMs).transport)
        simulation.openGrpcWithData(listOf(message("m2", "network handoff")))
        simulation.coordinator.networkChanged(simulation.nowMs + 1L)
        simulation.coordinator.networkChanged(simulation.nowMs + 2L)
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.WAIT,
            simulation.coordinator.next(simulation.nowMs + 2L).transport)
        simulation.nowMs += 30_002L
        simulation.openGrpcWithData(listOf(message("m3", "debounced reconnect")))

        simulation.nowMs = 200_000L
        assertEquals(
            YouTubeChatTransportCoordinator.FailureAction.RETRY_GRPC,
            simulation.failCurrentGrpc(YouTubeChatTransportCoordinator.FailureKind.TRANSIENT)
        )
        simulation.advance(simulation.coordinator.next(simulation.nowMs).waitMs)
        val timedOut = simulation.openGrpcFailure(
            YouTubeChatTransportCoordinator.FailureKind.TRANSIENT,
            timeoutMs = YouTubeChatTransportCoordinator.GRPC_CONNECT_TIMEOUT_MS
        )
        assertEquals(YouTubeChatTransportCoordinator.FailureAction.USE_REST, timedOut.second)
        assertTrue(simulation.coordinator.snapshot(simulation.nowMs).fallbackActive)

        var recovered = false
        while (!recovered && simulation.nowMs < 15 * 60_000L) {
            when (val plan = simulation.coordinator.next(simulation.nowMs)) {
                else -> when (plan.transport) {
                    YouTubeChatTransportCoordinator.ReceiveTransport.WAIT -> simulation.advance(plan.waitMs)
                    YouTubeChatTransportCoordinator.ReceiveTransport.REST -> {
                        val rest = simulation.rest()
                        assertTrue(rest.outcome is YouTubeChatApi.ApiOutcome.Ok)
                    }
                    YouTubeChatTransportCoordinator.ReceiveTransport.GRPC -> {
                        simulation.openGrpcWithData(listOf(message("m-recovery", "actual StreamList data")))
                        simulation.advance(YouTubeChatTransportCoordinator.GRPC_RECOVERY_STABILITY_MS)
                        simulation.coordinator.next(simulation.nowMs) // stable page-bearing probe ends fallback
                        recovered = !simulation.coordinator.snapshot(simulation.nowMs).fallbackActive
                    }
                }
            }
        }
        assertTrue("recovery probe never received a StreamList page", recovered)
        val stream = simulation.coordinator.snapshot(simulation.nowMs)
        assertFalse(stream.fallbackActive)
        assertTrue(stream.fallbackDurationMs >= 300_000L)
        assertEquals(3, stream.networkChanges)
        assertTrue(stream.grpcOpenAttempts >= 5)
        assertTrue(stream.restRequests >= 1)
        assertEquals(0, simulation.restOverlapCount)
        assertEquals(0, simulation.duplicateDeliveries)
        assertEquals(0, simulation.apiLedger.snapshot().externallyConfirmedRequests)
    }

    @Test
    fun repeatedRestTimeoutsRemainPacedAndAmbiguousCostsAreRetained() {
        YouTubeChatApi.resetApiBaseForTestOnly()
        val simulation = SessionSimulation().apply { transport.failChatCalls = 3 }
        assertTrue(simulation.recordSetup())
        assertEquals(ChatSessionQuotaGuard.Result.ACCEPTED,
            simulation.openGrpcFailure(YouTubeChatTransportCoordinator.FailureKind.TRANSIENT).first)
        simulation.advance(simulation.coordinator.next(simulation.nowMs).waitMs)
        assertEquals(YouTubeChatTransportCoordinator.FailureAction.USE_REST,
            simulation.openGrpcFailure(YouTubeChatTransportCoordinator.FailureKind.TRANSIENT).second)

        while (simulation.transport.chatCalls < 3) {
            when (val plan = simulation.coordinator.next(simulation.nowMs)) {
                else -> when (plan.transport) {
                    YouTubeChatTransportCoordinator.ReceiveTransport.WAIT -> simulation.advance(plan.waitMs)
                    YouTubeChatTransportCoordinator.ReceiveTransport.GRPC -> simulation.openGrpcFailure(
                        YouTubeChatTransportCoordinator.FailureKind.TRANSIENT,
                        timeoutMs = YouTubeChatTransportCoordinator.GRPC_CONNECT_TIMEOUT_MS
                    )
                    YouTubeChatTransportCoordinator.ReceiveTransport.REST -> {
                        val attempt = simulation.rest()
                        assertEquals(ChatSessionQuotaGuard.Result.ACCEPTED, attempt.reservation)
                        assertTrue(attempt.outcome === YouTubeChatApi.ApiOutcome.TransportFailed)
                    }
                }
            }
        }
        val usage = simulation.apiLedger.snapshot()
        val rest = simulation.coordinator.snapshot(simulation.nowMs)
        assertEquals(3, rest.restRequests)
        assertEquals(3, rest.restFailures)
        assertEquals(3, usage.methods.getValue("liveChatMessages.list").ambiguousAttempts)
        assertTrue(simulation.restAttemptTimesMs.zipWithNext().all { (a, b) ->
            b - a >= YouTubeChatTransportCoordinator.REST_FALLBACK_MIN_POLL_MS
        })
        assertEquals(0, simulation.restOverlapCount)
    }

    @Test
    fun authFailureUsesRenewalPathWithoutRestFallback() {
        YouTubeChatApi.resetApiBaseForTestOnly()
        val simulation = SessionSimulation()
        assertTrue(simulation.recordSetup())
        val attempt = simulation.openGrpcFailure(YouTubeChatTransportCoordinator.FailureKind.AUTH)
        assertEquals(ChatSessionQuotaGuard.Result.ACCEPTED, attempt.first)
        assertEquals(YouTubeChatTransportCoordinator.FailureAction.RENEW_AUTH, attempt.second)
        assertFalse(simulation.coordinator.snapshot(simulation.nowMs).fallbackActive)
        assertEquals(1, simulation.coordinator.snapshot(simulation.nowMs).authRetries)
        assertEquals(0, simulation.coordinator.snapshot(simulation.nowMs).restRequests)
    }

    @Test
    fun serverIntervalsPaginationAndRestOnlyFloorNeverShortenTheRequestedCadence() {
        YouTubeChatApi.resetApiBaseForTestOnly()
        val simulation = SessionSimulation(grpcAvailable = false).apply {
            transport.paginationEnabled = true
            transport.serverDelayMs = 3_000L // malformed-too-fast server value is floored to API minimum
        }
        val first = simulation.rest()
        assertTrue(first.outcome is YouTubeChatApi.ApiOutcome.Ok)
        assertEquals(YouTubeChatApi.MIN_POLL_MS,
            (first.outcome as YouTubeChatApi.ApiOutcome.Ok).value.pollDelayMs)
        assertEquals(YouTubeChatTransportCoordinator.REST_FALLBACK_MIN_POLL_MS,
            simulation.coordinator.next(simulation.nowMs).waitMs)

        simulation.advance(simulation.coordinator.next(simulation.nowMs).waitMs)
        simulation.transport.serverDelayMs = 240_000L // a longer server interval must win
        val second = simulation.rest()
        assertTrue(second.outcome is YouTubeChatApi.ApiOutcome.Ok)
        assertEquals("page-2", simulation.transport.requestedPageTokens[1])
        assertEquals(240_000L, simulation.coordinator.next(simulation.nowMs).waitMs)
        assertEquals(1, simulation.coordinator.snapshot(simulation.nowMs).restPaginationResponses)
    }

    @Test
    fun fallbackBudgetExhaustionIsObservableAndLocalRefusalsAreNotApiAttempts() {
        YouTubeChatApi.resetApiBaseForTestOnly()
        val simulation = SessionSimulation(plannedTargetUnits = 30, hardLimitUnits = 45)
        assertTrue(simulation.recordSetup())
        assertEquals(ChatSessionQuotaGuard.Result.ACCEPTED,
            simulation.openGrpcFailure(YouTubeChatTransportCoordinator.FailureKind.TRANSIENT).first)
        simulation.advance(simulation.coordinator.next(simulation.nowMs).waitMs)
        assertEquals(YouTubeChatTransportCoordinator.FailureAction.USE_REST,
            simulation.openGrpcFailure(YouTubeChatTransportCoordinator.FailureKind.TRANSIENT).second)

        var halted = false
        var steps = 0
        while (!halted && simulation.nowMs < SIX_HOURS_MS && steps++ < 1_000) {
            when (val plan = simulation.coordinator.next(simulation.nowMs)) {
                else -> when (plan.transport) {
                    YouTubeChatTransportCoordinator.ReceiveTransport.WAIT -> simulation.advance(plan.waitMs)
                    YouTubeChatTransportCoordinator.ReceiveTransport.GRPC -> {
                        val attempt = simulation.openGrpcFailure(
                            YouTubeChatTransportCoordinator.FailureKind.TRANSIENT
                        )
                        if (attempt.first == ChatSessionQuotaGuard.Result.SESSION_HARD_LIMIT_REFUSAL ||
                            attempt.first == ChatSessionQuotaGuard.Result.DAILY_GUARD_REFUSAL
                        ) halted = true
                    }
                    YouTubeChatTransportCoordinator.ReceiveTransport.REST -> {
                        val attempt = simulation.rest()
                        if (attempt.reservation == ChatSessionQuotaGuard.Result.SESSION_TARGET_REFUSAL &&
                            simulation.coordinator.canAttemptGrpcRecovery
                        ) {
                            simulation.coordinator.pauseRestForQuota()
                        } else if (attempt.reservation != ChatSessionQuotaGuard.Result.ACCEPTED) {
                            halted = true
                        }
                    }
                }
            }
        }
        val budget = simulation.quota.snapshot()
        val usage = simulation.apiLedger.snapshot()
        val stream = simulation.coordinator.snapshot(simulation.nowMs)
        assertTrue("simulation did not reach hard session refusal", halted)
        assertTrue(budget.estimatedReservedUnits <= budget.hardLimitUnits)
        assertEquals(42, budget.estimatedReservedUnits)
        assertEquals(3, budget.safetyHeadroomUnits)
        assertEquals(1, budget.targetRefusals)
        assertEquals(1, budget.hardLimitRefusals)
        assertEquals(2, usage.localRefusals)
        assertEquals(0, usage.pendingAttempts)
        assertEquals(0, usage.pendingReservations)
        assertEquals(2, stream.restRequests)
        assertEquals(6, stream.grpcOpenAttempts)
        assertEquals(10, usage.transportAttempts) // setup 2 + opens 6 + REST pages 2; refusals excluded
        assertEquals(42, usage.estimatedUnits)
        assertEquals(0, usage.externallyConfirmedRequests)
        println("SIM budget-exhausted: chatUnits=${budget.estimatedReservedUnits}/${budget.plannedTargetUnits}/${budget.hardLimitUnits}, headroom=${budget.safetyHeadroomUnits}, opens=${stream.grpcOpenAttempts}, REST=${stream.restRequests}, appAttempts=${usage.transportAttempts}, localRefusals=${usage.localRefusals}, estimatedUnits=${usage.estimatedUnits}, googleConfirmed=${usage.externallyConfirmedRequests}")
    }

    @Test
    fun sixHourStatsModesKeepImmediateStartupAndDoNotShareChatBudget() {
        YouTubeChatApi.resetApiBaseForTestOnly()
        val normalTransport = SimulationTransport()
        val normalLedger = YouTubeApiRequestLedger()
        val normal = simulateStats(normalTransport, normalLedger, YouTubeSessionTelemetry.StatsMode.NORMAL, SIX_HOURS_MS)
        assertEquals(72, normal.pollCount)
        assertEquals(0L, normal.pollTimesMs.first())
        assertEquals(300_000L, normal.pollTimesMs[1] - normal.pollTimesMs[0])

        val saverTransport = SimulationTransport()
        val saverLedger = YouTubeApiRequestLedger()
        val saver = simulateStats(saverTransport, saverLedger, YouTubeSessionTelemetry.StatsMode.BATTERY_SAVER, SIX_HOURS_MS)
        assertEquals(36, saver.pollCount)
        assertEquals(0L, saver.pollTimesMs.first())
        assertEquals(600_000L, saver.pollTimesMs[1] - saver.pollTimesMs[0])

        val manualTransport = SimulationTransport()
        val manualLedger = YouTubeApiRequestLedger()
        val manual = simulateStats(
            manualTransport, manualLedger, YouTubeSessionTelemetry.StatsMode.MANUAL,
            SIX_HOURS_MS, manualRefreshTimesMs = listOf(2 * 60 * 60_000L, 5 * 60 * 60_000L)
        )
        assertEquals(listOf(0L, 2 * 60 * 60_000L, 5 * 60 * 60_000L), manual.pollTimesMs)
        assertEquals(3, manual.pollCount) // one immediate startup read + two explicit taps
        assertEquals(3, manualLedger.snapshot().methods.getValue("videos.list").transportAttempts)
        assertEquals(72, normalTransport.statsCalls)
        assertEquals(36, saverTransport.statsCalls)
        assertEquals(3, manualTransport.statsCalls)
        assertEquals(0, manualLedger.snapshot().externallyConfirmedRequests)
        assertEquals(0, manualTransport.chatCalls) // stats remain separate from chat polling
        println("SIM stats-6h: NORMAL=${normal.pollCount} (72 units), BATTERY_SAVER=${saver.pollCount} (36 units), MANUAL=${manual.pollCount} (startup + explicit refreshes)")
    }

    @Test
    fun repeatedErrorClassificationKeepsAuthPermanentTransientAndQuotaDistinct() {
        assertEquals(
            ChatRecoveryPolicy.Action.AUTH,
            ChatRecoveryPolicy.forMessagesError(YouTubeChatApi.ApiError(401, "authError", "expired"), 0)
        )
        assertEquals(
            ChatRecoveryPolicy.Action.PERMANENT_API_ERROR,
            ChatRecoveryPolicy.forMessagesError(YouTubeChatApi.ApiError(400, "invalidParameter", "bad request"), 0)
        )
        assertEquals(
            ChatRecoveryPolicy.Action.BACKOFF,
            ChatRecoveryPolicy.forMessagesError(YouTubeChatApi.ApiError(503, "backendError", "try later"), 0)
        )
        assertEquals(
            ChatRecoveryPolicy.Action.QUOTA,
            ChatRecoveryPolicy.forMessagesError(YouTubeChatApi.ApiError(403, "quotaExceeded", "daily cap"), 0)
        )
    }

    private fun simulateStats(
        transport: SimulationTransport,
        requestLedger: YouTubeApiRequestLedger,
        mode: YouTubeSessionTelemetry.StatsMode,
        durationMs: Long,
        manualRefreshTimesMs: List<Long> = emptyList()
    ): StatsSummary {
        val pollTimes = when (mode) {
            YouTubeSessionTelemetry.StatsMode.NORMAL -> cadenceTimes(
                durationMs, YouTubeSessionTelemetry.NORMAL_INTERVAL_MS
            )
            YouTubeSessionTelemetry.StatsMode.BATTERY_SAVER -> cadenceTimes(
                durationMs, YouTubeSessionTelemetry.SAVER_INTERVAL_MS
            )
            YouTubeSessionTelemetry.StatsMode.MANUAL ->
                (listOf(YouTubeSessionTelemetry.FIRST_POLL_DELAY_MS) + manualRefreshTimesMs)
                    .filter { it >= 0L && it < durationMs }.distinct().sorted()
        }
        var statsLedger: String? = null
        for (now in pollTimes) {
            transport.nowMs = BASE_WALL_MS + now
            val outcome = DirectStats.fetch(
                transport, "simulation-token", "video",
                ownsSession = { true },
                spend = { cost ->
                    val reservation = DirectQuota.spend(
                        statsLedger, transport.wallMs(), cost, DirectQuota.STATS_CAP
                    )
                    if (reservation == null) {
                        false
                    } else {
                        statsLedger = reservation.second
                        requestLedger.reservationAccepted("videos.list", cost)
                        requestLedger.requestStarted("videos.list")
                        true
                    }
                }
            )
            when (outcome) {
                is DirectStats.Outcome.Ok -> requestLedger.responseObserved("videos.list", success = true)
                is DirectStats.Outcome.Unavailable -> when {
                    outcome.localRefusal -> requestLedger.localRefusal("videos.list")
                    !outcome.requestAttempted -> Unit
                    outcome.responseReceived -> requestLedger.responseObserved("videos.list", success = false)
                    else -> requestLedger.attemptOutcomeUnknown("videos.list")
                }
            }
        }
        return StatsSummary(pollTimes, statsLedger, pollTimes.size)
    }

    private fun cadenceTimes(durationMs: Long, intervalMs: Long): List<Long> {
        val times = ArrayList<Long>()
        var at = YouTubeSessionTelemetry.FIRST_POLL_DELAY_MS
        while (at < durationMs) {
            times += at
            at += intervalMs
        }
        return times
    }

    private fun formatMethods(snapshot: YouTubeApiRequestLedger.Snapshot): String =
        snapshot.methods.toSortedMap().entries.joinToString("; ") { (method, usage) ->
            "$method=${usage.transportAttempts} attempts/${usage.estimatedUnits} units/${usage.localRefusals} local refusals"
        }

    private fun message(id: String, text: String) = ChatMessage(
        id = id, provider = ChatProviderId.YOUTUBE, author = "Viewer", text = text, wallMs = 1L
    )

    companion object {
        private const val SIX_HOURS_MS = 6 * 60 * 60 * 1_000L
        private const val BASE_WALL_MS = 1_780_000_000_000L
        private const val SESSION_WALL_MS = BASE_WALL_MS
    }
}
