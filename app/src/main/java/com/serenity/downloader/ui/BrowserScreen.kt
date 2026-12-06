package com.serenity.downloader.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.serenity.downloader.util.FileCategory
import java.io.ByteArrayInputStream

data class InterceptedDownload(
    val url: String,
    val suggestedFileName: String?,
    val userAgent: String?,
    val referer: String?
)

private data class SniffedResource(
    val url: String,
    val fileName: String,
    val category: FileCategory
)

private object BrowserAdBlocker {
    private val blockedHosts = setOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "google-analytics.com",
        "googletagmanager.com",
        "adservice.google.com",
        "adnxs.com",
        "taboola.com",
        "outbrain.com",
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "adsterra.com",
        "criteo.com",
        "pubmatic.com",
        "rubiconproject.com",
        "amazon-adsystem.com",
        "scorecardresearch.com",
        "ads.yahoo.com",
        "ads.facebook.com",
        "an.facebook.com",
        "moatads.com",
        "quantserve.com"
    )

    private val sniffableExts = setOf(
        "mp4", "mkv", "webm", "m3u8", "mov", "avi",
        "mp3", "m4a", "flac", "wav", "aac", "ogg",
        "apk", "xapk", "zip", "rar", "7z", "tar", "gz", "iso",
        "pdf", "epub", "torrent"
    )

    fun isAdHost(url: String): Boolean {
        val host = runCatching { Uri.parse(url).host?.lowercase() }.getOrNull() ?: return false
        return blockedHosts.any { blocked ->
            host == blocked || host.endsWith(".$blocked")
        }
    }

    fun emptyResponse(): WebResourceResponse = WebResourceResponse(
        "text/plain",
        "utf-8",
        ByteArrayInputStream(ByteArray(0))
    )

    fun trySniff(url: String): SniffedResource? {
        val clean = url.substringBefore('?').substringBefore('#')
        val ext = clean.substringAfterLast('.', "").lowercase()
        if (ext !in sniffableExts) return null
        val name = clean.substringAfterLast('/', "media.$ext").ifBlank { "media.$ext" }
        return SniffedResource(
            url = url,
            fileName = name,
            category = FileCategory.fromFileName(name)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen(
    userAgent: String,
    onInterceptDownload: (InterceptedDownload) -> Unit,
    modifier: Modifier = Modifier
) {
    val homeUrl = "https://www.google.com"
    var urlInput by remember { mutableStateOf(homeUrl) }
    var progress by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(false) }
    var adBlockEnabled by remember { mutableStateOf(true) }
    var blockedCount by remember { mutableIntStateOf(0) }
    var showSniffedSheet by remember { mutableStateOf(false) }
    val sniffedItems = remember { mutableStateListOf<SniffedResource>() }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val focusManager = LocalFocusManager.current

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.stopLoading()
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    fun navigateTo(raw: String) {
        val trimmed = raw.trim()
        val target = when {
            trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true) -> trimmed
            trimmed.contains('.') && !trimmed.contains(' ') -> "https://$trimmed"
            else -> "https://www.google.com/search?q=${Uri.encode(trimmed)}"
        }
        urlInput = target
        webViewRef?.loadUrl(target)
        focusManager.clearFocus()
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Surface(tonalElevation = 2.dp) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { webViewRef?.goBack() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                        IconButton(onClick = { webViewRef?.goForward() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Forward")
                        }
                        OutlinedTextField(
                            value = urlInput,
                            onValueChange = { urlInput = it },
                            placeholder = { Text("Search or enter URL") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(onGo = { navigateTo(urlInput) }),
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { webViewRef?.reload() }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Reload")
                        }
                        IconButton(onClick = { navigateTo(homeUrl) }) {
                            Icon(Icons.Default.Home, contentDescription = "Home")
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        FilterChip(
                            selected = adBlockEnabled,
                            onClick = { adBlockEnabled = !adBlockEnabled },
                            leadingIcon = { Icon(Icons.Default.Shield, contentDescription = null) },
                            label = {
                                Text(
                                    if (adBlockEnabled) "AdBlock ON ($blockedCount blocked)" else "AdBlock OFF"
                                )
                            }
                        )
                        if (sniffedItems.isNotEmpty()) {
                            TextButton(onClick = { sniffedItems.clear() }) {
                                Text("Clear sniffed")
                            }
                        }
                    }

                    if (isLoading && progress < 100) {
                        LinearProgressIndicator(
                            progress = { progress / 100f },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.userAgentString = userAgent

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val reqUrl = request?.url?.toString() ?: return false
                                if (reqUrl.startsWith("magnet:", ignoreCase = true)) {
                                    onInterceptDownload(
                                        InterceptedDownload(
                                            url = reqUrl,
                                            suggestedFileName = null,
                                            userAgent = userAgent,
                                            referer = urlInput
                                        )
                                    )
                                    return true
                                }
                                if (adBlockEnabled && BrowserAdBlocker.isAdHost(reqUrl)) {
                                    view?.post { blockedCount++ }
                                    return true
                                }
                                val lower = reqUrl.lowercase()
                                if (!lower.startsWith("http://") &&
                                    !lower.startsWith("https://") &&
                                    !lower.startsWith("about:") &&
                                    !lower.startsWith("blob:") &&
                                    !lower.startsWith("data:")
                                ) {
                                    return true
                                }
                                return false
                            }

                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): WebResourceResponse? {
                                val reqUrl = request?.url?.toString() ?: return null
                                if (adBlockEnabled && BrowserAdBlocker.isAdHost(reqUrl)) {
                                    view?.post { blockedCount++ }
                                    return BrowserAdBlocker.emptyResponse()
                                }
                                val sniffed = BrowserAdBlocker.trySniff(reqUrl)
                                if (sniffed != null) {
                                    view?.post {
                                        if (sniffedItems.none { it.url == sniffed.url }) {
                                            sniffedItems.add(0, sniffed)
                                        }
                                    }
                                }
                                return null
                            }

                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                isLoading = true
                                if (!url.isNullOrBlank()) urlInput = url
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                isLoading = false
                                if (!url.isNullOrBlank()) urlInput = url
                            }
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                            }
                        }

                        setDownloadListener { downloadUrl, ua, contentDisposition, mimeType, _ ->
                            val guessedName = URLUtil.guessFileName(downloadUrl, contentDisposition, mimeType)
                            onInterceptDownload(
                                InterceptedDownload(
                                    url = downloadUrl,
                                    suggestedFileName = guessedName,
                                    userAgent = ua,
                                    referer = urlInput
                                )
                            )
                        }

                        loadUrl(homeUrl)
                        webViewRef = this
                    }
                },
                update = { view ->
                    if (view.settings.userAgentString != userAgent) {
                        view.settings.userAgentString = userAgent
                    }
                }
            )
        }

        if (sniffedItems.isNotEmpty()) {
            ExtendedFloatingActionButton(
                onClick = { showSniffedSheet = true },
                icon = { Icon(Icons.Default.Download, contentDescription = null) },
                text = { Text("Media (${sniffedItems.size})") },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
            )
        }
    }

    if (showSniffedSheet) {
        ModalBottomSheet(onDismissRequest = { showSniffedSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "Detected Media & Files (${sniffedItems.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(8.dp))
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(sniffedItems, key = { it.url }) { res ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = res.fileName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${res.category.label} • ${res.url}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TextButton(
                                onClick = {
                                    showSniffedSheet = false
                                    onInterceptDownload(
                                        InterceptedDownload(
                                            url = res.url,
                                            suggestedFileName = res.fileName,
                                            userAgent = userAgent,
                                            referer = urlInput
                                        )
                                    )
                                }
                            ) {
                                Text("Download")
                            }
                        }
                        HorizontalDivider()
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}
