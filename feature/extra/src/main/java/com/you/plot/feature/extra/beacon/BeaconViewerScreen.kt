package com.you.plot.feature.extra.beacon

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
    val baseOrigin = remember(webAppUrl) { BeaconViewerUrlPolicy.allowedOrigin(webAppUrl) }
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
                    onValueChange = { input.value = it.take(BeaconViewerUrlPolicy.MAX_LINK_LENGTH); error.value = false },
                    label = { Text(stringResource(R.string.beacon_viewer_link_label)) },
                    placeholder = { Text(stringResource(R.string.beacon_viewer_link_placeholder)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error.value) Text(stringResource(R.string.beacon_viewer_invalid_link))
                Button(onClick = {
                    viewerUrl.value = BeaconViewerUrlPolicy.validateLink(input.value, baseOrigin)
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
        !BeaconViewerUrlPolicy.allowsNavigation(request.url, origin)

    override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) = onLoadStarted()

    override fun onPageFinished(view: WebView, url: String?) = onLoadFinished()

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        if (request.isForMainFrame) onLoadFailure()
    }
}
