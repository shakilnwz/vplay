package com.snxz.vplay.ui.library

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.snxz.vplay.data.DemoSample
import com.snxz.vplay.data.MediaRepository
import com.snxz.vplay.data.PreferencesRepository
import com.snxz.vplay.data.SortDirection
import com.snxz.vplay.data.SortOrder
import com.snxz.vplay.data.VideoFolder
import com.snxz.vplay.data.VideoItem
import com.snxz.vplay.data.VideoLibraryUtils
import com.snxz.vplay.data.VideoSource
import com.snxz.vplay.model.DecoderMode
import com.snxz.vplay.model.PlayerMode
import com.snxz.vplay.model.PlayerSettings
import com.snxz.vplay.model.SbsFormat
import com.snxz.vplay.model.ViewMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LibraryTab(val label: String) {
    FOLDERS("Folders"),
    ALL_VIDEOS("All Videos")
}

data class LibraryUiState(
    val folders: List<VideoFolder> = emptyList(),
    val allVideos: List<VideoItem> = emptyList(),
    val filteredVideos: List<VideoItem> = emptyList(),
    val selectedTab: LibraryTab = LibraryTab.FOLDERS,
    val searchQuery: String = "",
    val sortOrder: SortOrder = SortOrder.DATE,
    val sortDirection: SortDirection = SortDirection.DESC,
    val extensionFilter: String = "all",
    val isScanning: Boolean = false,
    val hasMediaPermission: Boolean = false,
    val hasAllFilesAccess: Boolean = false,
    val resumePositions: Map<String, Long> = emptyMap(),
    val settings: PlayerSettings = PlayerSettings(),
    val statusMessage: String? = null
)

