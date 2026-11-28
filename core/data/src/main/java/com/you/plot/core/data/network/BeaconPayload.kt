package com.you.plot.core.data.network

import com.you.plot.core.domain.entity.BeaconStats
import com.you.plot.core.domain.entity.BeaconUploadPoint
import com.you.plot.core.domain.entity.Route
import java.time.Instant
import org.json.JSONArray
import org.json.JSONObject

// Converts one breadcrumb to the compact ingest payload.
internal fun BeaconUploadPoint.toJson() = JSONObject()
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

// Builds the route payload used by the viewer snapshot.
internal fun Route.toBeaconJson(waypointEtas: Map<Long, Long>): JSONObject {
    val line = JSONArray()
    sampledPolyline().forEach { line.put(JSONArray().put(it.latitude).put(it.longitude)) }
    val stops = JSONArray()
    waypoints.sortedBy { it.orderIndex }.take(MAX_WAYPOINTS).forEach { waypoint ->
        stops.put(JSONObject()
            .put("name", waypoint.name.take(MAX_WAYPOINT_NAME_LENGTH))
            .put("lat", waypoint.position.latitude)
            .put("lng", waypoint.position.longitude)
            .put("order", waypoint.orderIndex)
            .apply {
                waypointEtas[waypoint.id]?.let { put("eta", Instant.ofEpochMilli(it).toString()) }
            })
    }
    return JSONObject().put("polyline", line).put("waypoints", stops)
}

private fun Route.sampledPolyline() = if (polyline.size <= MAX_POLYLINE_POINTS) polyline else
    (0 until MAX_POLYLINE_POINTS).map { index ->
        polyline[index * polyline.lastIndex / (MAX_POLYLINE_POINTS - 1)]
    }.distinctBy { it }

// Converts activity stats into the public snapshot contract.
internal fun BeaconStats.toJson() = JSONObject()
    .put("dist_km", distanceKm)
    .put("elapsed_s", elapsedSeconds)
    .put("eta_ms", etaMillis ?: JSONObject.NULL)
    .put("next_wp", nextWaypoint ?: JSONObject.NULL)
    .put("plan_day", planDay ?: JSONObject.NULL)
    .put("plan_days", planDays ?: JSONObject.NULL)

// Rejects statistics outside backend ranges before a request is sent.
internal fun BeaconStats.requireValid() {
    require(distanceKm.isFinite() && distanceKm in 0.0..MAX_ROUTE_DISTANCE_KM)
    require(elapsedSeconds in 0..MAX_ELAPSED_SECONDS)
    require(etaMillis == null || etaMillis in 0..MAX_SAFE_INTEGER)
    nextWaypoint?.let { require(it.length <= MAX_WAYPOINT_NAME_LENGTH) }
    require(planDay == null || planDay in 1..MAX_PLAN_DAYS)
    require(planDays == null || planDays in 1..MAX_PLAN_DAYS)
}

private const val MAX_POLYLINE_POINTS = 200
private const val MAX_WAYPOINTS = 32
private const val MAX_WAYPOINT_NAME_LENGTH = 60
private const val MAX_ELAPSED_SECONDS = 31_536_000L
private const val MAX_ROUTE_DISTANCE_KM = 100_000.0
private const val MAX_PLAN_DAYS = 365
private const val MAX_SAFE_INTEGER = 9_007_199_254_740_991L
