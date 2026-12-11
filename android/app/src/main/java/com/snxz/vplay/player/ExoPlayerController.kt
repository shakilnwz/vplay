package com.snxz.vplay.player

import android.content.Context
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderCounters
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.snxz.vplay.model.DecoderMode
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
        val selectedIndices = DecoderSelectionUtils.selectVideoDecoderIndices(
            isSoftwareList = isSoftwareFlags,
            mode = decoderMode,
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

    private val dynamicCodecSelector = DynamicVideoMediaCodecSelector()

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

    private val renderersFactory = DefaultRenderersFactory(appContext)
        .setEnableDecoderFallback(true)
        .forceEnableMediaCodecAsynchronousQueueing()
        .setMediaCodecSelector(dynamicCodecSelector)

    val player: ExoPlayer = ExoPlayer.Builder(appContext, renderersFactory)
        .setTrackSelector(trackSelector)
        .setLoadControl(loadControl)
        .setVideoChangeFrameRateStrategy(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS)
        .setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT)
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

        override fun onVideoDisabled(
            eventTime: AnalyticsListener.EventTime,
            decoderCounters: DecoderCounters
        ) {
            _state.update {
                it.copy(activeDecoderName = null)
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
                val resumePos = player.currentPosition.coerceAtLeast(0L)
                _state.update {
                    it.copy(
                        isBuffering = true,
                        errorMessage = null,
                        autoFallbackActive = true,
                        isUsingSoftwareDecoder = true
                    )
                }
                player.stop()
                player.setMediaItem(MediaItem.fromUri(uri), resumePos)
                player.prepare()
                player.playWhenReady = true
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
        player.addListener(listener)
        player.addAnalyticsListener(analyticsListener)
    }

    fun load(uri: Uri, startPositionMs: Long = 0L) {
        currentUri = uri
        dynamicCodecSelector.autoSoftwareFallback = false
        val startPos = startPositionMs.coerceAtLeast(0L)
        _state.update {
            it.copy(
                isBuffering = true,
                errorMessage = null,
                videoWidth = 0,
                videoHeight = 0,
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
        val mediaItem = MediaItem.fromUri(uri)
        player.setMediaItem(mediaItem, startPos)
        player.prepare()
        player.playWhenReady = true
    }

    fun setDecoderMode(mode: DecoderMode, reloadCurrent: Boolean = false) {
        val changed = dynamicCodecSelector.decoderMode != mode
        dynamicCodecSelector.decoderMode = mode
        if (changed) {
            dynamicCodecSelector.autoSoftwareFallback = false
        }
        _state.update {
            it.copy(
                decoderMode = mode,
                autoFallbackActive = if (changed) false else it.autoFallbackActive
            )
        }
        if (reloadCurrent && currentUri != null) {
            val uri = currentUri ?: return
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
            player.stop()
            player.setMediaItem(MediaItem.fromUri(uri), resumePos)
            player.prepare()
            player.playWhenReady = wasPlaying
        }
    }

    fun setVideoSurface(surface: Surface?) {
        player.clearVideoSurface()
        if (surface != null) {
            player.setVideoSurface(surface)
        }
    }

    fun setVideoTextureView(textureView: TextureView?) {
        player.clearVideoSurface()
        if (textureView != null) {
            player.setVideoTextureView(textureView)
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

    fun seekTo(positionMs: Long) {
        val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: Long.MAX_VALUE
        val clamped = positionMs.coerceIn(0L, duration)
        player.seekTo(clamped)
        _positionState.update { it.copy(positionMs = clamped) }
    }

    fun seekBy(deltaMs: Long) {
        val current = player.currentPosition.coerceAtLeast(0L)
        seekTo(current + deltaMs)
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
        dynamicCodecSelector.autoSoftwareFallback = false
        player.stop()
        player.clearMediaItems()
        player.clearVideoSurface()
        _state.update {
            it.copy(
                isPlaying = false,
                isBuffering = false,
                videoWidth = 0,
                videoHeight = 0,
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
