package com.you.plot.app

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.you.plot.feature.extra.beacon.BeaconViewerUrlPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

// Verifies same-origin and beacon-route restrictions used by the Android viewer.
@RunWith(AndroidJUnit4::class)
class BeaconViewerUrlPolicyTest {
    private val slug = "abcdefghijklmnopqrstuv"

    // Normalizes hostname case and explicit HTTPS default ports.
    @Test
    fun normalizesConfiguredOriginAndAcceptsMatchingLink() {
        val origin = BeaconViewerUrlPolicy.allowedOrigin("HTTPS://YouPlot.example:443/")

        assertEquals("https://youplot.example", origin)
        assertEquals(
            "https://YOUPLOT.example:443/b/$slug",
            BeaconViewerUrlPolicy.validateLink("https://YOUPLOT.example:443/b/$slug", origin!!),
        )
    }

    // Rejects off-origin URLs, credentials, query strings, fragments, and malformed slugs.
    @Test
    fun rejectsUnsafeBeaconLinks() {
        val origin = requireNotNull(BeaconViewerUrlPolicy.allowedOrigin("https://youplot.example"))
        val invalidLinks = listOf(
            "https://attacker.example/b/$slug",
            "https://user@youplot.example/b/$slug",
            "https://youplot.example/b/$slug?redirect=https://attacker.example",
            "https://youplot.example/b/$slug#fragment",
            "https://youplot.example/b/short",
            "https://youplot.example/%2Fb%2F$slug",
        )

        invalidLinks.forEach { link ->
            assertNull("Unexpectedly accepted $link", BeaconViewerUrlPolicy.validateLink(link, origin))
        }
    }

    // Rejects navigations outside the configured beacon page, including user-info URLs.
    @Test
    fun restrictsWebViewNavigationToBeaconPage() {
        val origin = requireNotNull(BeaconViewerUrlPolicy.allowedOrigin("https://youplot.example"))

        assertTrue(BeaconViewerUrlPolicy.allowsNavigation(Uri.parse("https://youplot.example/b/$slug"), origin))
        assertFalse(BeaconViewerUrlPolicy.allowsNavigation(Uri.parse("https://user@youplot.example/b/$slug"), origin))
        assertFalse(BeaconViewerUrlPolicy.allowsNavigation(Uri.parse("https://youplot.example/account"), origin))
        assertFalse(BeaconViewerUrlPolicy.allowsNavigation(Uri.parse("https://youplot.example:444/b/$slug"), origin))
    }

    // Allows cleartext HTTP only for emulator-local development origins.
    @Test
    fun allowsHttpOnlyForEmulatorLocalOrigins() {
        assertEquals("http://10.0.2.2:3000", BeaconViewerUrlPolicy.allowedOrigin("http://10.0.2.2:3000"))
        assertEquals("http://localhost", BeaconViewerUrlPolicy.allowedOrigin("http://localhost"))
        assertNull(BeaconViewerUrlPolicy.allowedOrigin("http://youplot.example"))
        assertNull(BeaconViewerUrlPolicy.allowedOrigin("https://youplot.example:0"))
    }
}
