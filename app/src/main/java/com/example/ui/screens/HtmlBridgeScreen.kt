package com.example.ui.screens

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.domain.RideShareFormatter
import com.example.domain.LeitorNexusExport
import com.example.ui.viewmodel.ReaderUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HtmlBridgeScreen(
    uiState: ReaderUiState,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    BackHandler {
        val wv = webViewRef
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            onBack()
        }
    }

    fun dispatchRidesToWebView(wv: WebView?) {
        val latest = uiState.latestRide
        if (latest != null) {
            val json = RideShareFormatter.toJson(latest)
            val js = """
                window.dispatchEvent(new CustomEvent('giroleitor:ride', { detail: $json }));
                window.dispatchEvent(new CustomEvent('giropronexus:ride', { detail: $json }));
            """.trimIndent()
            wv?.evaluateJavascript(js, null)
        }
        val accepted = uiState.acceptedRides
        val acceptedJson = RideShareFormatter.toJsonArray(accepted)
        val acceptedJs = """
            window.dispatchEvent(new CustomEvent('giroleitor:accepted_rides', { detail: $acceptedJson }));
            window.dispatchEvent(new CustomEvent('giropronexus:accepted_rides', { detail: $acceptedJson }));
        """.trimIndent()
        wv?.evaluateJavascript(acceptedJs, null)

        val bundleJson = LeitorNexusExport.toNexusBundleJson(
            rides = uiState.recentRides,
            expenses = uiState.recentExpenses,
            targets = uiState.targets,
            period = RideShareFormatter.ExportPeriod.ALL
        )
        val bundleJs = """
            window.dispatchEvent(new CustomEvent('giroleitor:bundle', { detail: $bundleJson }));
            window.dispatchEvent(new CustomEvent('giropronexus:bundle', { detail: $bundleJson }));
        """.trimIndent()
        wv?.evaluateJavascript(bundleJs, null)
    }

    LaunchedEffect(uiState.latestRide?.timestampMillis, uiState.acceptedRides.size, uiState.recentExpenses.size) {
        dispatchRidesToWebView(webViewRef)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "App HTML Conectado",
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("html_bridge_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Voltar"
                        )
                    }
                },
                actions = {
                    if (uiState.latestRide != null || uiState.acceptedRides.isNotEmpty()) {
                        FilledTonalButton(
                            onClick = { dispatchRidesToWebView(webViewRef) },
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .testTag("send_ride_to_html_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                if (uiState.acceptedRides.isNotEmpty()) {
                                    "Enviar Aceitas (${uiState.acceptedRides.size})"
                                } else {
                                    "Enviar Corrida"
                                }
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        val urlOrUri = uiState.targets.htmlAppUrl.trim()
        if (urlOrUri.isBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Configure o link ou arquivo .html na aba Ajustes.",
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        } else {
            val bridge = remember(uiState.latestRide, uiState.recentRides, uiState.acceptedRides, uiState.recentExpenses, uiState.targets) {
                GiroLeitorJsBridge(
                    latestRide = uiState.latestRide,
                    recentRides = uiState.recentRides,
                    acceptedRides = uiState.acceptedRides,
                    recentExpenses = uiState.recentExpenses,
                    targets = uiState.targets
                )
            }

            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                factory = { ctx ->
                    createConfiguredWebView(ctx, urlOrUri, bridge) {
                        dispatchRidesToWebView(it)
                    }.also { webViewRef = it }
                },
                update = { wv ->
                    webViewRef = wv
                }
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createConfiguredWebView(
    context: android.content.Context,
    urlOrUri: String,
    bridge: GiroLeitorJsBridge,
    onPageLoaded: (WebView) -> Unit
): WebView {
    return WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowContentAccess = true
        settings.allowFileAccess = false

        addJavascriptInterface(bridge, "GiroLeitor")
        addJavascriptInterface(bridge, "GiroProNexus")
        webChromeClient = WebChromeClient()
        webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (view != null) {
                    onPageLoaded(view)
                }
            }
        }

        if (urlOrUri.startsWith("content://")) {
            val html = try {
                context.contentResolver.openInputStream(Uri.parse(urlOrUri))?.bufferedReader()?.use {
                    it.readText()
                }
            } catch (_: Exception) {
                null
            }
            if (!html.isNullOrBlank()) {
                loadDataWithBaseURL("https://giroleitor.local/", html, "text/html", "UTF-8", null)
            } else {
                loadData("<html><body><p>Não foi possível abrir o arquivo HTML.</p></body></html>", "text/html", "UTF-8")
            }
        } else {
            val safeUrl = if (urlOrUri.startsWith("http://") || urlOrUri.startsWith("https://")) {
                urlOrUri
            } else {
                "https://$urlOrUri"
            }
            loadUrl(safeUrl)
        }
    }
}

private class GiroLeitorJsBridge(
    private val latestRide: com.example.domain.ParsedRide?,
    private val recentRides: List<com.example.domain.ParsedRide>,
    private val acceptedRides: List<com.example.domain.ParsedRide>,
    private val recentExpenses: List<com.example.domain.ExpenseEntry>,
    private val targets: com.example.domain.DriverTargets
) {
    @JavascriptInterface
    fun getLatestRideJson(): String {
        val ride = latestRide ?: return "null"
        return RideShareFormatter.toJson(ride)
    }

    @JavascriptInterface
    fun getHistoryJson(): String {
        return RideShareFormatter.toJsonArray(recentRides)
    }

    @JavascriptInterface
    fun getAcceptedRidesJson(): String {
        return RideShareFormatter.toJsonArray(acceptedRides)
    }

    @JavascriptInterface
    fun getFinancialBundleJson(daysBack: Int): String {
        val period = when (daysBack) {
            1 -> RideShareFormatter.ExportPeriod.TODAY
            7 -> RideShareFormatter.ExportPeriod.WEEK
            30 -> RideShareFormatter.ExportPeriod.MONTH
            else -> RideShareFormatter.ExportPeriod.ALL
        }
        return RideShareFormatter.toFinancialExportJson(
            rides = recentRides,
            expenses = recentExpenses,
            targets = targets,
            period = period
        )
    }
}
