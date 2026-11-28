package com.you.plot.feature.extra.beacon

import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.you.plot.core.ui.action.AppTopBar
import com.you.plot.feature.extra.R

// Opens the existing live viewer in an origin-restricted in-app WebView.
@Composable
fun BeaconViewerScreen(webAppUrl: String, onBack: () -> Unit) {
    val baseOrigin = remember(webAppUrl) { safeWebOrigin(webAppUrl) }
    val input = rememberSaveable { mutableStateOf("") }
    val viewerUrl = rememberSaveable { mutableStateOf<String?>(null) }
    val error = rememberSaveable { mutableStateOf(false) }
    val loadFailed = rememberSaveable { mutableStateOf(false) }
    val loading = rememberSaveable { mutableStateOf(false) }
    val webViewState = remember { mutableStateOf<WebView?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            webViewState.value?.apply {
                stopLoading()
                loadUrl("about:blank")
                removeAllViews()
                destroy()
            }
        }
    }

    Scaffold(topBar = {
        AppTopBar(
            title = stringResource(R.string.beacon_viewer_title),
            showGoBack = true,
            onNavIconClick = onBack,
        )
    }) { padding ->
        when {
            baseOrigin == null -> Text(
                stringResource(R.string.beacon_viewer_missing_web_url),
                Modifier.fillMaxWidth().padding(padding).padding(16.dp),
            )
            viewerUrl.value == null -> Column(
                Modifier.fillMaxSize().padding(padding).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.beacon_viewer_description))
                OutlinedTextField(
                    value = input.value,
                    onValueChange = { input.value = it.take(MAX_LINK_LENGTH); error.value = false },
                    label = { Text(stringResource(R.string.beacon_viewer_link_label)) },
                    placeholder = { Text(stringResource(R.string.beacon_viewer_link_placeholder)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error.value) Text(stringResource(R.string.beacon_viewer_invalid_link))
                Button(onClick = {
                    viewerUrl.value = validateBeaconUrl(input.value, baseOrigin)
                    error.value = viewerUrl.value == null
                    loadFailed.value = false
                    loading.value = viewerUrl.value != null
                }, enabled = input.value.isNotBlank()) {
                    Text(stringResource(R.string.beacon_viewer_open))
                }
            }
            else -> Box(Modifier.fillMaxSize().padding(padding)) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        WebView(context).apply {
                            webViewState.value = this
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            settings.safeBrowsingEnabled = true
                            webChromeClient = WebChromeClient()
                            webViewClient = restrictedClient(
                                baseOrigin,
                                onLoadStarted = { loading.value = true },
                                onLoadFinished = { loading.value = false },
                                onLoadFailure = {
                                    loading.value = false
                                    loadFailed.value = true
                                },
                            )
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
                        }
                    },
                    update = { view ->
                        if (view.url != viewerUrl.value) view.loadUrl(requireNotNull(viewerUrl.value))
                    }
                )
                if (loading.value && !loadFailed.value) BeaconViewerLoadingSkeleton()
                if (loadFailed.value) Text(
                    stringResource(R.string.beacon_viewer_load_failed),
                    Modifier.align(Alignment.TopCenter).padding(12.dp),
                )
            }
        }
    }
}

// Keeps WebView navigation inside the configured beacon page and reports load failures.
private fun restrictedClient(
    origin: String,
    onLoadStarted: () -> Unit,
    onLoadFinished: () -> Unit,
    onLoadFailure: () -> Unit,
) = object : WebViewClient() {
    override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest): Boolean =
        !isBeaconPath(request.url, origin)

    override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) = onLoadStarted()

    override fun onPageFinished(view: WebView, url: String?) = onLoadFinished()

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        if (request.isForMainFrame) onLoadFailure()
    }
}

// Accepts only HTTPS origins, with emulator-local HTTP for development.
private fun safeWebOrigin(value: String): String? {
    val uri = Uri.parse(value.trim())
    val localHttp = uri.scheme == "http" && uri.host in setOf("10.0.2.2", "localhost")
    if (uri.host.isNullOrBlank() || uri.userInfo != null || uri.query != null || uri.fragment != null) return null
    if (uri.scheme != "https" && !localHttp) return null
    if (uri.path.orEmpty().isNotEmpty() && uri.path != "/") return null
    return "${uri.scheme}://${uri.host}${if (uri.port > 0) ":${uri.port}" else ""}"
}

// Requires a same-origin link containing one valid beacon slug.
private fun validateBeaconUrl(value: String, origin: String): String? {
    val uri = Uri.parse(value.trim())
    if (uri.userInfo != null || uri.query != null || uri.fragment != null) return null
    if (originOf(uri) != origin || !isBeaconPath(uri, origin)) return null
    return uri.toString()
}

// Checks whether a navigation target remains on the supported beacon route.
private fun isBeaconPath(uri: Uri, origin: String): Boolean = originOf(uri) == origin &&
    BEACON_PATH.matches(uri.path.orEmpty()) && uri.query == null && uri.fragment == null

// Returns the normalized origin components used by the WebView allowlist.
private fun originOf(uri: Uri): String? = uri.host?.let {
    "${uri.scheme}://$it${if (uri.port > 0) ":${uri.port}" else ""}"
}

private const val MAX_LINK_LENGTH = 512
private val BEACON_PATH = Regex("/b/[A-Za-z0-9_-]{22}")
