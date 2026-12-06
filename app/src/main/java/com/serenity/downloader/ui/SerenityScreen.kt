package com.serenity.downloader.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.serenity.downloader.data.DownloadItem
import com.serenity.downloader.data.DownloadStatus
import com.serenity.downloader.data.SerenitySettings
import com.serenity.downloader.data.UserAgentPreset
import com.serenity.downloader.engine.RemoteFileMetadata
import com.serenity.downloader.util.ChecksumAlgorithm
import com.serenity.downloader.util.ChecksumHelper
import com.serenity.downloader.util.DownloadFileHelper
import com.serenity.downloader.util.FileCategory
import com.serenity.downloader.util.Formatters
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

private enum class SerenityTab(val label: String) {
    DOWNLOADS("Downloads"),
    BROWSER("Browser"),
    SETTINGS("Settings")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SerenityScreen(viewModel: SerenityViewModel) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    var currentTab by remember { mutableStateOf(SerenityTab.DOWNLOADS) }
    var showSearch by remember { mutableStateOf(false) }
    var showOverflow by remember { mutableStateOf(false) }
    var showBatchDialog by remember { mutableStateOf(false) }
    var selectedDetailsItem by remember { mutableStateOf<DownloadItem?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = when (currentTab) {
                                SerenityTab.DOWNLOADS -> "Serenity Downloader"
                                SerenityTab.BROWSER -> "In-App Browser"
                                SerenityTab.SETTINGS -> "Settings"
                            },
                            fontWeight = FontWeight.SemiBold
                        )
                        if (currentTab == SerenityTab.DOWNLOADS) {
                            Text(
                                text = "${state.totalCount} files • ${Formatters.formatBytes(state.completedBytesTotal)} saved",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    if (currentTab == SerenityTab.DOWNLOADS) {
                        IconButton(onClick = {
                            showSearch = !showSearch
                            if (!showSearch) viewModel.setSearchQuery("")
                        }) {
                            Icon(
                                imageVector = if (showSearch) Icons.Default.Close else Icons.Default.Search,
                                contentDescription = "Search downloads"
                            )
                        }
                        Box {
                            IconButton(onClick = { showOverflow = true }) {
                                Icon(Icons.Default.MoreVert, contentDescription = "More options")
                            }
                            DropdownMenu(
                                expanded = showOverflow,
                                onDismissRequest = { showOverflow = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Batch import URLs") },
                                    onClick = {
                                        showOverflow = false
                                        showBatchDialog = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Pause all") },
                                    onClick = {
                                        viewModel.pauseAll()
                                        showOverflow = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Resume all") },
                                    onClick = {
                                        viewModel.resumeAll()
                                        showOverflow = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Clear completed") },
                                    onClick = {
                                        viewModel.clearCompleted()
                                        showOverflow = false
                                    }
                                )
                            }
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            if (currentTab == SerenityTab.DOWNLOADS) {
                FloatingActionButton(
                    onClick = { viewModel.openDraft(PendingDownloadDraft()) }
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add download")
                }
            }
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = currentTab == SerenityTab.DOWNLOADS,
                    onClick = { currentTab = SerenityTab.DOWNLOADS },
                    icon = {
                        BadgedBox(
                            badge = {
                                if (state.activeCount > 0) {
                                    Badge { Text("${state.activeCount}") }
                                }
                            }
                        ) {
                            Icon(Icons.Default.Download, contentDescription = "Downloads")
                        }
                    },
                    label = { Text(SerenityTab.DOWNLOADS.label) }
                )
                NavigationBarItem(
                    selected = currentTab == SerenityTab.BROWSER,
                    onClick = { currentTab = SerenityTab.BROWSER },
                    icon = { Icon(Icons.Default.Language, contentDescription = "Browser") },
                    label = { Text(SerenityTab.BROWSER.label) }
                )
                NavigationBarItem(
                    selected = currentTab == SerenityTab.SETTINGS,
                    onClick = { currentTab = SerenityTab.SETTINGS },
                    icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                    label = { Text(SerenityTab.SETTINGS.label) }
                )
            }
        }
    ) { innerPadding ->
        when (currentTab) {
            SerenityTab.DOWNLOADS -> {
                DownloadsTabContent(
                    state = state,
                    showSearch = showSearch,
                    onSearchChange = viewModel::setSearchQuery,
                    onFilterChange = viewModel::setFilter,
                    onCategoryChange = viewModel::setCategory,
                    onDownloadClipboard = { url ->
                        viewModel.openDraft(PendingDownloadDraft(url = url))
                        viewModel.setClipboardUrl(null)
                    },
                    onDismissClipboard = { viewModel.setClipboardUrl(null) },
                    onPause = viewModel::pause,
                    onResume = viewModel::resume,
                    onCancel = viewModel::cancel,
                    onDelete = viewModel::delete,
                    onOpen = { item ->
                        if (!DownloadFileHelper.openDownloadedFile(context, item)) {
                            Toast.makeText(
                                context,
                                "No app found to open ${item.fileName}",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    onCopyLink = { item -> copyToClipboard(context, item.url) },
                    onSelectDetails = { item -> selectedDetailsItem = item },
                    modifier = Modifier.padding(innerPadding)
                )
            }

            SerenityTab.BROWSER -> {
                BrowserScreen(
                    userAgent = state.settings.userAgentPreset.value,
                    onInterceptDownload = { intercepted ->
                        viewModel.openDraft(
                            PendingDownloadDraft(
                                url = intercepted.url,
                                fileName = intercepted.suggestedFileName.orEmpty(),
                                userAgent = intercepted.userAgent.orEmpty(),
                                referer = intercepted.referer.orEmpty(),
                                cookies = intercepted.cookies.orEmpty()
                            )
                        )
                    },
                    modifier = Modifier.padding(innerPadding)
                )
            }

            SerenityTab.SETTINGS -> {
                SettingsTabContent(
                    settings = state.settings,
                    onWifiOnlyChange = viewModel::updateWifiOnly,
                    onMaxConcurrentChange = viewModel::updateMaxConcurrent,
                    onDefaultThreadsChange = viewModel::updateDefaultThreads,
                    onSpeedLimitChange = viewModel::updateSpeedLimitKbps,
                    onMaxRetriesChange = viewModel::updateMaxRetries,
                    onClipboardDetectionChange = viewModel::updateClipboardDetection,
                    onAutoExportChange = viewModel::updateAutoExport,
                    onUserAgentPresetChange = viewModel::updateUserAgentPreset,
                    onDefaultSaveFolderChange = viewModel::updateDefaultSaveFolder,
                    onDynamicColorsChange = viewModel::updateDynamicColors,
                    onCategorizeSubfoldersChange = viewModel::updateCategorizeSubfolders,
                    modifier = Modifier.padding(innerPadding)
                )
            }
        }
    }

    if (showBatchDialog) {
        BatchImportDialog(
            defaultThreads = state.settings.defaultThreads,
            onDismiss = { showBatchDialog = false },
            onConfirm = { urls, threads ->
                viewModel.addBatchDownloads(urls, threads)
                showBatchDialog = false
                currentTab = SerenityTab.DOWNLOADS
            }
        )
    }

    state.pendingDraft?.let { draft ->
        AddDownloadDialog(
            draft = draft,
            existingDownloads = state.allDownloads,
            defaultThreads = state.settings.defaultThreads,
            defaultFolderUri = state.settings.defaultSaveFolderUri,
            defaultFolderLabel = state.settings.defaultSaveFolderLabel,
            onProbeUrl = { url, ua, ref -> viewModel.probeUrl(url, ua, ref, draft.cookies.ifBlank { null }) },
            onDismiss = viewModel::clearDraft,
            onConfirm = { url, fileName, threads, ua, referer, folderUri, folderLabel, scheduledAt ->
                viewModel.addDownload(
                    url = url,
                    fileName = fileName,
                    threads = threads,
                    userAgent = ua,
                    referer = referer,
                    cookies = draft.cookies.ifBlank { null },
                    targetFolderUri = folderUri,
                    targetFolderLabel = folderLabel,
                    scheduledAt = scheduledAt
                )
                viewModel.clearDraft()
                currentTab = SerenityTab.DOWNLOADS
            }
        )
    }

    selectedDetailsItem?.let { item ->
        DownloadDetailsDialog(
            item = item,
            onDismiss = { selectedDetailsItem = null },
            onOpen = {
                selectedDetailsItem = null
                if (!DownloadFileHelper.openDownloadedFile(context, item)) {
                    Toast.makeText(context, "No app found to open ${item.fileName}", Toast.LENGTH_SHORT).show()
                }
            },
            onCopyLink = {
                copyToClipboard(context, item.url)
            },
            onRestart = {
                selectedDetailsItem = null
                viewModel.resume(item.id)
            }
        )
    }
}

@Composable
private fun DownloadsTabContent(
    state: SerenityUiState,
    showSearch: Boolean,
    onSearchChange: (String) -> Unit,
    onFilterChange: (DownloadFilter) -> Unit,
    onCategoryChange: (FileCategory) -> Unit,
    onDownloadClipboard: (String) -> Unit,
    onDismissClipboard: () -> Unit,
    onPause: (Long) -> Unit,
    onResume: (Long) -> Unit,
    onCancel: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onOpen: (DownloadItem) -> Unit,
    onCopyLink: (DownloadItem) -> Unit,
    onSelectDetails: (DownloadItem) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        if (showSearch) {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search by filename or URL...") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }

        val clipUrl = state.clipboardUrl
        if (!clipUrl.isNullOrBlank()) {
            ClipboardBanner(
                url = clipUrl,
                onDownload = { onDownloadClipboard(clipUrl) },
                onDismiss = onDismissClipboard
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DownloadFilter.entries.forEach { filter ->
                FilterChip(
                    selected = state.selectedFilter == filter,
                    onClick = { onFilterChange(filter) },
                    label = { Text(filter.label) }
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FileCategory.entries.forEach { category ->
                FilterChip(
                    selected = state.selectedCategory == category,
                    onClick = { onCategoryChange(category) },
                    label = { Text(category.label) }
                )
            }
        }

        if (state.downloads.isEmpty()) {
            EmptyState(modifier = Modifier.fillMaxSize())
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(state.downloads, key = { it.id }) { item ->
                    DownloadCard(
                        item = item,
                        onClick = { onSelectDetails(item) },
                        onPause = { onPause(item.id) },
                        onResume = { onResume(item.id) },
                        onCancel = { onCancel(item.id) },
                        onDelete = { onDelete(item.id) },
                        onOpen = { onOpen(item) },
                        onCopyLink = { onCopyLink(item) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ClipboardBanner(
    url: String,
    onDownload: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = MaterialTheme.shapes.medium
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.ContentPaste,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp)
            ) {
                Text(
                    text = "URL detected on clipboard",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = url,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            TextButton(onClick = onDownload) {
                Text("Download")
            }
            IconButton(onClick = onDismiss) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Dismiss",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}

@Composable
private fun EmptyState(modifier: Modifier = Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Default.Download,
                contentDescription = null,
                modifier = Modifier.size(56.dp),
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "No downloads found",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Tap + to add a URL or use the Browser tab",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DownloadCard(
    item: DownloadItem,
    onClick: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onOpen: () -> Unit,
    onCopyLink: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = item.fileName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                SuggestionChip(
                    onClick = onClick,
                    label = { Text(if (item.isTorrent) "Torrent" else "${item.threadCount}x") }
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            val progress = if (item.totalBytes > 0L) {
                (item.downloadedBytes.toFloat() / item.totalBytes.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }

            if (item.status == DownloadStatus.DOWNLOADING && item.totalBytes <= 0L) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(
                    progress = { if (item.status == DownloadStatus.COMPLETED) 1f else progress },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            val sizeText = if (item.totalBytes > 0L) {
                "${Formatters.formatBytes(item.downloadedBytes)} / ${Formatters.formatBytes(item.totalBytes)}"
            } else {
                Formatters.formatBytes(item.downloadedBytes)
            }

            val statusLine = when (item.status) {
                DownloadStatus.DOWNLOADING -> {
                    val eta = Formatters.formatEta(item.totalBytes, item.downloadedBytes, item.speedBytesPerSec)
                    if (item.isTorrent) {
                        "$sizeText • ${Formatters.formatSpeed(item.speedBytesPerSec)} • S:${item.seeds} P:${item.peers}"
                    } else {
                        "$sizeText • ${Formatters.formatSpeed(item.speedBytesPerSec)} • ETA $eta"
                    }
                }
                DownloadStatus.PAUSED -> "$sizeText • Paused"
                DownloadStatus.QUEUED -> {
                    val scheduled = item.scheduledAt
                    if (scheduled != null && scheduled > System.currentTimeMillis()) {
                        val timeStr = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(scheduled))
                        "Scheduled for $timeStr"
                    } else {
                        "Queued..."
                    }
                }
                DownloadStatus.COMPLETED -> "${Formatters.formatBytes(item.totalBytes)} • Completed"
                DownloadStatus.FAILED -> item.errorMessage ?: "Failed"
                DownloadStatus.CANCELLED -> "Cancelled"
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = statusLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (item.status == DownloadStatus.FAILED) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Row {
                    IconButton(onClick = onCopyLink) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy link")
                    }
                    when (item.status) {
                        DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> {
                            IconButton(onClick = onPause) {
                                Icon(Icons.Default.Pause, contentDescription = "Pause")
                            }
                            IconButton(onClick = onCancel) {
                                Icon(Icons.Default.Close, contentDescription = "Cancel")
                            }
                        }
                        DownloadStatus.PAUSED -> {
                            IconButton(onClick = onResume) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Resume")
                            }
                            IconButton(onClick = onDelete) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete")
                            }
                        }
                        DownloadStatus.FAILED, DownloadStatus.CANCELLED -> {
                            IconButton(onClick = onResume) {
                                Icon(Icons.Default.Refresh, contentDescription = "Retry")
                            }
                            IconButton(onClick = onDelete) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete")
                            }
                        }
                        DownloadStatus.COMPLETED -> {
                            IconButton(onClick = onOpen) {
                                Icon(Icons.Default.OpenInNew, contentDescription = "Open file")
                            }
                            IconButton(onClick = onDelete) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete")
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddDownloadDialog(
    draft: PendingDownloadDraft,
    existingDownloads: List<DownloadItem>,
    defaultThreads: Int,
    defaultFolderUri: String?,
    defaultFolderLabel: String?,
    onProbeUrl: suspend (url: String, userAgent: String?, referer: String?) -> Result<RemoteFileMetadata>,
    onDismiss: () -> Unit,
    onConfirm: (
        url: String,
        fileName: String?,
        threads: Int,
        userAgent: String?,
        referer: String?,
        targetFolderUri: String?,
        targetFolderLabel: String?,
        scheduledAt: Long?
    ) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by remember(draft) { mutableStateOf(draft.url) }
    var fileName by remember(draft) { mutableStateOf(draft.fileName) }
    var threads by remember { mutableFloatStateOf(defaultThreads.toFloat()) }
    var showAdvanced by remember { mutableStateOf(false) }
    var userAgent by remember(draft) { mutableStateOf(draft.userAgent) }
    var referer by remember(draft) { mutableStateOf(draft.referer) }
    var chosenFolderUri by remember { mutableStateOf(defaultFolderUri) }
    var chosenFolderLabel by remember { mutableStateOf(defaultFolderLabel) }

    var isProbing by remember { mutableStateOf(false) }
    var probedInfo by remember { mutableStateOf<RemoteFileMetadata?>(null) }
    var probeError by remember { mutableStateOf<String?>(null) }

    val scheduleOptions = listOf(
        0 to "Now",
        15 to "+15m",
        60 to "+1h",
        180 to "+3h",
        360 to "+6h"
    )
    var scheduleMinutes by remember { mutableIntStateOf(0) }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            chosenFolderUri = uri.toString()
            chosenFolderLabel = DownloadFileHelper.formatTreeLabel(uri)
        }
    }

    val torrentFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            url = uri.toString()
            if (fileName.isBlank()) {
                fileName = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "torrent_file" } ?: "torrent_file"
            }
        }
    }

    val trimmedUrl = url.trim()
    val isMagnetOrContent = trimmedUrl.startsWith("magnet:", ignoreCase = true) ||
        trimmedUrl.startsWith("content://", ignoreCase = true)
    val isHttp = trimmedUrl.startsWith("http://", ignoreCase = true) ||
        trimmedUrl.startsWith("https://", ignoreCase = true)
    val isValidUrl = isHttp || isMagnetOrContent

    val duplicateMatch = remember(trimmedUrl, existingDownloads) {
        if (trimmedUrl.isBlank()) null
        else existingDownloads.firstOrNull { it.url.equals(trimmedUrl, ignoreCase = true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Download") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = url,
                    onValueChange = {
                        url = it
                        probedInfo = null
                        probeError = null
                    },
                    label = { Text("URL or Magnet link") },
                    placeholder = { Text("https://... or magnet:?xt=urn:btih:...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (duplicateMatch != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Duplicate URL: \"${duplicateMatch.fileName}\" (${duplicateMatch.status.name.lowercase()})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        enabled = isHttp && !isProbing,
                        onClick = {
                            isProbing = true
                            probeError = null
                            scope.launch {
                                val res = onProbeUrl(
                                    trimmedUrl,
                                    userAgent.trim().ifBlank { null },
                                    referer.trim().ifBlank { null }
                                )
                                isProbing = false
                                res.onSuccess { meta ->
                                    probedInfo = meta
                                    if (fileName.isBlank()) {
                                        fileName = meta.suggestedFileName
                                    }
                                }.onFailure { err ->
                                    probeError = err.localizedMessage ?: "Probe failed"
                                }
                            }
                        }
                    ) {
                        Text(if (isProbing) "Checking..." else "Check file info")
                    }
                    TextButton(
                        onClick = {
                            torrentFileLauncher.launch(arrayOf("application/x-bittorrent", "*/*"))
                        }
                    ) {
                        Text("Pick .torrent")
                    }
                }
                probedInfo?.let { meta ->
                    Text(
                        text = "${Formatters.formatBytes(meta.contentLength)} • ${if (meta.supportsRange) "Resumable" else "Single-stream"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (probeError != null) {
                    Text(
                        text = probeError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text("File name (optional)") },
                    placeholder = { Text("Auto-detected from URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { folderPickerLauncher.launch(null) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Save to",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = chosenFolderLabel ?: "Downloads/Serenity (Default)",
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.FolderOpen,
                            contentDescription = "Choose folder",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Column {
                    Text(
                        text = "Schedule start",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        scheduleOptions.forEach { (mins, label) ->
                            FilterChip(
                                selected = scheduleMinutes == mins,
                                onClick = { scheduleMinutes = mins },
                                label = { Text(label) }
                            )
                        }
                    }
                }

                Column {
                    Text(
                        text = "Threads: ${threads.roundToInt()}",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Slider(
                        value = threads,
                        onValueChange = { threads = it },
                        valueRange = 1f..16f,
                        steps = 14
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showAdvanced = !showAdvanced },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Advanced headers",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Icon(
                        imageVector = if (showAdvanced) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                if (showAdvanced) {
                    OutlinedTextField(
                        value = userAgent,
                        onValueChange = { userAgent = it },
                        label = { Text("User-Agent (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = referer,
                        onValueChange = { referer = it },
                        label = { Text("Referer (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = isValidUrl,
                onClick = {
                    val scheduledAt = if (scheduleMinutes > 0) {
                        System.currentTimeMillis() + scheduleMinutes * 60_000L
                    } else {
                        null
                    }
                    onConfirm(
                        trimmedUrl,
                        fileName.trim().ifBlank { null },
                        threads.roundToInt(),
                        userAgent.trim().ifBlank { null },
                        referer.trim().ifBlank { null },
                        chosenFolderUri,
                        chosenFolderLabel,
                        scheduledAt
                    )
                }
            ) {
                Text(if (scheduleMinutes > 0) "Schedule" else "Download")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DownloadDetailsDialog(
    item: DownloadItem,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onCopyLink: () -> Unit,
    onRestart: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val createdStr = remember(item.createdAt) {
        DateFormat.getDateTimeInstance().format(Date(item.createdAt))
    }

    var selectedAlgo by remember { mutableStateOf(ChecksumAlgorithm.SHA256) }
    var expectedHash by remember { mutableStateOf("") }
    var computedHash by remember { mutableStateOf<String?>(null) }
    var isHashing by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = item.fileName,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DetailRow("Status", item.status.name)
                DetailRow(
                    "Size",
                    if (item.totalBytes > 0L) {
                        "${Formatters.formatBytes(item.downloadedBytes)} / ${Formatters.formatBytes(item.totalBytes)}"
                    } else {
                        Formatters.formatBytes(item.downloadedBytes)
                    }
                )
                DetailRow("Threads", "${item.threadCount} (Range: ${if (item.supportsRange) "Yes" else "No"})")
                DetailRow("Created", createdStr)
                DetailRow("Save Folder", item.targetFolderLabel ?: "Downloads/Serenity")
                DetailRow("URL", item.url)
                DetailRow("Saved Path", item.destinationPath)
                if (!item.errorMessage.isNullOrBlank()) {
                    DetailRow("Error", item.errorMessage)
                }

                if (item.status == DownloadStatus.COMPLETED) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text(
                        text = "Verify Checksum",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChecksumAlgorithm.entries.forEach { algo ->
                            FilterChip(
                                selected = selectedAlgo == algo,
                                onClick = {
                                    selectedAlgo = algo
                                    computedHash = null
                                },
                                label = { Text(algo.label) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = expectedHash,
                        onValueChange = { expectedHash = it },
                        label = { Text("Expected ${selectedAlgo.label} (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(
                        enabled = !isHashing,
                        onClick = {
                            isHashing = true
                            scope.launch {
                                computedHash = ChecksumHelper.computeHash(context, item, selectedAlgo)
                                isHashing = false
                            }
                        }
                    ) {
                        Text(if (isHashing) "Computing..." else "Compute & Verify")
                    }
                    computedHash?.let { actual ->
                        val expectedClean = expectedHash.trim()
                        val matchStatus = when {
                            expectedClean.isEmpty() -> "Computed (${selectedAlgo.label}):"
                            actual.equals(expectedClean, ignoreCase = true) -> "Checksum MATCHED"
                            else -> "Checksum MISMATCH"
                        }
                        Text(
                            text = "$matchStatus\n$actual",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (expectedClean.isNotEmpty() && !actual.equals(expectedClean, ignoreCase = true)) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            }
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (item.status == DownloadStatus.COMPLETED) {
                TextButton(onClick = onOpen) { Text("Open") }
            } else {
                TextButton(onClick = onRestart) { Text("Resume / Retry") }
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onCopyLink) { Text("Copy URL") }
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        }
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsTabContent(
    settings: SerenitySettings,
    onWifiOnlyChange: (Boolean) -> Unit,
    onMaxConcurrentChange: (Int) -> Unit,
    onDefaultThreadsChange: (Int) -> Unit,
    onSpeedLimitChange: (Int) -> Unit,
    onMaxRetriesChange: (Int) -> Unit,
    onClipboardDetectionChange: (Boolean) -> Unit,
    onAutoExportChange: (Boolean) -> Unit,
    onUserAgentPresetChange: (UserAgentPreset) -> Unit,
    onDefaultSaveFolderChange: (uri: String?, label: String?) -> Unit,
    onDynamicColorsChange: (Boolean) -> Unit,
    onCategorizeSubfoldersChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            onDefaultSaveFolderChange(uri.toString(), DownloadFileHelper.formatTreeLabel(uri))
        }
    }

    val speedOptions = listOf(
        0 to "Unlimited",
        512 to "512 KB/s",
        1024 to "1 MB/s",
        2048 to "2 MB/s",
        5120 to "5 MB/s",
        10240 to "10 MB/s"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Network & Queue",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )

        SettingSwitchRow(
            title = "Wi-Fi only",
            subtitle = "Only start queued downloads on unmetered Wi-Fi",
            checked = settings.wifiOnly,
            onCheckedChange = onWifiOnlyChange
        )

        Column {
            Text(
                text = "Max concurrent downloads: ${settings.maxConcurrentDownloads}",
                style = MaterialTheme.typography.bodyLarge
            )
            Slider(
                value = settings.maxConcurrentDownloads.toFloat(),
                onValueChange = { onMaxConcurrentChange(it.roundToInt()) },
                valueRange = 1f..5f,
                steps = 3
            )
        }

        Column {
            Text(
                text = "Default threads per download: ${settings.defaultThreads}",
                style = MaterialTheme.typography.bodyLarge
            )
            Slider(
                value = settings.defaultThreads.toFloat(),
                onValueChange = { onDefaultThreadsChange(it.roundToInt()) },
                valueRange = 1f..16f,
                steps = 14
            )
        }

        Column {
            Text(
                text = "Global speed limit",
                style = MaterialTheme.typography.bodyLarge
            )
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                speedOptions.forEach { (kbps, label) ->
                    FilterChip(
                        selected = settings.speedLimitKbps == kbps,
                        onClick = { onSpeedLimitChange(kbps) },
                        label = { Text(label) }
                    )
                }
            }
        }

        Column {
            Text(
                text = "Auto-retry failed chunks: ${settings.maxRetries}x",
                style = MaterialTheme.typography.bodyLarge
            )
            Slider(
                value = settings.maxRetries.toFloat(),
                onValueChange = { onMaxRetriesChange(it.roundToInt()) },
                valueRange = 0f..5f,
                steps = 4
            )
        }

        HorizontalDivider()

        Text(
            text = "Behavior & Browser",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )

        SettingSwitchRow(
            title = "Clipboard URL detection",
            subtitle = "Show a quick Download banner when copying links",
            checked = settings.clipboardDetection,
            onCheckedChange = onClipboardDetectionChange
        )

        SettingSwitchRow(
            title = "Export to Downloads/Serenity",
            subtitle = "Save completed files to the public Downloads folder",
            checked = settings.autoExportToDownloads,
            onCheckedChange = onAutoExportChange
        )

        SettingSwitchRow(
            title = "Categorize into subfolders",
            subtitle = "Group saved files into Videos, Music, Documents, APKs, Archives",
            checked = settings.categorizeSubfolders,
            onCheckedChange = onCategorizeSubfoldersChange
        )

        SettingSwitchRow(
            title = "Dynamic Material You colors",
            subtitle = "Adapt app theme to your device wallpaper (Android 12+)",
            checked = settings.dynamicColors,
            onCheckedChange = onDynamicColorsChange
        )

        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Default save folder", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = settings.defaultSaveFolderLabel ?: "Downloads/Serenity (Default)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row {
                    if (settings.defaultSaveFolderUri != null) {
                        TextButton(onClick = { onDefaultSaveFolderChange(null, null) }) {
                            Text("Reset")
                        }
                    }
                    TextButton(onClick = { folderPickerLauncher.launch(null) }) {
                        Text("Choose")
                    }
                }
            }
        }

        Column {
            Text(
                text = "Default User-Agent",
                style = MaterialTheme.typography.bodyLarge
            )
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                UserAgentPreset.entries.forEach { preset ->
                    FilterChip(
                        selected = settings.userAgentPreset == preset,
                        onClick = { onUserAgentPresetChange(preset) },
                        label = { Text(preset.label) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun BatchImportDialog(
    defaultThreads: Int,
    onDismiss: () -> Unit,
    onConfirm: (urls: List<String>, threads: Int) -> Unit
) {
    var rawText by remember { mutableStateOf("") }
    var threads by remember { mutableFloatStateOf(defaultThreads.toFloat()) }

    val parsedUrls = remember(rawText) {
        rawText.lines()
            .map { it.trim() }
            .filter {
                it.startsWith("http://", true) ||
                    it.startsWith("https://", true) ||
                    it.startsWith("magnet:", true)
            }
            .distinct()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Batch Import URLs") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = rawText,
                    onValueChange = { rawText = it },
                    label = { Text("Paste URLs (one per line)") },
                    placeholder = { Text("https://example.com/file1.zip\nhttps://example.com/file2.zip") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "${parsedUrls.size} valid URL(s) detected",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Column {
                    Text(
                        text = "Threads per download: ${threads.roundToInt()}",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Slider(
                        value = threads,
                        onValueChange = { threads = it },
                        valueRange = 1f..16f,
                        steps = 14
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = parsedUrls.isNotEmpty(),
                onClick = { onConfirm(parsedUrls, threads.roundToInt()) }
            ) {
                Text("Queue (${parsedUrls.size})")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

private fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("Download URL", text))
    Toast.makeText(context, "Link copied", Toast.LENGTH_SHORT).show()
}