class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val mediaRepository = MediaRepository()
    private val preferencesRepository = PreferencesRepository(application)

    private val _mediaStoreFolders = MutableStateFlow<List<VideoFolder>>(emptyList())
    private val _safFolders = MutableStateFlow<List<VideoFolder>>(emptyList())
    private val _selectedTab = MutableStateFlow(LibraryTab.FOLDERS)
    private val _searchQuery = MutableStateFlow("")
    private val _sortOrder = MutableStateFlow(SortOrder.DATE)
    private val _sortDirection = MutableStateFlow(SortDirection.DESC)
    private val _extensionFilter = MutableStateFlow("all")
    private val _isScanning = MutableStateFlow(false)
    private val _hasMediaPermission = MutableStateFlow(false)
    private val _hasAllFilesAccess = MutableStateFlow(false)
    private val _showHiddenFiles = MutableStateFlow(false)
    private val _statusMessage = MutableStateFlow<String?>(null)

    private val foldersFlow = combine(_mediaStoreFolders, _safFolders) { ms, saf ->
        (saf + ms).distinctBy { it.id }
    }

    private data class QueryParams(
        val tab: LibraryTab,
        val query: String,
        val sortOrder: SortOrder,
        val sortDirection: SortDirection,
        val extFilter: String
    )

    private val queryParamsFlow = combine(
        _selectedTab,
        _searchQuery,
        _sortOrder,
        _sortDirection,
        _extensionFilter
    ) { tab, query, order, dir, ext ->
        QueryParams(tab, query, order, dir, ext)
    }

    val uiState: StateFlow<LibraryUiState> = combine(
        foldersFlow,
        queryParamsFlow,
        _isScanning,
        _hasMediaPermission,
        _hasAllFilesAccess,
        preferencesRepository.resumePositionsFlow,
        preferencesRepository.settingsFlow,
        _statusMessage
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val folders = values[0] as List<VideoFolder>
        val queryParams = values[1] as QueryParams
        val isScanning = values[2] as Boolean
        val hasPerm = values[3] as Boolean
        val hasAllFiles = values[4] as Boolean
        @Suppress("UNCHECKED_CAST")
        val resume = values[5] as Map<String, Long>
        val settings = values[6] as PlayerSettings
        val status = values[7] as String?

        val visibleFolders = if (settings.showHiddenFiles) {
            folders
        } else {
            folders.filterNot { it.isHidden }
        }
        val allVideos = visibleFolders.flatMap { it.videos }
        val filtered = VideoLibraryUtils.filterAndSort(
            videos = allVideos,
            query = queryParams.query,
            extension = queryParams.extFilter,
            sortOrder = queryParams.sortOrder,
            sortDirection = queryParams.sortDirection,
            includeHidden = settings.showHiddenFiles
        )

        LibraryUiState(
            folders = visibleFolders,
            allVideos = allVideos,
            filteredVideos = filtered,
            selectedTab = queryParams.tab,
            searchQuery = queryParams.query,
            sortOrder = queryParams.sortOrder,
            sortDirection = queryParams.sortDirection,
            extensionFilter = queryParams.extFilter,
            isScanning = isScanning,
            hasMediaPermission = hasPerm,
            hasAllFilesAccess = hasAllFiles,
            resumePositions = resume,
            settings = settings,
            statusMessage = status
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = LibraryUiState()
    )

    val demoSamples: List<DemoSample>
        get() = mediaRepository.sampleVideos

    init {
        viewModelScope.launch {
            preferencesRepository.settingsFlow
                .map { it.showHiddenFiles }
                .distinctUntilChanged()
                .collect { showHidden ->
                    _showHiddenFiles.value = showHidden
                    refreshAll()
                }
        }
    }

    fun onPermissionResult(granted: Boolean) {
        _hasMediaPermission.value = granted
        refreshAll()
    }

    fun onAllFilesAccessResult(granted: Boolean) {
        if (_hasAllFilesAccess.value != granted) {
            _hasAllFilesAccess.value = granted
            refreshAll()
        }
    }

    fun refreshAll() {
        viewModelScope.launch {
            _isScanning.value = true
            try {
                val includeHidden = _showHiddenFiles.value
                val msFolders = if (_hasMediaPermission.value) {
                    mediaRepository.scanMediaStore(
                        context = getApplication(),
                        includeHidden = includeHidden
                    )
                } else {
                    emptyList()
                }
                val merged = if (includeHidden && _hasAllFilesAccess.value) {
                    val directFolders = mediaRepository.scanDirectStorage(includeHidden = true)
                    VideoLibraryUtils.mergeFoldersDeduplicated(msFolders, directFolders)
                } else {
                    msFolders
                }
                _mediaStoreFolders.value = merged
                refreshSafFolders(includeHidden)
            } finally {
                _isScanning.value = false
            }
        }
    }

    fun addSafFolder(treeUri: Uri) {
        viewModelScope.launch {
            _isScanning.value = true
            try {
                preferencesRepository.addSafTreeUri(treeUri.toString())
                val includeHidden = _showHiddenFiles.value
                val folder = mediaRepository.scanSafFolder(
                    context = getApplication(),
                    treeUri = treeUri,
                    includeHidden = includeHidden
                )
                if (folder != null) {
                    val updated = _safFolders.value.filterNot { it.id == folder.id } + folder
                    _safFolders.value = updated
                    if (folder.videos.isEmpty()) {
                        _statusMessage.value = "No videos found in ${folder.name}"
                    } else {
                        enrichFolderMetadata(folder, isSaf = true)
                    }
                } else {
                    _statusMessage.value = if (!includeHidden) {
                        "Folder is hidden (enable Show hidden files in Settings)"
                    } else {
                        "Could not access selected folder"
                    }
                }
            } finally {
                _isScanning.value = false
            }
        }
    }

    fun removeSafFolder(treeUri: Uri) {
        viewModelScope.launch {
            preferencesRepository.removeSafTreeUri(treeUri.toString())
            _safFolders.value = _safFolders.value.filterNot { it.treeUri == treeUri }
        }
    }

    fun getFolder(folderId: String): VideoFolder? {
        return uiState.value.folders.firstOrNull { it.id == folderId }
    }

    fun enrichFolderIfNeeded(folderId: String) {
        val safFolder = _safFolders.value.firstOrNull { it.id == folderId }
        if (safFolder != null) {
            enrichFolderMetadata(safFolder, isSaf = true)
            return
        }
        val localFolder = _mediaStoreFolders.value.firstOrNull { it.id == folderId }
        if (localFolder != null && localFolder.videos.any { it.durationMs == 0L }) {
            enrichFolderMetadata(localFolder, isSaf = false)
        }
    }

    suspend fun buildPickedPlaylist(uris: List<Uri>): List<VideoItem> {
        return mediaRepository.buildFromPickedFiles(getApplication(), uris)
    }

    fun buildExternalUriItem(uri: Uri): VideoItem? {
        return mediaRepository.buildSingleUriItem(getApplication(), uri)
    }

    fun buildStreamItem(url: String, title: String? = null): VideoItem {
        return mediaRepository.createStreamItem(url, title)
    }

    fun setSelectedTab(tab: LibraryTab) {
        _selectedTab.value = tab
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSortOrder(order: SortOrder) {
        _sortOrder.value = order
    }

    fun toggleSortDirection() {
        _sortDirection.value = if (_sortDirection.value == SortDirection.ASC) {
            SortDirection.DESC
        } else {
            SortDirection.ASC
        }
    }

    fun setExtensionFilter(ext: String) {
        _extensionFilter.value = ext
    }

    fun setDefaultPlayerMode(mode: PlayerMode) {
        viewModelScope.launch {
            preferencesRepository.updateSettings { it.copy(playerMode = mode) }
        }
    }

    fun setShowHiddenFiles(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateSettings { it.copy(showHiddenFiles = enabled) }
        }
    }

    fun setDefaultViewMode(mode: ViewMode) {
        viewModelScope.launch {
            preferencesRepository.updateSettings { it.copy(viewMode = mode) }
        }
    }

    fun setDefaultSbs(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateSettings { it.copy(isSbs = enabled) }
        }
    }

    fun setDefaultSbsFormat(format: SbsFormat) {
        viewModelScope.launch {
            preferencesRepository.updateSettings { it.copy(sbsFormat = format) }
        }
    }

    fun setDefaultInvertStereo(invert: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateSettings { it.copy(invertStereo = invert) }
        }
    }

    fun setDefaultPlaybackSpeed(speed: Float) {
        viewModelScope.launch {
            preferencesRepository.updateSettings { it.copy(playbackSpeed = speed) }
        }
    }

    fun setDefaultDecoderMode(mode: DecoderMode) {
        viewModelScope.launch {
            preferencesRepository.updateSettings { it.copy(decoderMode = mode) }
        }
    }

    fun setDefaultSharpness(amount: Float) {
        val clamped = amount.coerceIn(0f, 1f)
        viewModelScope.launch {
            preferencesRepository.updateSettings { it.copy(sharpness = clamped) }
        }
    }

    fun setDefaultVividColor(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateSettings { it.copy(vividColor = enabled) }
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    private suspend fun refreshSafFolders(includeHidden: Boolean) {
        val uris = preferencesRepository.safTreeUrisFlow.first()
        val folders = uris.mapNotNull { raw ->
            runCatching { Uri.parse(raw) }.getOrNull()?.let { uri ->
                mediaRepository.scanSafFolder(
                    context = getApplication(),
                    treeUri = uri,
                    includeHidden = includeHidden
                )
            }
        }
        _safFolders.value = folders
    }

    private fun enrichFolderMetadata(folder: VideoFolder, isSaf: Boolean) {
        val needsProbe = folder.videos.any { it.durationMs == 0L }
        if (!needsProbe) return

        viewModelScope.launch {
            val enriched = folder.videos.take(40).map { item ->
                if (item.durationMs == 0L) {
                    mediaRepository.probeVideoMetadata(getApplication(), item)
                } else {
                    item
                }
            } + folder.videos.drop(40)

            val updatedFolder = folder.copy(videos = enriched)
            if (isSaf) {
                _safFolders.value = _safFolders.value.map {
                    if (it.id == folder.id) updatedFolder else it
                }
            } else {
                _mediaStoreFolders.value = _mediaStoreFolders.value.map {
                    if (it.id == folder.id) updatedFolder else it
                }
            }
        }
    }
}
