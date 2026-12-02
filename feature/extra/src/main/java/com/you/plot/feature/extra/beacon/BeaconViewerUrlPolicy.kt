package com.you.plot.feature.extra.beacon

import android.net.Uri
import java.util.Locale

// Validates configured web origins and beacon-only WebView links.
object BeaconViewerUrlPolicy {
    const val MAX_LINK_LENGTH = 512

    private val beaconPath = Regex("/b/[A-Za-z0-9_-]{22}")

    // Returns a normalized HTTPS origin or an allowed emulator-local HTTP origin.
    fun allowedOrigin(value: String): String? {
        val uri = Uri.parse(value.trim())
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        if (host.isBlank() || uri.userInfo != null || uri.query != null || uri.fragment != null) return null
        if (uri.path.orEmpty() !in setOf("", "/")) return null

        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        val localHttp = scheme == "http" && host in setOf("10.0.2.2", "localhost")
        if (scheme != "https" && !localHttp) return null
        return normalizedOrigin(uri)
    }

    // Accepts one beacon URL on the configured origin without query or fragment data.
    fun validateLink(value: String, allowedOrigin: String): String? {
        val uri = Uri.parse(value.trim())
        if (!hasNoCredentialsOrExtras(uri) || normalizedOrigin(uri) != allowedOrigin) return null
        if (!isBeaconPath(uri)) return null
        return uri.toString()
    }

    // Keeps WebView top-level navigation on the configured beacon route.
    fun allowsNavigation(uri: Uri, allowedOrigin: String): Boolean =
        hasNoCredentialsOrExtras(uri) && normalizedOrigin(uri) == allowedOrigin && isBeaconPath(uri)

    // Rejects credential-bearing links and URL extras before navigation.
    private fun hasNoCredentialsOrExtras(uri: Uri): Boolean =
        uri.userInfo == null && uri.query == null && uri.fragment == null

    // Matches only a literal beacon path so encoded separators cannot widen the route.
    private fun isBeaconPath(uri: Uri): Boolean = beaconPath.matches(uri.encodedPath.orEmpty())

    // Normalizes case and default ports using browser origin semantics.
    private fun normalizedOrigin(uri: Uri): String? {
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        val port = uri.port
        if (port == 0 || port > 65535 || port < -1) return null
        val authorityHost = if (host.contains(':') && !host.startsWith("[")) "[$host]" else host
        val normalizedPort = when {
            port == -1 -> ""
            scheme == "https" && port == 443 -> ""
            scheme == "http" && port == 80 -> ""
            else -> ":$port"
        }
        return "$scheme://$authorityHost$normalizedPort"
    }
}
