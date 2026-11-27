package com.you.plot.app.privacy

import io.sentry.Breadcrumb
import io.sentry.SentryEvent

// Removes location data from Sentry error events before upload.
internal object SentryLocationScrubber {
    private val locationKey = Regex(
        "(?i)(^|[._-])(lat|latitude|lon|lng|longitude|coords?|coordinates|location|geo)([._-]|$)",
    )
    private val namedCoordinate = Regex(
        "(?i)\\b[\"']?(lat(?:itude)?|lon(?:gitude)?|lng)[\"']?\\s*[:=]\\s*[-+]?\\d+(?:\\.\\d+)?",
    )
    private val coordinatePair = Regex(
        """(?<![\w.])[-+]?(?:[0-8]?\d(?:\.\d+)?|90(?:\.0+)?)\s*,\s*[-+]?(?:1[0-7]\d(?:\.\d+)?|180(?:\.0+)?|[0-9]?\d(?:\.\d+)?)(?![\w.])""",
    )

    // Sanitizes message, breadcrumb, request, user, and custom context data.
    fun scrub(event: SentryEvent): SentryEvent {
        event.message?.let { message ->
            message.message = redact(message.message)
            message.params = message.params?.map(::redactRequired)
        }
        event.exceptions?.forEach { exception -> exception.value = redact(exception.value) }
        event.breadcrumbs?.forEach(::scrubBreadcrumb)
        event.request?.let { request ->
            request.url = redactUrl(request.url)
            request.queryString = null
            request.data = redactValue(request.data)
        }
        event.user?.let { user ->
            user.ipAddress = null
            user.geo = null
        }
        event.setTags(redactMap(event.tags.orEmpty()).mapValues { it.value.toString() })
        event.setExtras(redactMap(event.extras.orEmpty()))
        scrubContexts(event)
        return event
    }

    // Removes coordinate fields from breadcrumb data.
    private fun scrubBreadcrumb(breadcrumb: Breadcrumb) {
        breadcrumb.message = redact(breadcrumb.message)
        breadcrumb.data.entries.toList().forEach { entry ->
            when {
                isLocationKey(entry.key) || entry.key.equals("http.query", ignoreCase = true) ->
                    breadcrumb.data.remove(entry.key)
                else -> breadcrumb.setData(entry.key, redactValue(entry.value))
            }
        }
    }

    // Removes geolocation contexts and scrubs custom context maps.
    private fun scrubContexts(event: SentryEvent) {
        event.contexts.entrySet().toList().forEach { entry ->
            if (isLocationKey(entry.key)) {
                event.contexts.remove(entry.key)
            } else if (entry.value is Map<*, *>) {
                event.contexts.put(entry.key, redactValue(entry.value))
            }
        }
    }

    // Removes location fields from nested maps.
    private fun redactMap(values: Map<*, *>): Map<String, Any?> = values.entries.mapNotNull { entry ->
        val key = entry.key?.toString() ?: return@mapNotNull null
        if (isLocationKey(key)) null else key to redactValue(entry.value)
    }.toMap()

    // Scrubs strings and nested collections while preserving non-text values.
    private fun redactValue(value: Any?): Any? = when (value) {
        is String -> redactRequired(value)
        is Map<*, *> -> redactMap(value)
        is Iterable<*> -> value.map(::redactValue)
        is Array<*> -> value.map(::redactValue)
        else -> value
    }

    // Redacts coordinate pairs and labeled latitude or longitude values.
    private fun redact(value: String?): String? = value?.let(::redactRequired)

    // Redacts coordinate strings.
    private fun redactRequired(value: String): String = coordinatePair.replace(
        namedCoordinate.replace(value) { it.groupValues[1] + "=[redacted]" },
        "[location redacted]",
    )

    // Removes query and fragment data from request URLs.
    private fun redactUrl(value: String?): String? = value
        ?.substringBefore('?')
        ?.substringBefore('#')
        ?.let(::redactRequired)

    // Recognizes context keys that can contain coordinates.
    private fun isLocationKey(value: String): Boolean = locationKey.containsMatchIn(value)
}
