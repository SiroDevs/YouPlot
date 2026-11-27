package com.you.plot.core.data.network

import com.you.plot.core.domain.entity.BeaconCreateRequest
import com.you.plot.core.domain.entity.BeaconCredentials
import com.you.plot.core.domain.entity.BeaconPublishStatus
import com.you.plot.core.domain.entity.BeaconStats
import com.you.plot.core.domain.entity.BeaconShareLink
import com.you.plot.core.domain.entity.BeaconUploadPoint
import com.you.plot.core.domain.entity.Route
import com.you.plot.core.domain.repos.BeaconRemoteApi
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import java.net.URI
import java.time.Instant
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

// Calls the beacon Edge Functions with only the public project key and owner token.
@Singleton
class BeaconApiImpl @Inject constructor(
    private val httpClient: HttpClient,
    @Named("supabase_url") private val supabaseUrl: String,
    @Named("supabase_anon_key") private val anonKey: String,
) : BeaconRemoteApi {

    // Creates a beacon and validates its capability credentials.
    override suspend fun create(request: BeaconCreateRequest): BeaconCredentials {
        require(request.chatMode in CHAT_MODES) { "Beacon chat mode is invalid." }
        require(request.delaySeconds in 0..MAX_DELAY_SECONDS) { "Beacon delay is invalid." }
        require(request.expiresInHours in 1..MAX_BEACON_LIFETIME_HOURS) { "Beacon expiry is invalid." }
        val body = JSONObject()
            .put("alias", request.alias)
            .put("title", request.title ?: JSONObject.NULL)
            .put("sport", request.sport ?: JSONObject.NULL)
            .put("chat_mode", request.chatMode)
            .put("show_speed", request.showSpeed)
            .put("delay_seconds", request.delaySeconds)
            .put("expires_in_hours", request.expiresInHours)
            .put("route", request.route?.toBeaconJson(request.waypointEtas) ?: JSONObject.NULL)
        val response = postFunction("beacon-create", null, body)
        return BeaconCredentials(
            remoteId = response.requiredString("beacon_id"),
            slug = response.requiredString("slug"),
            shareUrl = response.requiredString("share_url"),
            publishToken = response.requiredString("publish_token"),
            expiresAtMillis = Instant.parse(response.requiredString("expires_at")).toEpochMilli(),
        )
    }

    // Replaces the public slug without changing the encrypted owner token.
    override suspend fun resetLink(token: String): BeaconShareLink {
        val response = postFunction("beacon-reset-link", token, JSONObject())
        val slug = response.requiredString("slug")
        require(SLUG_PATTERN.matches(slug)) { "Beacon slug is invalid." }
        val shareUrl = response.requiredString("share_url")
        val uri = URI(shareUrl)
        require(uri.host != null && (uri.scheme == "https" || uri.scheme == "http" && uri.host == "localhost") &&
            uri.path == "/b/$slug" && uri.query == null && uri.fragment == null) {
            "Beacon share link is invalid."
        }
        return BeaconShareLink(
            slug = slug,
            shareUrl = shareUrl,
        )
    }

    // Updates the live or paused state using the beacon's publish token.
    override suspend fun setState(token: String, status: BeaconPublishStatus, stats: BeaconStats?) {
        stats?.requireValid()
        val response = postFunction(
            "beacon-state",
            token,
            JSONObject().put("status", status.value).put("stats", stats?.toJson() ?: JSONObject.NULL),
        )
        check(response.optString("status") == status.value) { "Beacon state response is invalid." }
    }

    // Ends the beacon with one of the retention windows accepted by the API.
    override suspend fun end(token: String, retentionHours: Int): Long? {
        require(retentionHours in RETENTION_HOURS) { "Beacon retention is invalid." }
        val response = postFunction(
            "beacon-end",
            token,
            JSONObject().put("retain_hours", retentionHours),
        )
        check(response.optString("status") == "ended") { "Beacon end response is invalid." }
        return response.optString("expires_at").takeIf { it.isNotBlank() }
            ?.let { Instant.parse(it).toEpochMilli() }
    }

    // Uploads an ordered batch of privacy-filtered activity breadcrumbs.
    override suspend fun uploadPoints(token: String, points: List<BeaconUploadPoint>): Int {
        require(points.size in 1..MAX_UPLOAD_POINTS) { "Beacon point batch is invalid." }
        val batch = JSONArray()
        points.forEach { point -> batch.put(point.toJson()) }
        val response = postFunction("beacon-points", token, JSONObject().put("points", batch))
        return response.optInt("accepted", -1).also {
            check(it in 0..points.size) { "Beacon point response is invalid." }
        }
    }

    // Sends a bounded JSON request to one configured Supabase Edge Function.
    private suspend fun postFunction(function: String, token: String?, body: JSONObject): JSONObject {
        val endpoint = URI(supabaseUrl)
        require(endpoint.host != null && (endpoint.scheme == "https" ||
            endpoint.scheme == "http" && endpoint.host == "10.0.2.2")) {
            "Supabase URL must use HTTPS, except for Android emulator localhost."
        }
        require(anonKey.isNotBlank()) { "Supabase anon key is not configured." }
        val response = httpClient.post("${supabaseUrl.trimEnd('/')}/functions/v1/$function") {
            contentType(ContentType.Application.Json)
            header("apikey", anonKey)
            header(HttpHeaders.Authorization, "Bearer ${token ?: anonKey}")
            setBody(body.toString())
        }
        val responseText = response.bodyAsText()
        if (response.status.value !in 200..299) {
            val errorCode = runCatching { JSONObject(responseText).optString("error") }
                .getOrDefault("request_failed")
            throw BeaconApiException(response.status.value, errorCode)
        }
        return JSONObject(responseText)
    }
}

