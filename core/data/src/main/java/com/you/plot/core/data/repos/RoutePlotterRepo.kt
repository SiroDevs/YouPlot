package com.you.plot.core.data.repos

import com.you.plot.core.common.entity.ElevationPoint
import com.you.plot.core.common.entity.LatLng
import com.you.plot.core.common.entity.RouteCandidate
import com.you.plot.core.common.utils.MapConstants
import com.you.plot.core.common.utils.buildElevationStats
import com.you.plot.core.common.utils.buildFallbackCandidates
import com.you.plot.core.common.utils.countryName
import com.you.plot.core.common.utils.decodePolyline6
import com.you.plot.core.common.utils.haversineKm
import com.you.plot.core.domain.entity.WaypointSearchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.sin

@Singleton
class PlotterRepo @Inject constructor(
    @Named("osm_user_agent") private val osmUserAgent: String,
) {
    suspend fun searchLocations(query: String): List<WaypointSearchResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val encoded = URLEncoder.encode(query, "UTF-8")
                val urlString = "${MapConstants.PHOTON_BASE}/api/?q=$encoded&limit=10&lang=en"
                val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                    setRequestProperty("User-Agent", osmUserAgent)
                    setRequestProperty("Accept-Language", "en")
                    connectTimeout = 8_000
                    readTimeout = 8_000
                }
                val json = conn.inputStream.bufferedReader().readText()
                conn.disconnect()
                val root = JSONObject(json)
                val features = root.getJSONArray("features")
                (0 until features.length()).map { i ->
                    val feat = features.getJSONObject(i)
                    val props = feat.getJSONObject("properties")
                    val coords = feat.getJSONObject("geometry").getJSONArray("coordinates")
                    val lon = coords.getDouble(0)
                    val lat = coords.getDouble(1)
                    // Build a nice display name from available properties
                    val name = props.optString("name")
                    val street = props.optString("street")
                    val city = props.optString("city")
                    val state = props.optString("state")
                    val country = props.optString("country")
                    val parts = listOfNotNull(
                        name.ifEmpty { null },
                        street.ifEmpty { null },
                        city.ifEmpty { null },
                        state.ifEmpty { null },
                        country.ifEmpty { null },
                    )
                    val displayName = parts.joinToString(", ").take(80)
                    WaypointSearchResult(
                        displayName = displayName.ifEmpty { "$lat, $lon" },
                        latLng = LatLng(lat, lon),
                    )
                }
            }.getOrElse { e ->
                e.printStackTrace()
                // Fallback to Nominatim if Photon fails
                runCatching {
                    val encoded = URLEncoder.encode(query, "UTF-8")
                    val urlString = "${MapConstants.NOMINATIM_BASE}search" +
                        "?q=$encoded&format=jsonv2&limit=10&addressdetails=1"
                    val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                        setRequestProperty("User-Agent", osmUserAgent)
                        setRequestProperty("Accept-Language", "en")
                        connectTimeout = 8_000
                        readTimeout = 8_000
                    }
                    val json = conn.inputStream.bufferedReader().readText()
                    conn.disconnect()
                    val arr = org.json.JSONArray(json)
                    (0 until arr.length()).map { i ->
                        val obj = arr.getJSONObject(i)
                        WaypointSearchResult(
                            displayName = obj.getString("display_name").take(80),
                            latLng = LatLng(obj.getDouble("lat"), obj.getDouble("lon")),
                        )
                    }
                }.getOrElse { emptyList() }
            }
        }

    suspend fun fetchRouteCandidates(
        start: LatLng,
        end: LatLng,
        via: List<LatLng>,
    ): List<RouteCandidate> = withContext(Dispatchers.IO) {
        runCatching {
            val allPoints = listOf(start) + via + listOf(end)
            val coordStr = allPoints.joinToString(";") { "${it.longitude},${it.latitude}" }
            val url = "${MapConstants.OSRM_ROUTER}/$coordStr" +
                "?overview=full&geometries=polyline6&alternatives=true&steps=false"

            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                setRequestProperty("User-Agent", osmUserAgent)
                connectTimeout = 10_000
                readTimeout = 10_000
            }
            val json = JSONObject(conn.inputStream.bufferedReader().readText())
            conn.disconnect()

            if (json.getString("code") != "Ok") return@runCatching emptyList()

            val routes = json.getJSONArray("routes")
            (0 until routes.length()).map { i ->
                val route = routes.getJSONObject(i)
                val decodedPoints = decodePolyline6(route.getString("geometry"))
                val distKm = route.getDouble("distance") / 1000.0

                val elevPoints = fetchElevationPoints(decodedPoints, distKm)
                val (gain, loss) = buildElevationStats(elevPoints)

                RouteCandidate(
                    id = i,
                    waypoints = decodedPoints,
                    elevationPoints = elevPoints,
                    totalDist = distKm,
                    elevationGain = gain,
                    elevationLoss = loss,
                    colorArgb = MapConstants.CANDIDATE_COLORS[i % MapConstants.CANDIDATE_COLORS.size],
                )
            }
        }.getOrElse { e ->
            e.printStackTrace()
            buildFallbackCandidates(start, end, via)
        }
    }


    suspend fun reverseGeocode(latLng: LatLng): String? = withContext(Dispatchers.IO) {
        runCatching {
            val url = "${MapConstants.PHOTON_BASE}/reverse?lon=${latLng.longitude}&lat=${latLng.latitude}&limit=1"
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                setRequestProperty("User-Agent", osmUserAgent)
                connectTimeout = 6_000; readTimeout = 6_000
            }
            val json = conn.inputStream.bufferedReader().readText()
            conn.disconnect()
            val feat = JSONObject(json).getJSONArray("features").optJSONObject(0) ?: return@runCatching null
            val props = feat.getJSONObject("properties")
            val name = props.optString("name")
            val street = props.optString("street")
            val city = props.optString("city")
            listOfNotNull(name.ifEmpty { null }, street.ifEmpty { null }, city.ifEmpty { null })
                .joinToString(", ").ifEmpty { null }
        }.getOrNull()
    }

    suspend fun resolveAreaLabel(latLng: LatLng): String = withContext(Dispatchers.IO) {
        runCatching {
            val url = "${MapConstants.NOMINATIM_BASE}reverse?lat=${latLng.latitude}&lon=${latLng.longitude}" +
                "&format=jsonv2&zoom=14&addressdetails=1"
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                setRequestProperty("User-Agent", osmUserAgent)
                connectTimeout = 5_000; readTimeout = 5_000
            }
            val json = JSONObject(conn.inputStream.bufferedReader().readText())
            conn.disconnect()
            val addr = json.optJSONObject("address")
            listOfNotNull(
                addr?.optString("suburb")?.ifEmpty { null },
                addr?.optString("neighbourhood")?.ifEmpty { null },
                addr?.optString("village")?.ifEmpty { null },
                addr?.optString("town")?.ifEmpty { null },
                addr?.optString("city")?.ifEmpty { null },
                addr?.optString("county")?.ifEmpty { null },
                json.optString("display_name").split(",").firstOrNull()?.trim()?.ifEmpty { null },
            ).firstOrNull()
        }.getOrNull()
            ?: run {
                val ns = if (latLng.latitude >= 0) "Northern" else "Southern"
                val ew = if (latLng.longitude >= 0) "Eastern" else "Western"
                "$ns $ew Area"
            }
    }

    suspend fun searchLocationsWithCountry(query: String, countryCode: String): List<WaypointSearchResult> =
        withContext(Dispatchers.IO) {
            if (countryCode.isBlank()) return@withContext searchLocations(query)
            runCatching {
                val biasedQuery = countryName(countryCode)?.let { "$query, $it" } ?: query
                val encoded = URLEncoder.encode(biasedQuery, "UTF-8")
                val urlString = "${MapConstants.PHOTON_BASE}/api/?q=$encoded&limit=10&lang=en"
                val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                    setRequestProperty("User-Agent", osmUserAgent)
                    connectTimeout = 8_000; readTimeout = 8_000
                }
                val json = conn.inputStream.bufferedReader().readText()
                conn.disconnect()
                val features = JSONObject(json).getJSONArray("features")
                (0 until features.length()).mapNotNull { i ->
                    val feat = features.getJSONObject(i)
                    val props = feat.getJSONObject("properties")
                    val cc = props.optString("countrycode").lowercase()
                    if (cc.isNotBlank() && cc != countryCode.lowercase()) return@mapNotNull null
                    val coords = feat.getJSONObject("geometry").getJSONArray("coordinates")
                    val lon = coords.getDouble(0); val lat = coords.getDouble(1)
                    val parts = listOfNotNull(
                        props.optString("name").ifEmpty { null },
                        props.optString("street").ifEmpty { null },
                        props.optString("city").ifEmpty { null },
                        props.optString("state").ifEmpty { null },
                    )
                    WaypointSearchResult(
                        displayName = parts.joinToString(", ").take(80).ifEmpty { "$lat, $lon" },
                        latLng = LatLng(lat, lon),
                    )
                }
            }.getOrElse {
                runCatching { nominatimSearch(query, countryCode) }.getOrElse { emptyList() }
            }
        }

    private fun nominatimSearch(query: String, countryCode: String): List<WaypointSearchResult> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val urlString = "${MapConstants.NOMINATIM_BASE}search" +
            "?q=$encoded&format=jsonv2&limit=10&addressdetails=1&countrycodes=$countryCode"
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            setRequestProperty("User-Agent", osmUserAgent)
            setRequestProperty("Accept-Language", "en")
            connectTimeout = 8_000; readTimeout = 8_000
        }
        val json = conn.inputStream.bufferedReader().readText()
        conn.disconnect()
        val arr = org.json.JSONArray(json)
        return (0 until arr.length()).map { i ->
            val obj = arr.getJSONObject(i)
            WaypointSearchResult(
                displayName = obj.getString("display_name").take(80),
                latLng = LatLng(obj.getDouble("lat"), obj.getDouble("lon")),
            )
        }
    }

    /**
     * Samples the route geometry and looks up an elevation for each sample.
     *
     * Providers are tried in order (Open-Meteo, then Open-Topo-Data). If every provider
     * fails we return a flat profile spanning the route so downstream stats degrade to
     * zero gain/loss instead of crashing.
     */
    suspend fun fetchElevationPoints(
        decodedPoints: List<LatLng>,
        distKm: Double,
    ): List<ElevationPoint> = withContext(Dispatchers.IO) {
        if (decodedPoints.isEmpty()) return@withContext emptyList()

        val sampled = sampleGeometry(decodedPoints, MapConstants.ELEVATION_MAX_POINTS)
        val elevations = runCatching { fetchOpenMeteoElevations(sampled) }
            .onFailure { it.printStackTrace() }
            .getOrNull()
            ?: runCatching { fetchOpenTopoDataElevations(sampled) }
                .onFailure { it.printStackTrace() }
                .getOrNull()

        if (elevations == null) {
            return@withContext listOf(
                ElevationPoint(dist = 0.0, elevation = 0.0),
                ElevationPoint(dist = distKm, elevation = 0.0),
            )
        }

        var cumDist = 0.0
        sampled.mapIndexed { i, p ->
            if (i > 0) cumDist += haversineKm(sampled[i - 1], p)
            ElevationPoint(dist = cumDist, elevation = elevations[i])
        }
    }

    /** GET https://api.open-meteo.com/v1/elevation?latitude=a,b&longitude=c,d -> {"elevation":[..]} */
    private fun fetchOpenMeteoElevations(points: List<LatLng>): List<Double> {
        val lats = points.joinToString(",") { "%.5f".format(Locale.US, it.latitude) }
        val lngs = points.joinToString(",") { "%.5f".format(Locale.US, it.longitude) }
        val url = "${MapConstants.ELEVATION_OPEN_METEO}?latitude=$lats&longitude=$lngs"
        val arr = JSONObject(httpGet(url)).getJSONArray("elevation")
        require(arr.length() == points.size) { "Open-Meteo returned ${arr.length()} of ${points.size} points" }
        return fillGaps(List(arr.length()) { i -> arr.optDouble(i, Double.NaN) })
    }

    /** GET https://api.opentopodata.org/v1/srtm30m?locations=lat,lng|lat,lng -> {"results":[{"elevation":..}]} */
    private fun fetchOpenTopoDataElevations(points: List<LatLng>): List<Double> {
        val locations = points.joinToString("|") {
            "%.5f,%.5f".format(Locale.US, it.latitude, it.longitude)
        }
        val url = "${MapConstants.ELEVATION_OPEN_TOPO_DATA}?locations=${URLEncoder.encode(locations, "UTF-8")}"
        val json = JSONObject(httpGet(url))
        require(json.optString("status") == "OK") { "Open-Topo-Data status: ${json.optString("status")}" }
        val results = json.getJSONArray("results")
        require(results.length() == points.size) { "Open-Topo-Data returned ${results.length()} of ${points.size} points" }
        return fillGaps(List(results.length()) { i ->
            val obj = results.getJSONObject(i)
            if (obj.isNull("elevation")) Double.NaN else obj.getDouble("elevation")
        })
    }

    /** Points with no DEM coverage come back null/NaN; carry the neighbouring value across. */
    private fun fillGaps(raw: List<Double>): List<Double> {
        val firstValid = raw.firstOrNull { !it.isNaN() } ?: error("No elevation data returned")
        var last = firstValid
        return raw.map { v -> if (v.isNaN()) last else v.also { last = it } }
    }

    private fun httpGet(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("User-Agent", osmUserAgent)
            setRequestProperty("Accept", "application/json")
            connectTimeout = 10_000
            readTimeout = 20_000
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                val err = conn.errorStream?.bufferedReader()?.readText().orEmpty().take(200)
                error("HTTP $code from ${url.substringBefore('?')}: $err")
            }
            return conn.inputStream.bufferedReader().readText()
        } finally {
            conn.disconnect()
        }
    }

    private fun sampleGeometry(geom: List<LatLng>, targetCount: Int): List<LatLng> {
        if (geom.size <= targetCount) return geom
        // Spread samples evenly and always include the final point so the profile reaches the finish.
        val step = (geom.size - 1).toDouble() / (targetCount - 1)
        return List(targetCount) { i -> geom[minOf(Math.round(i * step).toInt(), geom.size - 1)] }
    }
}
