package com.serenity.downloader.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.serenity.downloader.data.DownloadItem
import com.serenity.downloader.data.DownloadStatus
import com.serenity.downloader.engine.DownloadCoordinator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class DownloadFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    COMPLETED("Completed")
}

data class SerenityUiState(
    val downloads: List<DownloadItem> = emptyList(),
    val selectedFilter: DownloadFilter = DownloadFilter.ALL,
    val prefillUrl: String? = null
)

class SerenityViewModel(
    private val coordinator: DownloadCoordinator
) : ViewModel() {

    private val selectedFilter = MutableStateFlow(DownloadFilter.ALL)
    private val prefillUrl = MutableStateFlow<String?>(null)

    val uiState: StateFlow<SerenityUiState> = combine(
        coordinator.downloads,
        selectedFilter,
        prefillUrl
    ) { items, filter, sharedUrl ->
        val filtered = when (filter) {
            DownloadFilter.ALL -> items
            DownloadFilter.ACTIVE -> items.filter {
                it.status == DownloadStatus.DOWNLOADING ||
                    it.status == DownloadStatus.QUEUED ||
                    it.status == DownloadStatus.PAUSED
            }
            DownloadFilter.COMPLETED -> items.filter { it.status == DownloadStatus.COMPLETED }
        }
        SerenityUiState(
            downloads = filtered,
            selectedFilter = filter,
            prefillUrl = sharedUrl
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SerenityUiState()
    )

    fun setFilter(filter: DownloadFilter) {
        selectedFilter.value = filter
    }

    fun setPrefillUrl(url: String?) {
        prefillUrl.value = url
    }

    fun addDownload(url: String, fileName: String?, threads: Int) {
        viewModelScope.launch {
            coordinator.enqueue(url, fileName, threads)
        }
    }

    fun pause(id: Long) = coordinator.pauseDownload(id)
    fun resume(id: Long) = coordinator.resumeDownload(id)
    fun cancel(id: Long) = coordinator.cancelDownload(id)
    fun delete(id: Long) = coordinator.deleteDownload(id)

    class Factory(private val coordinator: DownloadCoordinator) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SerenityViewModel(coordinator) as T
        }
    }
}
