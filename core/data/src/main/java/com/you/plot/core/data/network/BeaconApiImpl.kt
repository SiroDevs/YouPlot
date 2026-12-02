package com.you.plot.core.data.network

import com.you.plot.core.domain.entity.BeaconCreateRequest
import com.you.plot.core.domain.entity.BeaconCredentials
import com.you.plot.core.domain.entity.BeaconPublishStatus
import com.you.plot.core.domain.entity.BeaconShareLink
import com.you.plot.core.domain.entity.BeaconStats
import com.you.plot.core.domain.entity.BeaconUploadPoint
import com.you.plot.core.domain.repos.AccountSessionProvider
import com.you.plot.core.domain.repos.BeaconRemoteApi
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
import java.time.Instant
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import org.json.JSONArray
import org.json.JSONObject

// Calls account-authorized beacon functions and owner RPCs.
@Singleton
class BeaconApiImpl @Inject constructor(
    private val httpClient: HttpClient,
    private val sessionProvider: AccountSessionProvider,
    @Named("supabase_url") private val supabaseUrl: String,
    @Named("NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY") private val anonKey: String,
    @Named("youplot_web_url") private val webUrl: String,
) : BeaconRemoteApi {
    override suspend fun create(clientRef: String, request: BeaconCreateRequest): BeaconCredentials {
        require(request.chatMode in CHAT_MODES && request.delaySeconds in 0..MAX_DELAY_SECONDS)
        require(request.expiresInHours in 1..MAX_BEACON_LIFETIME_HOURS)
        val body = JSONObject()
            .put("client_ref", clientRef)
            .put("alias", request.alias)
            .put("title", request.title ?: JSONObject.NULL)
            .put("sport", request.sport ?: JSONObject.NULL)
            .put("chat_mode", request.chatMode)
            .put("show_speed", request.showSpeed)
            .put("delay_seconds", request.delaySeconds)
            .put("expires_in_hours", request.expiresInHours)
            .put("route", request.route?.toBeaconJson(request.waypointEtas) ?: JSONObject.NULL)
        val response = JSONObject(authorizedRequest { token -> post("/functions/v1/beacon-create", token, body) })
        return BeaconCredentials(
            remoteId = response.requiredString("beacon_id"),
            slug = response.requiredString("slug"),
            shareUrl = response.requiredString("share_url"),
            expiresAtMillis = Instant.parse(response.requiredString("expires_at")).toEpochMilli(),
            existing = response.optBoolean("existing"),
            status = response.requiredString("status"),
        )
    }

    override suspend fun getLastSequence(beaconId: String): Long {
        require(beaconId.isUuid())
        val response = JSONObject(authorizedRequest { token ->
            post("/functions/v1/beacon-state", token, JSONObject().put("beacon_id", beaconId))
        })
        return response.optLong("last_seq", -1L).also { check(it >= 0L) }
    }

    override suspend fun resetLink(beaconId: String): BeaconShareLink {
        require(beaconId.isUuid())
        val response = JSONObject(authorizedRequest { token ->
            post("/rest/v1/rpc/rotate_beacon_slug", token, JSONObject().put("p_beacon", beaconId))
        })
        val slug = response.requiredString("slug")
        require(SLUG_PATTERN.matches(slug))
        val shareUrl = "${webUrl.trimEnd('/')}/b/$slug"
        requireSafeShareUrl(shareUrl, slug)
        return BeaconShareLink(slug, shareUrl)
    }

    override suspend fun setState(beaconId: String, status: BeaconPublishStatus, stats: BeaconStats?) {
        stats?.requireValid()
        val response = JSONObject(authorizedRequest { token ->
            post("/functions/v1/beacon-state", token, JSONObject()
                .put("beacon_id", beaconId)
                .put("status", status.value)
                .put("stats", stats?.toJson() ?: JSONObject.NULL))
        })
        check(response.optString("status") == status.value)
    }

    override suspend fun updateStats(beaconId: String, stats: BeaconStats) {
        stats.requireValid()
        val response = JSONObject(authorizedRequest { token ->
            post("/functions/v1/beacon-state", token, JSONObject()
                .put("beacon_id", beaconId)
                .put("stats", stats.toJson()))
        })
        check(response.optString("status") in BEACON_STATUSES)
    }

    // Changes the public gallery state through the account-authorized endpoint.
    override suspend fun setGalleryVisibility(beaconId: String, enabled: Boolean) {
        val response = JSONObject(authorizedRequest { token ->
            post("/functions/v1/beacon-state", token, JSONObject()
                .put("beacon_id", beaconId)
                .put("gallery_enabled", enabled))
        })
        check(response.has("gallery_enabled") && response.optBoolean("gallery_enabled") == enabled)
    }

    override suspend fun end(beaconId: String, retentionHours: Int): Long? {
        require(retentionHours in RETENTION_HOURS)
        val response = JSONObject(authorizedRequest { token ->
            post("/functions/v1/beacon-end", token,
                JSONObject().put("beacon_id", beaconId).put("retain_hours", retentionHours))
        })
        return response.optString("expires_at").takeIf(String::isNotBlank)
            ?.let { Instant.parse(it).toEpochMilli() }
    }

    override suspend fun uploadPoints(beaconId: String, points: List<BeaconUploadPoint>): Int {
        require(beaconId.isUuid() && points.size in 1..MAX_UPLOAD_POINTS)
        val batch = JSONArray().apply { points.forEach { put(it.toJson()) } }
        val response = JSONObject(authorizedRequest { token ->
            post("/functions/v1/beacon-points", token,
                JSONObject().put("beacon_id", beaconId).put("points", batch))
        })
        return response.optInt("accepted", -1).also { check(it in 0..points.size) }
    }

    private suspend fun post(path: String, token: String, body: JSONObject): HttpResponse =
        httpClient.post("${baseUrl()}$path") {
            headers(token)
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }

    private suspend fun authorizedRequest(request: suspend (String) -> HttpResponse): String {
        var response = request(sessionProvider.requireAccessToken())
        if (response.status.value == HTTP_UNAUTHORIZED) {
            response = request(sessionProvider.requireAccessToken(forceRefresh = true))
        }
        val text = response.bodyAsText()
        if (response.status.value !in 200..299) {
            val code = runCatching { JSONObject(text).optString("error") }.getOrDefault("request_failed")
            throw BeaconApiException(
                response.status.value,
                code,
                parseRetryAfterMillis(response.headers["Retry-After"]),
            )
        }
        return text
    }

    private fun io.ktor.client.request.HttpRequestBuilder.headers(token: String) {
        header("apikey", anonKey)
        header(HttpHeaders.Authorization, "Bearer $token")
    }

    private fun baseUrl(): String {
        val endpoint = URI(supabaseUrl)
        require(endpoint.host != null && (endpoint.scheme == "https" ||
            endpoint.scheme == "http" && endpoint.host == "10.0.2.2"))
        require(anonKey.isNotBlank())
        return supabaseUrl.trimEnd('/')
    }
}

private const val HTTP_UNAUTHORIZED = 401
private const val MAX_DELAY_SECONDS = 3600
private const val MAX_BEACON_LIFETIME_HOURS = 720
private const val MAX_UPLOAD_POINTS = 100
private val RETENTION_HOURS = setOf(0, 1, 24, 168, 720)
private val CHAT_MODES = setOf("off", "owner_only", "members")
private val BEACON_STATUSES = setOf("live", "paused")
private val SLUG_PATTERN = Regex("^[A-Za-z0-9_-]{22}$")

private fun JSONObject.requiredString(key: String): String = optString(key).takeIf(String::isNotBlank)
    ?: error("Beacon response is missing $key.")

private fun String.isUuid() = UUID_PATTERN.matches(this)
private fun requireSafeShareUrl(value: String, slug: String) {
    val uri = URI(value)
    require(uri.host != null && (uri.scheme == "https" || uri.scheme == "http" && uri.host == "localhost") &&
        uri.path == "/b/$slug" && uri.query == null && uri.fragment == null)
}

private val UUID_PATTERN = Regex("^[0-9a-fA-F-]{36}$")
