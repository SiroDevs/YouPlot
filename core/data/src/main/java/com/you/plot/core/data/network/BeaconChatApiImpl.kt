package com.you.plot.core.data.network

import com.you.plot.core.domain.entity.BeaconChatMessage
import com.you.plot.core.domain.entity.BeaconChatMode
import com.you.plot.core.domain.repos.BeaconChatRemoteApi
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import java.net.URI
import java.util.UUID
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import org.json.JSONArray
import org.json.JSONObject

// Calls the owner chat and moderation functions with the encrypted beacon token.
@Singleton
class BeaconChatApiImpl @Inject constructor(
    private val httpClient: HttpClient,
    @param:Named("supabase_url") private val supabaseUrl: String,
    @param:Named("supabase_anon_key") private val anonKey: String,
) : BeaconChatRemoteApi {
    override suspend fun getMessages(slug: String): List<BeaconChatMessage> {
        val response = httpClient.post("${baseUrl()}/rest/v1/rpc/get_chat") {
            headers(anonKey)
            contentType(ContentType.Application.Json)
            setBody(JSONObject().put("p_slug", slug).put("p_limit", 50).toString())
        }
        val payload = readResponse(response.status.value, response.bodyAsText()) as? JSONArray
            ?: error("Chat response is invalid.")
        return (0 until payload.length()).map { index -> parseMessage(payload.getJSONObject(index)) }
            .reversed()
    }

    override suspend fun sendMessage(token: String, slug: String, body: String): BeaconChatMessage {
        require(body.isNotBlank() && body.length <= MAX_MESSAGE_LENGTH)
        val payload = function("beacon-chat", token, JSONObject()
            .put("slug", slug)
            .put("client_message_id", UUID.randomUUID().toString())
            .put("body", body))
        return parseMessage(payload.getJSONObject("message"))
    }

    override suspend fun moderate(token: String, slug: String, messageId: String, action: String) {
        require(action in MODERATION_ACTIONS)
        function("beacon-chat-moderate", token, JSONObject()
            .put("slug", slug).put("message_id", messageId).put("action", action))
    }

    override suspend fun setMode(token: String, slug: String, mode: BeaconChatMode) {
        function("beacon-chat-moderate", token, JSONObject()
            .put("slug", slug).put("action", SET_CHAT_MODE).put("chat_mode", mode.value))
    }

    private suspend fun function(name: String, token: String, body: JSONObject): JSONObject {
        val response = httpClient.post("${baseUrl()}/functions/v1/$name") {
            headers(token)
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }
        return readResponse(response.status.value, response.bodyAsText()) as? JSONObject
            ?: error("Chat response is invalid.")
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

// Converts only the JSON structures returned by the chat endpoints.
private fun parseMessage(value: JSONObject): BeaconChatMessage {
    val kind = value.requiredString("sender_kind")
    val name = value.requiredString("sender_name")
    val body = value.requiredString("body")
    val createdAt = value.requiredString("created_at")
    require(kind in MESSAGE_SENDERS && name.length <= MAX_SENDER_LENGTH && body.length <= MAX_MESSAGE_LENGTH)
    require(createdAt.length <= MAX_TIMESTAMP_LENGTH)
    return BeaconChatMessage(value.requiredString("id"), kind, name, body, createdAt)
}

private fun JSONObject.requiredString(key: String): String = optString(key).takeIf { it.isNotBlank() }
    ?: error("Chat response is missing $key.")

private fun readResponse(status: Int, text: String): Any {
    if (status !in 200..299) {
        val code = runCatching { JSONObject(text).optString("error") }.getOrDefault("chat_unavailable")
        throw BeaconApiException(status, code)
    }
    return runCatching { JSONArray(text) as Any }.getOrElse { JSONObject(text) }
}

private const val MAX_MESSAGE_LENGTH = 500
private const val MAX_SENDER_LENGTH = 32
private const val MAX_TIMESTAMP_LENGTH = 40
private const val SET_CHAT_MODE = "set_chat_mode"
private val MESSAGE_SENDERS = setOf("owner", "viewer")
private val MODERATION_ACTIONS = setOf("delete_message", "mute_message", "unmute_message")
