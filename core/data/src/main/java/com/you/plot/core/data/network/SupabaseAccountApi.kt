package com.you.plot.core.data.network

import com.you.plot.core.domain.entity.AccountProfile
import com.you.plot.core.domain.entity.AccountSession
import com.you.plot.core.domain.repos.AccountRemoteApi
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import java.net.URI
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import org.json.JSONObject

// Calls the YouPlot auth API plus Supabase profile and account services over HTTPS.
@Singleton
class SupabaseAccountApi @Inject constructor(
    private val client: HttpClient,
    @Named("supabase_url") private val supabaseUrl: String,
    @Named("NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY") private val anonKey: String,
    @Named("youplot_web_url") private val youPlotWebUrl: String,
) : AccountRemoteApi {
    override suspend fun requestSignInCode(email: String) {
        webAuthRequest("/api/auth/request-code", JSONObject().put("email", email))
    }

    override suspend fun verifySignInCode(email: String, code: String): AccountSession = parseSession(
        webAuthRequest("/api/auth/verify-code", JSONObject().put("email", email).put("code", code)),
    )

    override suspend fun signInWithGoogle(idToken: String, nonce: String?): AccountSession {
        val body = JSONObject().put("provider", "google").put("id_token", idToken)
        nonce?.let { body.put("nonce", it) }
        return parseSession(request("/auth/v1/token?grant_type=id_token", body))
    }

    override suspend fun refresh(session: AccountSession): AccountSession = parseSession(
        request("/auth/v1/token?grant_type=refresh_token", JSONObject().put("refresh_token", session.refreshToken)),
    )

    override suspend fun getProfile(accessToken: String): AccountProfile {
        val response = client.get("${baseUrl()}/auth/v1/user") { headers(accessToken) }
        return parseUser(readResponse(response.status.value, response.bodyAsText()))
    }

    override suspend fun setDisplayName(accessToken: String, displayName: String) {
        val response = client.post("${baseUrl()}/rest/v1/rpc/set_display_name") {
            headers(accessToken)
            contentType(ContentType.Application.Json)
            setBody(JSONObject().put("p_name", displayName).toString())
        }
        readResponse(response.status.value, response.bodyAsText())
    }

    override suspend fun deleteAccount(accessToken: String) {
        val response = client.post("${baseUrl()}/functions/v1/account-delete") {
            headers(accessToken)
            contentType(ContentType.Application.Json)
            setBody(JSONObject().put("confirm", "DELETE").toString())
        }
        readResponse(response.status.value, response.bodyAsText())
    }

    private suspend fun request(path: String, body: JSONObject): JSONObject {
        val response = client.post("${baseUrl()}$path") {
            header("apikey", anonKey)
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }
        return readResponse(response.status.value, response.bodyAsText())
    }

    private suspend fun webAuthRequest(path: String, body: JSONObject): JSONObject {
        val response = client.post("${webBaseUrl()}$path") {
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }
        return readResponse(response.status.value, response.bodyAsText())
    }

    private fun io.ktor.client.request.HttpRequestBuilder.headers(accessToken: String) {
        header("apikey", anonKey)
        header(HttpHeaders.Authorization, "Bearer $accessToken")
    }

    private fun baseUrl(): String {
        val endpoint = URI(supabaseUrl)
        require(endpoint.host != null && (endpoint.scheme == "https" ||
            endpoint.scheme == "http" && endpoint.host == "10.0.2.2"))
        require(anonKey.isNotBlank()) { "Supabase anon key is not configured." }
        return supabaseUrl.trimEnd('/')
    }

    private fun webBaseUrl(): String {
        val endpoint = URI(youPlotWebUrl)
        require(endpoint.host != null && endpoint.scheme == "https") { "YouPlot web URL is invalid." }
        return youPlotWebUrl.trimEnd('/')
    }
}

private fun parseSession(value: JSONObject): AccountSession {
    val expiresIn = value.optLong("expires_in", DEFAULT_SESSION_SECONDS)
    val user = value.optJSONObject("user") ?: error("Authentication response is missing the user.")
    return AccountSession(
        accessToken = value.requiredString("access_token"),
        refreshToken = value.requiredString("refresh_token"),
        expiresAtMillis = value.optLong("expires_at").takeIf { it > 0L }?.times(1000L)
            ?: System.currentTimeMillis() + expiresIn * 1000L,
        profile = parseUser(user),
    )
}

private fun parseUser(user: JSONObject): AccountProfile {
    val metadata = user.optJSONObject("user_metadata") ?: JSONObject()
    val email = user.optString("email")
    val displayName = metadata.optString("display_name")
        .ifBlank { metadata.optString("full_name") }
        .ifBlank { email.substringBefore('@').ifBlank { "YouPlot member" } }
    return AccountProfile(user.requiredString("id"), email, displayName)
}

private fun JSONObject.requiredString(key: String): String = optString(key).takeIf(String::isNotBlank)
    ?: error("Authentication response is missing $key.")

private fun readResponse(status: Int, text: String): JSONObject {
    if (status !in 200..299) {
        val message = runCatching { JSONObject(text).optString("msg").ifBlank {
            JSONObject(text).optString("error_description").ifBlank { JSONObject(text).optString("error") }
        } }
            .getOrDefault("Account request failed.")
        throw SupabaseAuthException(status, message)
    }
    return if (text.isBlank()) JSONObject() else JSONObject(text)
}

class SupabaseAuthException(val statusCode: Int, message: String) : Exception(message)

private const val DEFAULT_SESSION_SECONDS = 3600L
