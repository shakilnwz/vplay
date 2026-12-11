package com.snxz.vplay.player

import android.content.Context
import android.net.Uri
import android.view.Surface
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderCounters
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.snxz.vplay.model.DecoderMode
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.DecoderManager
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.DecoderMode as NextDecoderMode
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegLibrary
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlaybackUiState(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val videoFrameRate: Float = 0f,
    val errorMessage: String? = null,
    val isMuted: Boolean = false,
    val volume: Float = 1f,
    val playbackSpeed: Float = 1f,
    val decoderMode: DecoderMode = DecoderMode.AUTO,
    val activeDecoderName: String? = null,
    val isUsingSoftwareDecoder: Boolean = false,
    val autoFallbackActive: Boolean = false
) {
    val aspectRatio: Float
        get() = if (videoWidth > 0 && videoHeight > 0) {
            videoWidth.toFloat() / videoHeight.toFloat()
        } else {
            16f / 9f
        }
}

data class PlaybackPositionState(
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L
)

@OptIn(UnstableApi::class)
private class DynamicVideoMediaCodecSelector : MediaCodecSelector {
    @Volatile
    var decoderMode: DecoderMode = DecoderMode.AUTO

    @Volatile
    var autoSoftwareFallback: Boolean = false

    override fun getDecoderInfos(
        mimeType: String,
        requiresSecureDecoder: Boolean,
        requiresTunnelingDecoder: Boolean
    ): List<MediaCodecInfo> {
        if (!MimeTypes.isVideo(mimeType)) {
            return MediaCodecSelector.DEFAULT.getDecoderInfos(
                mimeType,
                requiresSecureDecoder,
                requiresTunnelingDecoder
            )
        }

        val allInfos = MediaCodecUtil.getDecoderInfos(
            mimeType,
            requiresSecureDecoder,
            requiresTunnelingDecoder
        )
        val isSoftwareFlags = allInfos.map { info ->
            info.softwareOnly || DecoderSelectionUtils.isSoftwareCodecName(info.name)
        }
        // In AUTO mode, let MediaCodec try hardware decoders first; when FFmpeg/dav1d is bundled
        // we prefer its NEON software renderer over Android's slower c2.android.* SW codecs.
        val effectiveMode = if (
            decoderMode == DecoderMode.AUTO &&
            !autoSoftwareFallback &&
            FfmpegLibrary.isAvailable()
        ) {
            DecoderMode.HARDWARE
        } else {
            decoderMode
        }
        val selectedIndices = DecoderSelectionUtils.selectVideoDecoderIndices(
            isSoftwareList = isSoftwareFlags,
            mode = effectiveMode,
            forceSoftwareFallback = autoSoftwareFallback
        )
        return selectedIndices.map { allInfos[it] }
    }
}

