package com.you.plot.app

import com.you.plot.app.privacy.SentryLocationScrubber
import io.sentry.Breadcrumb
import io.sentry.SentryEvent
import io.sentry.protocol.Geo
import io.sentry.protocol.Message
import io.sentry.protocol.Request
import io.sentry.protocol.SentryException
import io.sentry.protocol.User
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

// Verifies location-bearing Sentry event fields are removed before upload.
class SentryLocationScrubberTest {
    @Test
    // Scrubs coordinate text, structured location fields, and request queries.
    fun removesLocationFromEventPayloads() {
        val event = SentryEvent().apply {
            message = Message().apply {
                message = "GPS -1.2864, 36.8172"
                params = listOf("latitude=-1.2864")
            }
            exceptions = listOf(SentryException().apply { value = "Fix -1.2864, 36.8172" })
            breadcrumbs = listOf(Breadcrumb("At -1.2864, 36.8172").apply {
                setData("latitude", -1.2864)
                setData("summary", "Trip -1.2864, 36.8172")
            })
            request = Request().apply {
                url = "https://example.test/track?lat=-1.2864&lng=36.8172"
                queryString = "lat=-1.2864&lng=36.8172"
                data = mapOf("latitude" to "-1.2864", "summary" to "Trip -1.2864, 36.8172")
            }
            user = User().apply { ipAddress = "192.0.2.1"; geo = Geo() }
            setTags(mapOf("latitude" to "-1.2864", "state" to "live"))
            setExtras(mapOf("coordinates" to listOf(-1.2864, 36.8172), "summary" to "Trip -1.2864, 36.8172"))
            contexts.put("gps", mapOf("lat" to -1.2864, "source" to "device"))
        }

        val scrubbed = SentryLocationScrubber.scrub(event)
        val breadcrumb = requireNotNull(scrubbed.breadcrumbs).single()

        assertEquals("GPS [location redacted]", scrubbed.message?.message)
        assertEquals("latitude=[redacted]", scrubbed.message?.params?.single())
        assertEquals("Fix [location redacted]", scrubbed.exceptions?.single()?.value)
        assertFalse(breadcrumb.data.containsKey("latitude"))
        assertEquals("Trip [location redacted]", breadcrumb.data["summary"])
        assertEquals("https://example.test/track", scrubbed.request?.url)
        assertNull(scrubbed.request?.queryString)
        assertEquals(mapOf("summary" to "Trip [location redacted]"), scrubbed.request?.data)
        assertNull(scrubbed.user?.ipAddress)
        assertNull(scrubbed.user?.geo)
        assertFalse(scrubbed.tags.orEmpty().containsKey("latitude"))
        assertEquals("live", scrubbed.tags.orEmpty()["state"])
        assertFalse(scrubbed.extras.orEmpty().containsKey("coordinates"))
        assertEquals("Trip [location redacted]", scrubbed.extras.orEmpty()["summary"])
        assertEquals(mapOf("source" to "device"), scrubbed.contexts["gps"])
    }

    @Test
    // Redacts coordinate pairs and labeled values written with exponents.
    fun removesScientificNotationCoordinates() {
        val event = SentryEvent().apply {
            message = Message().apply {
                message = "GPS 1.2e-4, -3.4E+1"
                params = listOf("lat=1.2e-4")
            }
        }

        val scrubbed = SentryLocationScrubber.scrub(event)

        assertEquals("GPS [location redacted]", scrubbed.message?.message)
        assertEquals("lat=[redacted]", scrubbed.message?.params?.single())
    }

    @Test
    // Redacts valid GeoJSON longitude-latitude pairs.
    fun removesLongitudeLatitudeCoordinates() {
        val event = SentryEvent().apply {
            message = Message().apply { message = "GeoJSON 151.2093, -33.8688" }
        }

        val scrubbed = SentryLocationScrubber.scrub(event)

        assertEquals("GeoJSON [location redacted]", scrubbed.message?.message)
    }
}
