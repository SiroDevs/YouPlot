package com.you.plot.core.data.network

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

// Carries an Edge Function HTTP status and its stable error code.
class BeaconApiException(
    val statusCode: Int,
    val errorCode: String,
    val retryAfterMillis: Long? = null,
) : Exception(errorCode)

// Parses either Retry-After seconds or its RFC 1123 date form.
fun parseRetryAfterMillis(value: String?, nowMillis: Long = System.currentTimeMillis()): Long? {
    val header = value?.trim()?.takeIf(String::isNotEmpty) ?: return null
    header.toLongOrNull()?.let { seconds ->
        return seconds.coerceIn(0L, Long.MAX_VALUE / MILLIS_PER_SECOND) * MILLIS_PER_SECOND
    }
    val retryAt = runCatching {
        ZonedDateTime.parse(header, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
    }.getOrNull() ?: return null
    return (retryAt - nowMillis).coerceAtLeast(0L)
}

private const val MILLIS_PER_SECOND = 1_000L
