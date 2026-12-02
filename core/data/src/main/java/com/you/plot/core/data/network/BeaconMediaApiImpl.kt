package com.you.plot.core.data.network

import com.you.plot.core.domain.entity.BeaconMediaItem
import com.you.plot.core.domain.entity.BeaconPhotoUpload
import com.you.plot.core.domain.repos.AccountSessionProvider
import com.you.plot.core.domain.repos.BeaconMediaRemoteApi
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import java.net.URI
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import org.json.JSONArray
import org.json.JSONObject

// Uploads photos to the owner Storage path and commits authenticated metadata.
@Singleton
class BeaconMediaApiImpl @Inject constructor(
    private val httpClient: HttpClient,
    private val sessionProvider: AccountSessionProvider,
    @param:Named("supabase_url") private val supabaseUrl: String,
    @param:Named("NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY") private val anonKey: String,
) : BeaconMediaRemoteApi {
    override suspend fun getMedia(slug: String): List<BeaconMediaItem> {
        val response = httpClient.post("${baseUrl()}/functions/v1/beacon-media-urls") {
            headers(anonKey)
            contentType(ContentType.Application.Json)
            setBody(JSONObject().put("slug", slug).toString())
        }
        val payload = JSONObject(readResponse(response.status.value, response.bodyAsText()))
            .optJSONArray("items") ?: JSONArray()
        return (0 until payload.length()).map { parseMedia(payload.getJSONObject(it)) }
    }

    override suspend fun upload(
        beaconId: String,
        photo: BeaconPhotoUpload,
        latitude: Double?,
        longitude: Double?,
    ): BeaconMediaItem {
        require(beaconId.isUuid() && photo.bytes.size in 1..MAX_MEDIA_BYTES && photo.width > 0 && photo.height > 0)
        val mediaId = UUID.randomUUID().toString()
        val path = "/storage/v1/object/beacon-media/$beaconId/$mediaId.jpg"
        storageRequest { token -> uploadObject(path, photo, token) }
        try {
            val commit = JSONObject(authorizedRequest { token -> post("/functions/v1/beacon-media-commit", token,
                JSONObject()
                    .put("beacon_id", beaconId)
                    .put("media_id", mediaId)
                    .put("mime", JPEG_MIME)
                    .put("bytes", photo.bytes.size)
                    .put("width", photo.width)
                    .put("height", photo.height)
                    .put("lat", latitude ?: JSONObject.NULL)
                    .put("lng", longitude ?: JSONObject.NULL)
                    .put("taken_at", photo.takenAt ?: JSONObject.NULL)) })
            return BeaconMediaItem(
                id = commit.requiredString("id"), mime = JPEG_MIME, bytes = photo.bytes.size,
                width = photo.width, height = photo.height, latitude = latitude, longitude = longitude,
                caption = null, takenAt = photo.takenAt, createdAt = Instant.now().toString(),
            )
        } catch (exception: Exception) {
            runCatching { deleteStorageObject(path) }
            throw exception
        }
    }

    override suspend fun delete(beaconId: String, mediaId: String) {
        authorizedRequest { token -> post("/functions/v1/beacon-media-delete", token,
            JSONObject().put("beacon_id", beaconId).put("media_id", mediaId)) }
    }

    private suspend fun deleteStorageObject(path: String) {
        storageRequest { token ->
            httpClient.delete("${baseUrl()}$path") { ownerHeaders(token) }
        }
    }

    private suspend fun uploadObject(path: String, photo: BeaconPhotoUpload, token: String): HttpResponse =
        httpClient.put("${baseUrl()}$path") {
            ownerHeaders(token)
            contentType(ContentType.Image.JPEG)
            setBody(photo.bytes)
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
        return readResponse(response.status.value, response.bodyAsText())
    }

    private suspend fun storageRequest(request: suspend (String) -> HttpResponse) {
        var response = request(sessionProvider.requireAccessToken())
        if (response.status.value == HTTP_UNAUTHORIZED) {
            response = request(sessionProvider.requireAccessToken(forceRefresh = true))
        }
        readResponse(response.status.value, response.bodyAsText())
    }

    private fun io.ktor.client.request.HttpRequestBuilder.ownerHeaders(token: String) {
        header("apikey", anonKey)
        header(HttpHeaders.Authorization, "Bearer $token")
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

private fun parseMedia(value: JSONObject) = BeaconMediaItem(
    id = value.requiredString("id"), mime = JPEG_MIME, bytes = value.optInt("bytes"),
    width = value.optInt("width"), height = value.optInt("height"),
    latitude = value.optionalDouble("lat"), longitude = value.optionalDouble("lng"),
    caption = value.optionalString("caption"), takenAt = value.optionalString("taken_at"),
    createdAt = value.requiredString("created_at"),
)

private fun JSONObject.requiredString(key: String): String = optString(key).takeIf(String::isNotBlank)
    ?: error("Gallery response is missing $key.")

private fun JSONObject.optionalString(key: String) = if (isNull(key)) null else optString(key).takeIf(String::isNotBlank)
private fun JSONObject.optionalDouble(key: String) = if (isNull(key)) null else optDouble(key).takeIf(Double::isFinite)
private fun String.isUuid() = UUID_PATTERN.matches(this)

private fun readResponse(status: Int, text: String): String {
    if (status !in 200..299) {
        val code = runCatching { JSONObject(text).optString("error") }.getOrDefault("media_unavailable")
        throw BeaconApiException(status, code)
    }
    return text
}

private const val JPEG_MIME = "image/jpeg"
private const val MAX_MEDIA_BYTES = 8_000_000
private const val HTTP_UNAUTHORIZED = 401
private val UUID_PATTERN = Regex("^[0-9a-fA-F-]{36}$")
