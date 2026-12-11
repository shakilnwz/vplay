package com.snxz.vplay.player

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.snxz.vplay.data.PreferencesRepository
import com.snxz.vplay.data.VideoItem
import com.snxz.vplay.model.DecoderMode
import com.snxz.vplay.model.OrientationLockMode
import com.snxz.vplay.model.PlayerMode
import com.snxz.vplay.model.PlayerSettings
import com.snxz.vplay.model.PortraitScaleMode
import com.snxz.vplay.model.SbsFormat
import com.snxz.vplay.model.ViewMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

data class SeekFeedback(
    val deltaSec: Int,
    val eventId: Long
)

class VideoPlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val preferencesRepository = PreferencesRepository(application)
    val exoController = ExoPlayerController(application)

    val settings: StateFlow<PlayerSettings> = preferencesRepository.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = PlayerSettings()
    )

    val playbackState: StateFlow<PlaybackUiState> = exoController.state
    val positionState: StateFlow<PlaybackPositionState> = exoController.positionState

    private val _playlist = MutableStateFlow<List<VideoItem>>(emptyList())
    val playlist: StateFlow<List<VideoItem>> = _playlist.asStateFlow()

    private val _currentIndex = MutableStateFlow(-1)
    val currentIndex: StateFlow<Int> = _currentIndex.asStateFlow()

    private val _currentVideo = MutableStateFlow<VideoItem?>(null)
    val currentVideo: StateFlow<VideoItem?> = _currentVideo.asStateFlow()

    private val _isUiLocked = MutableStateFlow(false)
    val isUiLocked: StateFlow<Boolean> = _isUiLocked.asStateFlow()

    private val _orientationLock = MutableStateFlow(OrientationLockMode.AUTO)
    val orientationLock: StateFlow<OrientationLockMode> = _orientationLock.asStateFlow()

    private val _gyroEnabled = MutableStateFlow(false)
    val gyroEnabled: StateFlow<Boolean> = _gyroEnabled.asStateFlow()

    private val _hudVisible = MutableStateFlow(true)
    val hudVisible: StateFlow<Boolean> = _hudVisible.asStateFlow()

    private val _fovDisplayDeg = MutableStateFlow<Float?>(null)
    val fovDisplayDeg: StateFlow<Float?> = _fovDisplayDeg.asStateFlow()

    private val _seekFeedback = MutableStateFlow<SeekFeedback?>(null)
    val seekFeedback: StateFlow<SeekFeedback?> = _seekFeedback.asStateFlow()

    private val _portraitScaleMode = MutableStateFlow(PortraitScaleMode.FIT_HEIGHT)
    val portraitScaleMode: StateFlow<PortraitScaleMode> = _portraitScaleMode.asStateFlow()

    private val _resumedFromMs = MutableStateFlow<Long?>(null)
    val resumedFromMs: StateFlow<Long?> = _resumedFromMs.asStateFlow()

    private var hudAutoHideJob: Job? = null
    private var fovHideJob: Job? = null
    private var seekHideJob: Job? = null
    private var resumeHideJob: Job? = null
    private var progressSaveJob: Job? = null
    private var loadJob: Job? = null
    private var lastSavedUriKey: String? = null
    private var lastSavedPosMs: Long = -1L

    init {
        viewModelScope.launch {
            settings.collect { latest ->
                exoController.setPlaybackSpeed(latest.playbackSpeed)
                exoController.setDecoderMode(latest.decoderMode, reloadCurrent = false)
            }
        }
        viewModelScope.launch {
            playbackState
                .map { it.isPlaying }
                .distinctUntilChanged()
                .collect { isPlaying ->
                    if (isPlaying) {
                        scheduleHudAutoHide()
                    } else {
                        hudAutoHideJob?.cancel()
                        _hudVisible.value = true
                        saveCurrentProgressSync()
                    }
                }
        }
        viewModelScope.launch {
            combine(_hudVisible, _isUiLocked) { visible, locked -> visible && !locked }
                .distinctUntilChanged()
                .collect { hudShown ->
                    exoController.setPositionPollingEnabled(hudShown)
                }
        }
    }

    fun openPlaylist(videos: List<VideoItem>, startIndex: Int) {
        if (videos.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, videos.lastIndex)
        saveCurrentProgressSync()

        _playlist.value = videos
        startPeriodicProgressSaver()
        loadPlaylistItem(safeIdx, isInitialPlaylistLoad = true)
    }

    fun closePlayer() {
        saveCurrentProgressSync()
        loadJob?.cancel()
        loadJob = null
        hudAutoHideJob?.cancel()
        fovHideJob?.cancel()
        seekHideJob?.cancel()
        resumeHideJob?.cancel()
        progressSaveJob?.cancel()
        progressSaveJob = null
        exoController.stopAndClear()
        _currentVideo.value = null
        _currentIndex.value = -1
        _playlist.value = emptyList()
        _resumedFromMs.value = null
        _fovDisplayDeg.value = null
        _seekFeedback.value = null
        _isUiLocked.value = false
        lastSavedUriKey = null
        lastSavedPosMs = -1L
    }

    fun playNext() {
        val list = _playlist.value
        val next = _currentIndex.value + 1
        if (next in list.indices) {
            saveCurrentProgressSync()
            loadPlaylistItem(next, isInitialPlaylistLoad = false)
        }
    }

    fun playPrevious() {
        val list = _playlist.value
        val prev = _currentIndex.value - 1
        if (prev in list.indices) {
            saveCurrentProgressSync()
            loadPlaylistItem(prev, isInitialPlaylistLoad = false)
        }
    }

    fun retry() {
        val video = _currentVideo.value ?: return
        val pos = exoController.currentPositionMs()
        val list = _playlist.value
        val idx = _currentIndex.value
        if (list.isNotEmpty() && idx in list.indices) {
            exoController.loadPlaylist(list.map { it.uri }, idx, pos)
        } else {
            exoController.load(video.uri, pos)
        }
    }

    fun retryWithSoftwareDecoder() {
        setDecoderMode(DecoderMode.SOFTWARE)
    }

    fun startOver() {
        val video = _currentVideo.value ?: return
        _resumedFromMs.value = null
        lastSavedUriKey = video.uri.toString()
        lastSavedPosMs = 0L
        exoController.seekTo(0L, fastSeek = false)
        viewModelScope.launch {
            preferencesRepository.clearResumePosition(video.uri.toString())
        }
    }

    fun dismissResumeNotice() {
        _resumedFromMs.value = null
    }

    fun setViewMode(mode: ViewMode) {
        viewModelScope.launch {
            preferencesRepository.updateSettings { it.copy(viewMode = mode) }
        }
        showHud()
    }

    fun toggleSbs() {
        viewModelScope.launch {
            preferencesRepository.updateSettings { it.copy(isSbs = !it.isSbs) }
        }
        showHud()
    }

    fun toggleSbsFormat() {
        viewModelScope.launch {
            preferencesRepository.updateSettings {
                val next = if (it.sbsFormat == SbsFormat.HORIZONTAL) SbsFormat.VERTICAL else SbsFormat.HORIZONTAL
                it.copy(sbsFormat = next)
            }
        }
        showHud()
    }

    fun toggleInvertStereo() {
        viewModelScope.launch {
            preferencesRepository.updateSettings { it.copy(invertStereo = !it.invertStereo) }
        }
        showHud()
    }

    fun setPlayerMode(mode: PlayerMode) {
        viewModelScope.launch {
            preferencesRepository.updateSettings { it.copy(playerMode = mode) }
        }
        showHud()
    }

    fun setPlaybackSpeed(speed: Float) {
        exoController.setPlaybackSpeed(speed)
        viewModelScope.launch {
            preferencesRepository.updateSettings { it.copy(playbackSpeed = speed) }
        }
        showHud()
    }

    fun setDecoderMode(mode: DecoderMode) {
        exoController.setDecoderMode(mode, reloadCurrent = true)
        viewModelScope.launch {
            preferencesRepository.updateSettings { it.copy(decoderMode = mode) }
        }
        showHud()
    }

    fun cycleDecoderMode() {
        val next = when (settings.value.decoderMode) {
            DecoderMode.AUTO -> DecoderMode.SOFTWARE
            DecoderMode.SOFTWARE -> DecoderMode.HARDWARE
            DecoderMode.HARDWARE -> DecoderMode.AUTO
        }
        setDecoderMode(next)
    }

    fun setSharpness(amount: Float) {
        val clamped = amount.coerceIn(0f, 1f)
        viewModelScope.launch {
            preferencesRepository.updateSettings { it.copy(sharpness = clamped) }
        }
        showHud()
    }

    fun setVividColor(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateSettings { it.copy(vividColor = enabled) }
        }
        showHud()
    }

    fun setUiLocked(locked: Boolean) {
        _isUiLocked.value = locked
        if (locked) {
            _hudVisible.value = false
            hudAutoHideJob?.cancel()
        } else {
            showHud()
        }
    }

    fun cycleOrientationLock() {
        val next = when (_orientationLock.value) {
            OrientationLockMode.AUTO -> OrientationLockMode.LANDSCAPE
            OrientationLockMode.LANDSCAPE -> OrientationLockMode.PORTRAIT
            OrientationLockMode.PORTRAIT -> OrientationLockMode.AUTO
        }
        _orientationLock.value = next
        showHud()
    }

    fun setOrientationLock(mode: OrientationLockMode) {
        _orientationLock.value = mode
        showHud()
    }

    fun toggleGyro() {
        _gyroEnabled.value = !_gyroEnabled.value
        showHud()
    }

    fun setGyroEnabled(enabled: Boolean) {
        _gyroEnabled.value = enabled
    }

    fun cyclePortraitScaleMode(): PortraitScaleMode {
        val next = when (_portraitScaleMode.value) {
            PortraitScaleMode.FIT_HEIGHT -> PortraitScaleMode.FIT_SCREEN
            PortraitScaleMode.FIT_SCREEN -> PortraitScaleMode.CENTER_FOCUS
            PortraitScaleMode.CENTER_FOCUS -> PortraitScaleMode.FIT_HEIGHT
        }
        _portraitScaleMode.value = next
        showHud()
        return next
    }

    fun showHud() {
        if (_isUiLocked.value) return
        _hudVisible.value = true
        scheduleHudAutoHide()
    }

    fun toggleHud() {
        if (_isUiLocked.value) return
        if (_hudVisible.value) {
            hudAutoHideJob?.cancel()
            _hudVisible.value = false
        } else {
            showHud()
        }
    }

    fun seekTo(positionMs: Long) {
        exoController.seekTo(positionMs, fastSeek = true)
        saveCurrentProgressSync()
        showHud()
    }

    fun seekByWithFeedback(deltaMs: Long) {
        exoController.seekBy(deltaMs)
        saveCurrentProgressSync()
        val deltaSec = (deltaMs / 1000L).toInt()
        _seekFeedback.value = SeekFeedback(deltaSec = deltaSec, eventId = System.nanoTime())
        seekHideJob?.cancel()
        seekHideJob = viewModelScope.launch {
            delay(700L)
            _seekFeedback.value = null
        }
    }

    fun notifyFovChanged(fovDeg: Float) {
        _fovDisplayDeg.value = fovDeg
        fovHideJob?.cancel()
        fovHideJob = viewModelScope.launch {
            delay(1100L)
            _fovDisplayDeg.value = null
        }
    }

    fun saveCurrentProgressSync() {
        val video = _currentVideo.value ?: return
        val pos = exoController.currentPositionMs()
        val dur = exoController.durationMs()
        persistResumePosition(video.uri.toString(), pos, dur)
    }

    private fun persistResumePosition(uriKey: String, pos: Long, dur: Long) {
        val inResumeRange = pos >= 3_000L && (dur <= 0L || pos < (dur * 0.95).toLong())
        if (inResumeRange && uriKey == lastSavedUriKey && abs(pos - lastSavedPosMs) < 2_000L) {
            return
        }
        lastSavedUriKey = uriKey
        lastSavedPosMs = pos
        viewModelScope.launch {
            preferencesRepository.saveResumePosition(uriKey, pos, dur)
        }
    }

    private fun loadPlaylistItem(index: Int, isInitialPlaylistLoad: Boolean) {
        val list = _playlist.value
        val video = list.getOrNull(index) ?: return
        _currentIndex.value = index
        _currentVideo.value = video
        _portraitScaleMode.value = PortraitScaleMode.FIT_HEIGHT
        _resumedFromMs.value = null
        showHud()

        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val savedPos = preferencesRepository.getResumePosition(video.uri.toString())
            val resumeStart = if (savedPos >= 5_000L) savedPos else 0L
            lastSavedUriKey = video.uri.toString()
            lastSavedPosMs = resumeStart

            if (isInitialPlaylistLoad) {
                exoController.loadPlaylist(list.map { it.uri }, index, resumeStart)
            } else {
                exoController.seekToPlaylistIndex(index, resumeStart)
            }

            if (resumeStart >= 5_000L) {
                _resumedFromMs.value = resumeStart
                resumeHideJob?.cancel()
                resumeHideJob = launch {
                    delay(5000L)
                    _resumedFromMs.value = null
                }
            }
        }
    }

    private fun scheduleHudAutoHide() {
        hudAutoHideJob?.cancel()
        if (!playbackState.value.isPlaying) return
        hudAutoHideJob = viewModelScope.launch {
            delay(3500L)
            _hudVisible.value = false
        }
    }

    private fun startPeriodicProgressSaver() {
        progressSaveJob?.cancel()
        progressSaveJob = viewModelScope.launch {
            while (isActive) {
                delay(30_000L)
                val video = _currentVideo.value
                if (video != null && playbackState.value.isPlaying) {
                    val pos = exoController.currentPositionMs()
                    val dur = exoController.durationMs()
                    persistResumePosition(video.uri.toString(), pos, dur)
                }
            }
        }
    }

    override fun onCleared() {
        saveCurrentProgressSync()
        loadJob?.cancel()
        hudAutoHideJob?.cancel()
        fovHideJob?.cancel()
        seekHideJob?.cancel()
        resumeHideJob?.cancel()
        progressSaveJob?.cancel()
        exoController.release()
        super.onCleared()
    }
}
