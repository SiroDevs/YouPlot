package com.you.plot.core.data.network

import com.you.plot.core.domain.entity.BeaconChatMessage
import com.you.plot.core.domain.entity.BeaconChatMode
import com.you.plot.core.domain.entity.BeaconChatRealtimeEvent
import com.you.plot.core.domain.repos.AccountSessionProvider
import com.you.plot.core.domain.repos.BeaconChatRemoteApi
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import java.net.URI
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject

// Reads public chat history and sends account-authorized owner chat actions.
@Singleton
class BeaconChatApiImpl @Inject constructor(
    private val httpClient: HttpClient,
    private val realtimeClient: SupabaseChatRealtimeClient,
    private val sessionProvider: AccountSessionProvider,
    @param:Named("supabase_url") private val supabaseUrl: String,
    @param:Named("NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY") private val anonKey: String,
) : BeaconChatRemoteApi {
    // Exposes owner chat updates from the private Supabase broadcast channel.
    override fun observeMessages(slug: String): Flow<BeaconChatRealtimeEvent> = realtimeClient.observe(slug)

    override suspend fun getMessages(slug: String): List<BeaconChatMessage> {
        val response = httpClient.post("${baseUrl()}/rest/v1/rpc/get_chat") {
            headers(anonKey)
            contentType(ContentType.Application.Json)
            setBody(JSONObject().put("p_slug", slug).put("p_limit", 50).toString())
        }
        val text = readResponse(response.status.value, response.bodyAsText())
        val payload = runCatching { JSONArray(text) }
            .getOrElse { error("Chat response is invalid.") }
        return (0 until payload.length()).map { parseMessage(payload.getJSONObject(it)) }.reversed()
    }

    override suspend fun sendMessage(slug: String, body: String): BeaconChatMessage {
        require(body.isNotBlank() && body.length <= MAX_MESSAGE_LENGTH)
        val payload = JSONObject(authorizedRequest { token -> rpc(token, "post_chat_message",
            JSONObject().put("p_slug", slug).put("p_body", body)) })
        return parseMessage(payload)
    }

    override suspend fun moderate(messageId: String, action: String) {
        require(action in MODERATION_ACTIONS)
        val function = if (action == DELETE_MESSAGE) "delete_chat_message" else "mute_chat_user"
        val args = JSONObject().put("p_message_id", messageId)
        if (action != DELETE_MESSAGE) args.put("p_muted", action == MUTE_MESSAGE)
        authorizedRequest { token -> rpc(token, function, args) }
    }

    override suspend fun setMode(beaconId: String, mode: BeaconChatMode) {
        authorizedRequest { token -> function(token, "beacon-state", JSONObject()
            .put("beacon_id", beaconId).put("chat_mode", mode.value)) }
    }

    private suspend fun rpc(token: String, name: String, args: JSONObject): HttpResponse =
        httpClient.post("${baseUrl()}/rest/v1/rpc/$name") {
            headers(token)
            contentType(ContentType.Application.Json)
            setBody(args.toString())
        }

    private suspend fun function(token: String, name: String, body: JSONObject): HttpResponse =
        httpClient.post("${baseUrl()}/functions/v1/$name") {
            headers(token)
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }

    private suspend fun authorizedRequest(request: suspend (String) -> HttpResponse): String {
        var response = request(sessionProvider.requireAccessToken())
        if (response.status.value == HTTP_UNAUTHORIZED) {
            response = request(sessionProvider.requireAccessToken(forceRefresh = true))
        }
        return readResponse(response.status.value, response.bodyAsText())
    }

    private fun baseUrl(): String {
        val endpoint = URI(supabaseUrl)
        require(endpoint.host != null && (endpoint.scheme == "https" ||
            endpoint.scheme == "http" && endpoint.host == "10.0.2.2"))
        require(anonKey.isNotBlank())
        return supabaseUrl.trimEnd('/')
    }

    private fun io.ktor.client.request.HttpRequestBuilder.headers(token: String) {
        header("apikey", anonKey)
        header(HttpHeaders.Authorization, "Bearer $token")
    }
}

internal fun parseMessage(value: JSONObject): BeaconChatMessage {
    val kind = value.requiredString("sender_kind")
    val name = value.requiredString("sender_name")
    val body = value.requiredString("body")
    val createdAt = value.requiredString("created_at")
    require(kind in MESSAGE_SENDERS && name.length <= MAX_SENDER_LENGTH && body.length <= MAX_MESSAGE_LENGTH)
    require(createdAt.length <= MAX_TIMESTAMP_LENGTH)
    return BeaconChatMessage(value.requiredString("id"), if (kind == "member") "viewer" else kind, name, body, createdAt)
}

private fun JSONObject.requiredString(key: String): String = optString(key).takeIf(String::isNotBlank)
    ?: error("Chat response is missing $key.")

private fun readResponse(status: Int, text: String): String {
    if (status !in 200..299) {
        val response = runCatching { JSONObject(text) }.getOrNull()
        val code = resolveChatApiErrorCode(
            response?.optString("error"),
            response?.optString("message"),
        )
        throw BeaconApiException(status, code)
    }
    return text
}

private const val MAX_MESSAGE_LENGTH = 500
private const val MAX_SENDER_LENGTH = 32
private const val MAX_TIMESTAMP_LENGTH = 40
private const val HTTP_UNAUTHORIZED = 401
private const val DELETE_MESSAGE = "delete_message"
private const val MUTE_MESSAGE = "mute_message"
private val MESSAGE_SENDERS = setOf("owner", "member", "viewer")
private val MODERATION_ACTIONS = setOf(DELETE_MESSAGE, MUTE_MESSAGE, "unmute_message")
