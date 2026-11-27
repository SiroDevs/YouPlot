package com.you.plot.core.data.network

import com.you.plot.core.domain.entity.BeaconMediaItem
import com.you.plot.core.domain.entity.BeaconPhotoUpload
import com.you.plot.core.domain.repos.BeaconMediaRemoteApi
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import java.net.URI
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import org.json.JSONArray
import org.json.JSONObject

// Calls the private media upload and owner moderation endpoints.
@Singleton
class BeaconMediaApiImpl @Inject constructor(
    private val httpClient: HttpClient,
    @param:Named("supabase_url") private val supabaseUrl: String,
    @param:Named("supabase_anon_key") private val anonKey: String,
) : BeaconMediaRemoteApi {
    override suspend fun getMedia(slug: String): List<BeaconMediaItem> {
        val response = httpClient.post("${baseUrl()}/rest/v1/rpc/get_media") {
            headers(anonKey)
            contentType(ContentType.Application.Json)
            setBody(JSONObject().put("p_slug", slug).toString())
        }
        val payload = readResponse(response.status.value, response.bodyAsText()) as? JSONArray
            ?: error("Gallery response is invalid.")
        return (0 until payload.length()).map { parseMedia(payload.getJSONObject(it)) }
    }

    override suspend fun upload(
        token: String,
        slug: String,
        photo: BeaconPhotoUpload,
        latitude: Double?,
        longitude: Double?,
    ): BeaconMediaItem {
        require(photo.bytes.size in 1..MAX_MEDIA_BYTES && photo.width > 0 && photo.height > 0)
        val sign = function("beacon-media-sign", token, JSONObject()
            .put("slug", slug).put("mime", JPEG_MIME).put("bytes", photo.bytes.size))
        val signedUrl = sign.requiredString("signed_url").also(::requireSafeUploadUrl)
        val uploadResponse = httpClient.put(signedUrl) {
            contentType(ContentType.Image.JPEG)
            setBody(photo.bytes)
        }
        readResponse(uploadResponse.status.value, uploadResponse.bodyAsText())

        val body = JSONObject()
            .put("slug", slug)
            .put("media_id", sign.requiredString("media_id"))
            .put("mime", JPEG_MIME)
            .put("bytes", photo.bytes.size)
            .put("width", photo.width)
            .put("height", photo.height)
            .put("lat", latitude ?: JSONObject.NULL)
            .put("lng", longitude ?: JSONObject.NULL)
            .put("caption", JSONObject.NULL)
            .put("taken_at", photo.takenAt ?: JSONObject.NULL)
        val committed = function("beacon-media-commit", token, body)
        return parseMedia(committed.getJSONObject("media"))
    }

    override suspend fun delete(token: String, slug: String, mediaId: String) {
        function("beacon-media-moderate", token, JSONObject()
            .put("slug", slug).put("action", "delete_media").put("media_id", mediaId))
    }

    override suspend fun setGalleryEnabled(token: String, slug: String, enabled: Boolean) {
        function("beacon-media-moderate", token, JSONObject()
            .put("slug", slug).put("action", "set_gallery_enabled").put("gallery_enabled", enabled))
    }

    private suspend fun function(name: String, token: String, body: JSONObject): JSONObject {
        val response = httpClient.post("${baseUrl()}/functions/v1/$name") {
            headers(token)
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }
        return readResponse(response.status.value, response.bodyAsText()) as? JSONObject
            ?: error("Gallery response is invalid.")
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

private fun parseMedia(value: JSONObject) = BeaconMediaItem(
    id = value.requiredString("id"),
    mime = value.requiredString("mime"),
    bytes = value.getInt("bytes"),
    width = value.getInt("width"),
    height = value.getInt("height"),
    latitude = value.optionalDouble("lat"),
    longitude = value.optionalDouble("lng"),
    caption = value.optionalString("caption"),
    takenAt = value.optionalString("taken_at"),
    createdAt = value.requiredString("created_at"),
)

private fun JSONObject.requiredString(key: String): String = optString(key).takeIf(String::isNotBlank)
    ?: error("Gallery response is missing $key.")

private fun JSONObject.optionalString(key: String): String? =
    if (isNull(key)) null else optString(key).takeIf(String::isNotBlank)

private fun JSONObject.optionalDouble(key: String): Double? =
    if (isNull(key)) null else optDouble(key).takeIf(Double::isFinite)

private fun requireSafeUploadUrl(value: String) {
    val endpoint = URI(value)
    require(endpoint.scheme == "https" || endpoint.scheme == "http" && endpoint.host == "10.0.2.2")
}

private fun readResponse(status: Int, text: String): Any {
    if (status !in 200..299) {
        val code = runCatching { JSONObject(text).optString("error") }.getOrDefault("media_unavailable")
        throw BeaconApiException(status, code)
    }
    return runCatching { JSONArray(text) as Any }.getOrElse { JSONObject(text) }
}

private const val JPEG_MIME = "image/jpeg"
private const val MAX_MEDIA_BYTES = 8_000_000
