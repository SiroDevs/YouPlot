package com.you.plot.core.data.network

import com.you.plot.core.domain.entity.BeaconChatRealtimeEvent
import com.you.plot.core.domain.repos.AccountSessionProvider
import com.you.plot.core.domain.repos.AccountSessionStore
import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.http.URLBuilder
import io.ktor.http.URLProtocol
import io.ktor.websocket.DefaultWebSocketSession
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import io.ktor.websocket.send
import java.net.URI
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

// Maintains a private Supabase channel for account-owned beacon chat.
@Singleton
class SupabaseChatRealtimeClient @Inject constructor(
    @param:Named("realtime") private val httpClient: HttpClient,
    private val sessionProvider: AccountSessionProvider,
    private val sessionStore: AccountSessionStore,
    @param:Named("supabase_url") private val supabaseUrl: String,
    @param:Named("NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY") private val anonKey: String,
) {
    // Streams chat and reconnects the private channel when transport fails.
    fun observe(slug: String): Flow<BeaconChatRealtimeEvent> = flow {
        require(slug.matches(SLUG_PATTERN))
        var retryDelay = INITIAL_RETRY_MILLIS
        while (currentCoroutineContext().isActive) {
            try {
                connect(slug) { emit(it) }
                retryDelay = INITIAL_RETRY_MILLIS
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
            }
            emit(BeaconChatRealtimeEvent.Disconnected)
            delay(retryDelay)
            retryDelay = (retryDelay * 2).coerceAtMost(MAX_RETRY_MILLIS)
        }
    }

    // Opens the websocket, joins one beacon channel, and forwards its events.
    private suspend fun connect(slug: String, emitEvent: suspend (BeaconChatRealtimeEvent) -> Unit) {
        val token = sessionProvider.requireAccessToken()
        val expiresAt = requireNotNull(sessionStore.get()).expiresAtMillis
        httpClient.webSocket(urlString = socketUrl()) {
            send(joinFrame(slug, token).toString())
            val heartbeat = launch { maintainSession(slug, expiresAt) }
            try {
                var joined = false
                val receivedJoinReply = withTimeoutOrNull(JOIN_TIMEOUT_MILLIS) {
                    while (!joined) {
                        val frame = incoming.receive() as? Frame.Text ?: continue
                        joined = handleFrame(frame.readText(), emitEvent)
                    }
                    joined
                } ?: error("Realtime channel join timed out.")
                check(receivedJoinReply)
                for (frame in incoming) {
                    if (frame is Frame.Text) {
                        handleFrame(frame.readText(), emitEvent)
                    }
                }
            } finally {
                heartbeat.cancel()
                close()
            }
        }
    }

    // Sends protocol heartbeats and refreshes the private-channel JWT before expiry.
    private suspend fun DefaultWebSocketSession.maintainSession(slug: String, initialExpiry: Long) {
        var expiresAt = initialExpiry
        var reference = 1
        while (currentCoroutineContext().isActive) {
            delay(HEARTBEAT_MILLIS)
            reference += 1
            send(protocolFrame("phoenix", "heartbeat", JSONObject(), reference.toString()).toString())
            if (expiresAt <= System.currentTimeMillis() + TOKEN_REFRESH_WINDOW_MILLIS) {
                val token = sessionProvider.requireAccessToken(forceRefresh = true)
                expiresAt = requireNotNull(sessionStore.get()).expiresAtMillis
                reference += 1
                send(protocolFrame(topic(slug), "access_token", JSONObject().put("access_token", token),
                    reference.toString()).put("join_ref", JOIN_REF).toString())
            }
        }
    }

    // Converts join replies and broadcast frames into domain events.
    private suspend fun handleFrame(
        text: String,
        emitEvent: suspend (BeaconChatRealtimeEvent) -> Unit,
    ): Boolean {
        val frame = runCatching { JSONObject(text) }.getOrNull() ?: return false
        if (frame.optString("event") == "phx_reply" && frame.optString("ref") == JOIN_REF) {
            if (frame.optJSONObject("payload")?.optString("status") == "ok") {
                emitEvent(BeaconChatRealtimeEvent.Connected)
                return true
            } else {
                error("Realtime channel join was rejected.")
            }
        }
        if (frame.optString("event") != "broadcast") return false
        val payload = frame.optJSONObject("payload") ?: return false
        val eventPayload = payload.optJSONObject("payload") ?: return false
        when (payload.optString("event")) {
            CHAT_EVENT -> runCatching { parseMessage(eventPayload) }.getOrNull()?.let {
                emitEvent(BeaconChatRealtimeEvent.MessageReceived(it))
            }
            CHAT_DELETED_EVENT -> eventPayload.optString("id").takeIf(String::isNotBlank)?.let {
                emitEvent(BeaconChatRealtimeEvent.MessageDeleted(it))
            }
        }
        return false
    }

    // Builds the Supabase Realtime websocket endpoint from the configured project URL.
    private fun socketUrl(): String {
        val endpoint = URI(supabaseUrl)
        require(endpoint.host != null && (endpoint.scheme == "https" ||
            endpoint.scheme == "http" && endpoint.host == EMULATOR_HOST))
        require(anonKey.isNotBlank())
        val builder = URLBuilder("${supabaseUrl.trimEnd('/')}/realtime/v1/websocket")
        builder.protocol = if (endpoint.scheme == "https") URLProtocol.WSS else URLProtocol.WS
        builder.parameters.append("apikey", anonKey)
        builder.parameters.append("vsn", PROTOCOL_VERSION)
        return builder.buildString()
    }

    // Creates a private, receive-only chat channel join request.
    private fun joinFrame(slug: String, token: String) = protocolFrame(
        topic(slug), "phx_join", JSONObject()
            .put("config", JSONObject()
                .put("broadcast", JSONObject().put("ack", false).put("self", false))
                .put("presence", JSONObject().put("enabled", false))
                .put("private", true))
            .put("access_token", token), JOIN_REF,
    ).put("join_ref", JOIN_REF)

    // Returns the protocol topic matching backend beacon broadcasts.
    private fun topic(slug: String) = "realtime:beacon:$slug"

    // Serializes one Phoenix protocol message with its channel reference.
    private fun protocolFrame(topic: String, event: String, payload: JSONObject, reference: String) =
        JSONObject().put("topic", topic).put("event", event).put("payload", payload).put("ref", reference)
            .also { if (topic.startsWith("realtime:")) it.put("join_ref", JOIN_REF) }
}

private const val EMULATOR_HOST = "10.0.2.2"
private const val PROTOCOL_VERSION = "1.0.0"
private const val JOIN_REF = "1"
private const val CHAT_EVENT = "chat"
private const val CHAT_DELETED_EVENT = "chat_deleted"
private const val INITIAL_RETRY_MILLIS = 1_000L
private const val MAX_RETRY_MILLIS = 30_000L
private const val HEARTBEAT_MILLIS = 20_000L
private const val JOIN_TIMEOUT_MILLIS = 15_000L
private const val TOKEN_REFRESH_WINDOW_MILLIS = 90_000L
private val SLUG_PATTERN = Regex("^[A-Za-z0-9_-]{8,128}$")