// Converts one buffered point to the compact ingest contract.
private fun BeaconUploadPoint.toJson() = JSONObject()
    .put("seq", sequence)
    .put("t", recordedAtMillis)
    .put("lat", latitude)
    .put("lng", longitude)
    .apply {
        accuracyMeters?.let { put("acc", it) }
        speedMetersPerSecond?.let { put("spd", it) }
        bearingDegrees?.let { put("brg", it) }
        altitudeMeters?.let { put("alt", it) }
        batteryPercent?.let { put("bat", it) }
    }

// Carries the HTTP status and stable Edge Function error code.
class BeaconApiException(val statusCode: Int, val errorCode: String) : Exception(errorCode)

// Builds a bounded route payload compatible with the viewer's route contract.
private fun Route.toBeaconJson(waypointEtas: Map<Long, Long>): JSONObject {
    val line = JSONArray()
    sampledPolyline().forEach { coordinate ->
        line.put(JSONArray().put(coordinate.latitude).put(coordinate.longitude))
    }
    val stops = JSONArray()
    waypoints.sortedBy { it.orderIndex }.take(MAX_WAYPOINTS).forEach { waypoint ->
        stops.put(
            JSONObject()
                .put("name", waypoint.name.take(MAX_WAYPOINT_NAME_LENGTH))
                .put("lat", waypoint.position.latitude)
                .put("lng", waypoint.position.longitude)
                .put("order", waypoint.orderIndex)
                .apply {
                    waypointEtas[waypoint.id]?.let { eta ->
                        put("eta", Instant.ofEpochMilli(eta).toString())
                    }
                },
        )
    }
    return JSONObject().put("polyline", line).put("waypoints", stops)
}

// Samples a long route while preserving its start and end coordinates.
private fun Route.sampledPolyline() = if (polyline.size <= MAX_POLYLINE_POINTS) {
    polyline
} else {
    (0 until MAX_POLYLINE_POINTS).map { index ->
        polyline[index * polyline.lastIndex / (MAX_POLYLINE_POINTS - 1)]
    }.distinctBy { it }
}

// Converts safe activity statistics into the backend's public JSON keys.
private fun BeaconStats.toJson() = JSONObject()
    .put("dist_km", distanceKm)
    .put("elapsed_s", elapsedSeconds)
    .put("eta_ms", etaMillis ?: JSONObject.NULL)
    .put("next_wp", nextWaypoint ?: JSONObject.NULL)
    .put("plan_day", planDay ?: JSONObject.NULL)
    .put("plan_days", planDays ?: JSONObject.NULL)

// Requires a non-empty string from an Edge Function response.
private fun JSONObject.requiredString(key: String): String = optString(key).takeIf { it.isNotBlank() }
    ?: error("Beacon response is missing $key.")

private const val MAX_POLYLINE_POINTS = 200
private const val MAX_WAYPOINTS = 32
private const val MAX_WAYPOINT_NAME_LENGTH = 40
private const val MAX_DELAY_SECONDS = 3600
private const val MAX_BEACON_LIFETIME_HOURS = 168
private const val MAX_ELAPSED_SECONDS = 31_536_000
private const val MAX_ROUTE_DISTANCE_KM = 1_000_000.0
private const val MAX_PLAN_DAYS = 365
private const val MAX_UPLOAD_POINTS = 100
private val SLUG_PATTERN = Regex("^[A-Za-z0-9_-]{22}$")
private const val MAX_SAFE_INTEGER = 9_007_199_254_740_991L
private val CHAT_MODES = setOf("off", "owner_only", "viewers")
private val RETENTION_HOURS = setOf(0, 1, 24, 168)

// Rejects statistics outside the ranges accepted by beacon-state.
private fun BeaconStats.requireValid() {
    require(distanceKm.isFinite() && distanceKm in 0.0..MAX_ROUTE_DISTANCE_KM)
    require(elapsedSeconds in 0..MAX_ELAPSED_SECONDS.toLong())
    require(etaMillis == null || etaMillis in 0..MAX_SAFE_INTEGER)
    nextWaypoint?.let { require(it.length <= 80) }
    require(planDay == null || planDay in 1..MAX_PLAN_DAYS)
    require(planDays == null || planDays in 1..MAX_PLAN_DAYS)
}
