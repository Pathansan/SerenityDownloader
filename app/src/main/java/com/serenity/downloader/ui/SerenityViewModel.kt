package com.serenity.downloader.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.serenity.downloader.data.DownloadItem
import com.serenity.downloader.data.DownloadStatus
import com.serenity.downloader.data.SerenityPreferences
import com.serenity.downloader.data.SerenitySettings
import com.serenity.downloader.data.UserAgentPreset
import com.serenity.downloader.engine.DownloadCoordinator
import com.serenity.downloader.engine.RemoteFileMetadata
import com.serenity.downloader.util.FileCategory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class DownloadFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    PAUSED("Paused"),
    COMPLETED("Completed"),
    FAILED("Failed")
}

data class PendingDownloadDraft(
    val url: String = "",
    val fileName: String = "",
    val userAgent: String = "",
    val referer: String = "",
    val cookies: String = ""
)

data class SerenityUiState(
    val downloads: List<DownloadItem> = emptyList(),
    val allDownloads: List<DownloadItem> = emptyList(),
    val totalCount: Int = 0,
    val activeCount: Int = 0,
    val completedBytesTotal: Long = 0L,
    val selectedFilter: DownloadFilter = DownloadFilter.ALL,
    val selectedCategory: FileCategory = FileCategory.ALL,
    val searchQuery: String = "",
    val pendingDraft: PendingDownloadDraft? = null,
    val clipboardUrl: String? = null,
    val settings: SerenitySettings = SerenitySettings()
)

class SerenityViewModel(
    private val coordinator: DownloadCoordinator,
    private val preferences: SerenityPreferences
) : ViewModel() {

    private val selectedFilter = MutableStateFlow(DownloadFilter.ALL)
    private val selectedCategory = MutableStateFlow(FileCategory.ALL)
    private val searchQuery = MutableStateFlow("")
    private val pendingDraft = MutableStateFlow<PendingDownloadDraft?>(null)
    private val clipboardUrl = MutableStateFlow<String?>(null)

    val uiState: StateFlow<SerenityUiState> = combine(
        coordinator.downloads,
        selectedFilter,
        selectedCategory,
        searchQuery,
        pendingDraft,
        clipboardUrl,
        preferences.settings
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val items = values[0] as List<DownloadItem>
        val filter = values[1] as DownloadFilter
        val category = values[2] as FileCategory
        val query = values[3] as String
        val draft = values[4] as PendingDownloadDraft?
        val clipUrl = values[5] as String?
        val settings = values[6] as SerenitySettings

        val byFilter = when (filter) {
            DownloadFilter.ALL -> items
            DownloadFilter.ACTIVE -> items.filter {
                it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED
            }
            DownloadFilter.PAUSED -> items.filter { it.status == DownloadStatus.PAUSED }
            DownloadFilter.COMPLETED -> items.filter { it.status == DownloadStatus.COMPLETED }
            DownloadFilter.FAILED -> items.filter {
                it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELLED
            }
        }

        val byCategory = if (category == FileCategory.ALL) {
            byFilter
        } else {
            byFilter.filter { FileCategory.fromFileName(it.fileName) == category }
        }

        val trimmedQuery = query.trim()
        val filtered = if (trimmedQuery.isEmpty()) {
            byCategory
        } else {
            byCategory.filter {
                it.fileName.contains(trimmedQuery, ignoreCase = true) ||
                    it.url.contains(trimmedQuery, ignoreCase = true)
            }
        }

        val activeCount = items.count {
            it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED
        }
        val completedBytes = items
            .filter { it.status == DownloadStatus.COMPLETED && it.totalBytes > 0L }
            .sumOf { it.totalBytes }

        SerenityUiState(
            downloads = filtered,
            allDownloads = items,
            totalCount = items.size,
            activeCount = activeCount,
            completedBytesTotal = completedBytes,
            selectedFilter = filter,
            selectedCategory = category,
            searchQuery = query,
            pendingDraft = draft,
            clipboardUrl = if (settings.clipboardDetection) clipUrl else null,
            settings = settings
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SerenityUiState()
    )

    fun setFilter(filter: DownloadFilter) {
        selectedFilter.value = filter
    }

    fun setCategory(category: FileCategory) {
        selectedCategory.value = category
    }

    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun openDraft(draft: PendingDownloadDraft) {
        pendingDraft.value = draft
    }

    fun clearDraft() {
        pendingDraft.value = null
    }

    fun setClipboardUrl(url: String?) {
        clipboardUrl.value = url
    }

    fun updateMaxConcurrent(value: Int) {
        preferences.setMaxConcurrentDownloads(value)
        coordinator.scheduleNextQueued()
    }

    fun updateWifiOnly(enabled: Boolean) {
        preferences.setWifiOnly(enabled)
        if (!enabled) coordinator.scheduleNextQueued()
    }

    fun updateDefaultThreads(value: Int) = preferences.setDefaultThreads(value)
    fun updateSpeedLimitKbps(kbps: Int) = preferences.setSpeedLimitKbps(kbps)
    fun updateMaxRetries(retries: Int) = preferences.setMaxRetries(retries)
    fun updateClipboardDetection(enabled: Boolean) = preferences.setClipboardDetection(enabled)
    fun updateAutoExport(enabled: Boolean) = preferences.setAutoExportToDownloads(enabled)
    fun updateUserAgentPreset(preset: UserAgentPreset) = preferences.setUserAgentPreset(preset)
    fun updateDefaultSaveFolder(uri: String?, label: String?) = preferences.setDefaultSaveFolder(uri, label)
    fun updateDynamicColors(enabled: Boolean) = preferences.setDynamicColors(enabled)
    fun updateCategorizeSubfolders(enabled: Boolean) = preferences.setCategorizeSubfolders(enabled)

    fun addBatchDownloads(urls: List<String>, threads: Int) {
        viewModelScope.launch {
            urls.forEach { url ->
                coordinator.enqueue(
                    url = url,
                    customFileName = null,
                    threadCount = threads
                )
            }
        }
    }

    suspend fun probeUrl(
        url: String,
        userAgent: String? = null,
        referer: String? = null,
        cookies: String? = null
    ): Result<RemoteFileMetadata> = coordinator.probeUrl(url, userAgent, referer, cookies)

    fun addDownload(
        url: String,
        fileName: String?,
        threads: Int,
        userAgent: String? = null,
        referer: String? = null,
        cookies: String? = null,
        targetFolderUri: String? = null,
        targetFolderLabel: String? = null,
        scheduledAt: Long? = null
    ) {
        viewModelScope.launch {
            coordinator.enqueue(
                url = url,
                customFileName = fileName,
                threadCount = threads,
                userAgent = userAgent,
                referer = referer,
                cookies = cookies,
                targetFolderUri = targetFolderUri,
                targetFolderLabel = targetFolderLabel,
                scheduledAt = scheduledAt
            )
        }
    }

    fun pause(id: Long) = coordinator.pauseDownload(id)
    fun resume(id: Long) = coordinator.resumeDownload(id)
    fun cancel(id: Long) = coordinator.cancelDownload(id)
    fun delete(id: Long) = coordinator.deleteDownload(id)
    fun pauseAll() = coordinator.pauseAll()
    fun resumeAll() = coordinator.resumeAll()
    fun clearCompleted() = coordinator.clearCompleted()

    class Factory(
        private val coordinator: DownloadCoordinator,
        private val preferences: SerenityPreferences
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SerenityViewModel(coordinator, preferences) as T
        }
    }
}
