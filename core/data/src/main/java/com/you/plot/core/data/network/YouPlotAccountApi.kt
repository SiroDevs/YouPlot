package com.you.plot.core.data.network

import com.you.plot.core.domain.entity.AccountProfile
import com.you.plot.core.domain.entity.AccountSession
import com.you.plot.core.domain.repos.AccountRemoteApi
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.patch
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
import org.json.JSONObject

// Calls the YouPlot Gmail-code account API over HTTPS.
@Singleton
class YouPlotAccountApi @Inject constructor(
    private val client: HttpClient,
    @Named("youplot_web_url") private val youPlotWebUrl: String,
) : AccountRemoteApi {
    override suspend fun requestSignInCode(email: String) {
        post("/api/auth/request-code", JSONObject().put("email", email))
    }

    override suspend fun verifySignInCode(email: String, code: String): AccountSession = parseSession(
        post("/api/auth/verify-code", JSONObject().put("email", email).put("code", code)),
    )

    override suspend fun refresh(session: AccountSession): AccountSession = parseSession(
        post("/api/auth/refresh", JSONObject().put("refreshToken", session.refreshToken)),
    )

    override suspend fun getProfile(accessToken: String): AccountProfile = parseUser(
        responseObject(get("/api/auth/me", accessToken)).requiredObject("user"),
    )

    override suspend fun setDisplayName(accessToken: String, displayName: String) {
        patch("/api/auth/profile", accessToken, JSONObject().put("displayName", displayName))
    }

    override suspend fun deleteAccount(accessToken: String) {
        responseObject(delete("/api/auth/account", accessToken))
    }

    override suspend fun logout(refreshToken: String) {
        post("/api/auth/logout", JSONObject().put("refreshToken", refreshToken))
    }

    private suspend fun post(path: String, body: JSONObject): JSONObject = responseObject(
        client.post("${baseUrl()}$path") {
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        },
    )

    private suspend fun get(path: String, accessToken: String): HttpResponse = client.get("${baseUrl()}$path") {
        headers(accessToken)
    }

    private suspend fun patch(path: String, accessToken: String, body: JSONObject): JSONObject = responseObject(
        client.patch("${baseUrl()}$path") {
            headers(accessToken)
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        },
    )

    private suspend fun delete(path: String, accessToken: String): HttpResponse = client.delete("${baseUrl()}$path") {
        headers(accessToken)
    }

    private fun io.ktor.client.request.HttpRequestBuilder.headers(accessToken: String) {
        header(HttpHeaders.Authorization, "Bearer $accessToken")
    }

    private fun baseUrl(): String {
        val endpoint = URI(youPlotWebUrl)
        require(endpoint.host != null && endpoint.scheme == "https") { "YouPlot web URL is invalid." }
        return youPlotWebUrl.trimEnd('/')
    }
}

private fun parseSession(value: JSONObject): AccountSession {
    val user = value.requiredObject("user")
    val expiresIn = value.optLong("expiresIn", DEFAULT_SESSION_SECONDS)
    return AccountSession(
        accessToken = value.requiredString("accessToken"),
        refreshToken = value.requiredString("refreshToken"),
        expiresAtMillis = System.currentTimeMillis() + expiresIn * 1000L,
        profile = parseUser(user),
    )
}

private fun parseUser(value: JSONObject): AccountProfile = AccountProfile(
    userId = value.requiredString("userId"),
    email = value.requiredString("email"),
    displayName = value.requiredString("displayName"),
)

private fun JSONObject.requiredString(key: String): String = optString(key).takeIf(String::isNotBlank)
    ?: error("Account response is missing $key.")

private fun JSONObject.requiredObject(key: String): JSONObject = optJSONObject(key)
    ?: error("Account response is missing $key.")

private suspend fun responseObject(response: HttpResponse): JSONObject {
    val text = response.bodyAsText()
    if (response.status.value !in 200..299) {
        val code = runCatching { JSONObject(text).optString("code") }.getOrDefault("auth_unavailable")
        throw YouPlotAuthException(response.status.value, code)
    }
    return if (text.isBlank()) JSONObject() else JSONObject(text)
}

class YouPlotAuthException(val statusCode: Int, message: String) : Exception(message)

private const val DEFAULT_SESSION_SECONDS = 900L