@OptIn(UnstableApi::class)
class ExoPlayerController(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var positionPollJob: Job? = null
    private var preMuteVolume: Float = 1f
    private var currentUri: Uri? = null
    private var currentPlaylistUris: List<Uri> = emptyList()

    private val dynamicCodecSelector = DynamicVideoMediaCodecSelector()
    private val decoderManager = DecoderManager(
        initialVideoMode = NextDecoderMode.AUTO,
        initialAudioMode = NextDecoderMode.AUTO
    )

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private val _positionState = MutableStateFlow(PlaybackPositionState())
    val positionState: StateFlow<PlaybackPositionState> = _positionState.asStateFlow()

    @Volatile
    private var isPositionPollingEnabled: Boolean = true

    private val trackSelector = DefaultTrackSelector(appContext).apply {
        setParameters(
            buildUponParameters()
                .setExceedVideoConstraintsIfNecessary(true)
                .setExceedRendererCapabilitiesIfNecessary(true)
        )
    }

    private val loadControl = DefaultLoadControl.Builder()
        .setBufferDurationsMs(8_000, 20_000, 750, 1_500)
        .setTargetBufferBytes(64 * 1024 * 1024)
        .setPrioritizeTimeOverSizeThresholds(false)
        .build()

    private val renderersFactory = NextRenderersFactory(appContext)
        .setDecoderManager(decoderManager)
        .setEnableDecoderFallback(true)
        .forceEnableMediaCodecAsynchronousQueueing()
        .setMediaCodecSelector(dynamicCodecSelector)

    val player: ExoPlayer = ExoPlayer.Builder(appContext, renderersFactory)
        .setTrackSelector(trackSelector)
        .setLoadControl(loadControl)
        .setVideoChangeFrameRateStrategy(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS)
        .setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT)
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_LOCAL)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            true
        )
        .build()
        .apply {
            repeatMode = Player.REPEAT_MODE_ONE
            playWhenReady = true
        }

    private val analyticsListener = object : AnalyticsListener {
        override fun onVideoDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long
        ) {
            val isSw = DecoderSelectionUtils.isSoftwareCodecName(decoderName)
            _state.update {
                it.copy(
                    activeDecoderName = decoderName,
                    isUsingSoftwareDecoder = isSw
                )
            }
        }

        override fun onVideoInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: DecoderReuseEvaluation?
        ) {
            val fps = if (format.frameRate > 0f) format.frameRate else 0f
            _state.update { it.copy(videoFrameRate = fps) }
        }

        override fun onVideoDisabled(
            eventTime: AnalyticsListener.EventTime,
            decoderCounters: DecoderCounters
        ) {
            _state.update {
                it.copy(
                    activeDecoderName = null,
                    videoFrameRate = 0f
                )
            }
        }
    }

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
            syncPositionState()
            if (isPlaying && isPositionPollingEnabled) startPolling() else stopPolling()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val buffering = playbackState == Player.STATE_BUFFERING
            _state.update {
                it.copy(
                    isBuffering = buffering,
                    errorMessage = if (playbackState == Player.STATE_READY) null else it.errorMessage
                )
            }
            syncPositionState()
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                _state.update {
                    it.copy(
                        videoWidth = videoSize.width,
                        videoHeight = videoSize.height
                    )
                }
            }
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            _state.update { it.copy(playbackSpeed = playbackParameters.speed) }
        }

        override fun onPlayerError(error: PlaybackException) {
            val combinedMsg = listOfNotNull(
                error.message,
                error.localizedMessage,
                error.cause?.message
            ).joinToString(" | ")
            val isDecoderFailure = DecoderSelectionUtils.isVideoDecoderFailure(
                errorCode = error.errorCode,
                message = combinedMsg
            )
            val uri = currentUri

            if (isDecoderFailure &&
                dynamicCodecSelector.decoderMode == DecoderMode.AUTO &&
                !dynamicCodecSelector.autoSoftwareFallback &&
                uri != null
            ) {
                dynamicCodecSelector.autoSoftwareFallback = true
                decoderManager.selectVideoDecoder(
                    if (FfmpegLibrary.isAvailable()) NextDecoderMode.FFMPEG else NextDecoderMode.SOFTWARE
                )
                val resumePos = player.currentPosition.coerceAtLeast(0L)
                _state.update {
                    it.copy(
                        isBuffering = true,
                        errorMessage = null,
                        autoFallbackActive = true,
                        isUsingSoftwareDecoder = true
                    )
                }
                reloadCurrentMediaItem(resumePos, wasPlaying = true)
                return
            }

            if (isDecoderFailure &&
                dynamicCodecSelector.decoderMode == DecoderMode.SOFTWARE &&
                decoderManager.videoMode == NextDecoderMode.FFMPEG &&
                uri != null
            ) {
                // Fallback once from bundled FFmpeg renderer to Android's platform SW MediaCodec.
                decoderManager.selectVideoDecoder(NextDecoderMode.SOFTWARE)
                val resumePos = player.currentPosition.coerceAtLeast(0L)
                _state.update {
                    it.copy(
                        isBuffering = true,
                        errorMessage = null,
                        isUsingSoftwareDecoder = true
                    )
                }
                reloadCurrentMediaItem(resumePos, wasPlaying = true)
                return
            }

            val friendlyMsg = if (isDecoderFailure && dynamicCodecSelector.decoderMode == DecoderMode.HARDWARE) {
                "Hardware decoder cannot decode this video format. Try switching to Software (SW) decoder.\n\n${error.localizedMessage ?: error.errorCodeName}"
            } else {
                error.localizedMessage ?: "Failed to play video (${error.errorCodeName})"
            }

            _state.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = friendlyMsg
                )
            }
        }
    }

    init {
        decoderManager.attach(player)
        player.addListener(listener)
        player.addAnalyticsListener(analyticsListener)
    }

    fun load(uri: Uri, startPositionMs: Long = 0L) {
        loadPlaylist(listOf(uri), 0, startPositionMs)
    }

    fun loadPlaylist(uris: List<Uri>, startIndex: Int, startPositionMs: Long = 0L) {
        if (uris.isEmpty()) return
        val safeIndex = startIndex.coerceIn(0, uris.lastIndex)
        val startPos = startPositionMs.coerceAtLeast(0L)
        currentPlaylistUris = uris
        currentUri = uris[safeIndex]
        dynamicCodecSelector.autoSoftwareFallback = false
        decoderManager.selectVideoDecoder(mapToNextDecoderMode(dynamicCodecSelector.decoderMode))
        resetStateForNewItem(startPos)
        player.setSeekParameters(SeekParameters.EXACT)
        player.setMediaItems(uris.map { MediaItem.fromUri(it) }, safeIndex, startPos)
        player.prepare()
        player.playWhenReady = true
    }

    fun seekToPlaylistIndex(index: Int, startPositionMs: Long = 0L) {
        val uris = currentPlaylistUris
        if (index !in uris.indices) return
        val startPos = startPositionMs.coerceAtLeast(0L)
        currentUri = uris[index]
        dynamicCodecSelector.autoSoftwareFallback = false
        decoderManager.selectVideoDecoder(mapToNextDecoderMode(dynamicCodecSelector.decoderMode))
        resetStateForNewItem(startPos)
        player.setSeekParameters(SeekParameters.EXACT)
        if (player.mediaItemCount == uris.size &&
            player.playerError == null &&
            player.playbackState != Player.STATE_IDLE
        ) {
            player.seekTo(index, startPos)
            player.playWhenReady = true
        } else {
            loadPlaylist(uris, index, startPos)
        }
    }

    fun setDecoderMode(mode: DecoderMode, reloadCurrent: Boolean = false) {
        val changed = dynamicCodecSelector.decoderMode != mode
        dynamicCodecSelector.decoderMode = mode
        if (changed) {
            dynamicCodecSelector.autoSoftwareFallback = false
        }
        if (changed || !dynamicCodecSelector.autoSoftwareFallback) {
            decoderManager.selectVideoDecoder(mapToNextDecoderMode(mode))
        }
        _state.update {
            it.copy(
                decoderMode = mode,
                autoFallbackActive = if (changed) false else it.autoFallbackActive
            )
        }
        if (reloadCurrent && currentUri != null) {
            val resumePos = player.currentPosition.coerceAtLeast(0L)
            val wasPlaying = player.playWhenReady || player.isPlaying
            _state.update {
                it.copy(
                    isBuffering = true,
                    errorMessage = null,
                    activeDecoderName = null,
                    isUsingSoftwareDecoder = mode == DecoderMode.SOFTWARE,
                    autoFallbackActive = false
                )
            }
            reloadCurrentMediaItem(resumePos, wasPlaying)
        }
    }

    private fun mapToNextDecoderMode(mode: DecoderMode): NextDecoderMode {
        return when (mode) {
            DecoderMode.AUTO -> NextDecoderMode.AUTO
            DecoderMode.HARDWARE -> NextDecoderMode.HARDWARE
            DecoderMode.SOFTWARE -> {
                if (FfmpegLibrary.isAvailable()) NextDecoderMode.FFMPEG else NextDecoderMode.SOFTWARE
            }
        }
    }

    private fun resetStateForNewItem(startPos: Long) {
        _state.update {
            it.copy(
                isBuffering = true,
                errorMessage = null,
                videoWidth = 0,
                videoHeight = 0,
                videoFrameRate = 0f,
                activeDecoderName = null,
                isUsingSoftwareDecoder = dynamicCodecSelector.decoderMode == DecoderMode.SOFTWARE,
                autoFallbackActive = false
            )
        }
        _positionState.value = PlaybackPositionState(
            positionMs = startPos,
            durationMs = 0L,
            bufferedPositionMs = 0L
        )
    }

    private fun reloadCurrentMediaItem(resumePosMs: Long, wasPlaying: Boolean) {
        val uris = currentPlaylistUris
        val idx = player.currentMediaItemIndex
        player.stop()
        player.setSeekParameters(SeekParameters.EXACT)
        if (uris.isNotEmpty() && idx in uris.indices) {
            player.setMediaItems(uris.map { MediaItem.fromUri(it) }, idx, resumePosMs)
        } else {
            val uri = currentUri ?: return
            player.setMediaItem(MediaItem.fromUri(uri), resumePosMs)
        }
        player.prepare()
        player.playWhenReady = wasPlaying
    }

    fun setVideoSurface(surface: Surface?) {
        player.clearVideoSurface()
        if (surface != null) {
            player.setVideoSurface(surface)
        }
    }

    fun clearVideoSurface() {
        player.clearVideoSurface()
    }

    fun play() {
        player.playWhenReady = true
        player.play()
    }

    fun pause() {
        player.pause()
    }

    fun togglePlayPause() {
        if (player.isPlaying) {
            pause()
        } else {
            play()
        }
    }

    fun setPositionPollingEnabled(enabled: Boolean) {
        if (isPositionPollingEnabled == enabled) return
        isPositionPollingEnabled = enabled
        if (enabled) {
            syncPositionState()
            if (player.isPlaying) {
                startPolling()
            }
        } else {
            stopPolling()
        }
    }

    fun seekTo(positionMs: Long, fastSeek: Boolean = true) {
        val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: Long.MAX_VALUE
        val clamped = positionMs.coerceIn(0L, duration)
        player.setSeekParameters(if (fastSeek) SeekParameters.CLOSEST_SYNC else SeekParameters.EXACT)
        player.seekTo(clamped)
        _positionState.update { it.copy(positionMs = clamped) }
    }

    fun seekBy(deltaMs: Long) {
        val current = player.currentPosition.coerceAtLeast(0L)
        seekTo(current + deltaMs, fastSeek = true)
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 2.0f)
        player.setPlaybackSpeed(clamped)
        _state.update { it.copy(playbackSpeed = clamped) }
    }

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        if (clamped > 0f) {
            preMuteVolume = clamped
        }
        player.volume = clamped
        _state.update {
            it.copy(
                volume = clamped,
                isMuted = clamped <= 0.001f
            )
        }
    }

    fun toggleMute() {
        val currentVol = player.volume
        if (currentVol > 0.001f) {
            preMuteVolume = currentVol
            setVolume(0f)
        } else {
            setVolume(preMuteVolume.coerceAtLeast(0.5f))
        }
    }

    fun currentPositionMs(): Long = player.currentPosition.coerceAtLeast(0L)

    fun durationMs(): Long = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L

    fun stopAndClear() {
        stopPolling()
        currentUri = null
        currentPlaylistUris = emptyList()
        dynamicCodecSelector.autoSoftwareFallback = false
        decoderManager.selectVideoDecoder(mapToNextDecoderMode(dynamicCodecSelector.decoderMode))
        player.stop()
        player.clearMediaItems()
        player.clearVideoSurface()
        _state.update {
            it.copy(
                isPlaying = false,
                isBuffering = false,
                videoWidth = 0,
                videoHeight = 0,
                videoFrameRate = 0f,
                errorMessage = null,
                activeDecoderName = null,
                isUsingSoftwareDecoder = false,
                autoFallbackActive = false
            )
        }
        _positionState.value = PlaybackPositionState()
    }

    fun release() {
        stopPolling()
        scope.cancel()
        decoderManager.detach()
        player.removeListener(listener)
        player.removeAnalyticsListener(analyticsListener)
        player.clearVideoSurface()
        player.release()
    }

    private fun syncPositionState() {
        val dur = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: _positionState.value.durationMs
        _positionState.update {
            it.copy(
                positionMs = player.currentPosition.coerceAtLeast(0L),
                durationMs = dur,
                bufferedPositionMs = player.bufferedPosition.coerceAtLeast(0L)
            )
        }
    }

    private fun startPolling() {
        if (!isPositionPollingEnabled || positionPollJob?.isActive == true) return
        positionPollJob = scope.launch {
            while (isActive && isPositionPollingEnabled) {
                syncPositionState()
                delay(250L)
            }
        }
    }

    private fun stopPolling() {
        positionPollJob?.cancel()
        positionPollJob = null
    }
}
