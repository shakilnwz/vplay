package com.snxz.vplay.ui.player

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.snxz.vplay.VPlayApplication
import com.snxz.vplay.data.VideoLibraryUtils
import com.snxz.vplay.gl.CameraController
import com.snxz.vplay.gl.VrGlSurfaceView
import com.snxz.vplay.model.OrientationLockMode
import com.snxz.vplay.model.PlayerMode
import com.snxz.vplay.player.VideoPlayerViewModel
import com.snxz.vplay.sensor.GyroTracker
import com.snxz.vplay.ui.theme.VPlayTheme
import kotlin.math.roundToInt

@Composable
fun PlayerScreen(
    viewModel: VideoPlayerViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val settings by viewModel.settings.collectAsState()
    val playbackState by viewModel.playbackState.collectAsState()
    val playlist by viewModel.playlist.collectAsState()
    val currentIndex by viewModel.currentIndex.collectAsState()
    val currentVideo by viewModel.currentVideo.collectAsState()
    val isUiLocked by viewModel.isUiLocked.collectAsState()
    val orientationLock by viewModel.orientationLock.collectAsState()
    val gyroEnabled by viewModel.gyroEnabled.collectAsState()
    val hudVisible by viewModel.hudVisible.collectAsState()
    val fovDisplayDeg by viewModel.fovDisplayDeg.collectAsState()
    val seekFeedback by viewModel.seekFeedback.collectAsState()
    val portraitScaleMode by viewModel.portraitScaleMode.collectAsState()
    val resumedFromMs by viewModel.resumedFromMs.collectAsState()

    val cameraController = remember { CameraController() }
    val gyroTracker = remember(context, cameraController) {
        GyroTracker(context, cameraController)
    }
    var glSurfaceViewRef by remember { mutableStateOf<VrGlSurfaceView?>(null) }
    var glError by remember { mutableStateOf<String?>(null) }

    val handleExit = {
        viewModel.closePlayer()
        onBack()
    }

    DisposableEffect(activity) {
        onDispose {
            if (activity?.isChangingConfigurations != true) {
                viewModel.closePlayer()
            }
        }
    }

    LaunchedEffect(Unit) {
        VPlayApplication.clearThumbnailMemoryCache(context)
    }

    BackHandler(onBack = {
        if (isUiLocked) {
            viewModel.setUiLocked(false)
        } else {
            handleExit()
        }
    })

    // Immersive fullscreen + keep screen on
    DisposableEffect(activity, view) {
        val window = activity?.window
        val insetsController = window?.let { WindowCompat.getInsetsController(it, view) }
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        insetsController?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insetsController?.hide(WindowInsetsCompat.Type.systemBars())

        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            insetsController?.show(WindowInsetsCompat.Type.systemBars())
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // Orientation lock sync
    LaunchedEffect(orientationLock, activity) {
        activity?.requestedOrientation = when (orientationLock) {
            OrientationLockMode.AUTO -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            OrientationLockMode.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            OrientationLockMode.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        }
    }

    // Gyroscope lifecycle sync
    LaunchedEffect(gyroEnabled, settings.playerMode, settings.viewMode) {
        gyroTracker.viewMode = settings.viewMode
        if (gyroEnabled && settings.playerMode == PlayerMode.VR) {
            gyroTracker.start()
        } else {
            gyroTracker.stop()
        }
    }

    DisposableEffect(gyroTracker) {
        onDispose {
            gyroTracker.stop()
        }
    }

    // Clear ExoPlayer video surface cleanly when switching VR <-> Portrait
    DisposableEffect(settings.playerMode) {
        onDispose {
            viewModel.exoController.clearVideoSurface()
        }
    }

    // Lifecycle pause/resume for GL thread, gyro, and playback
    DisposableEffect(lifecycleOwner, glSurfaceViewRef, gyroEnabled, settings.playerMode) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    viewModel.saveCurrentProgressSync()
                    viewModel.exoController.pause()
                    glSurfaceViewRef?.onPause()
                    gyroTracker.stop()
                }
                Lifecycle.Event.ON_RESUME -> {
                    glSurfaceViewRef?.onResume()
                    if (gyroEnabled && settings.playerMode == PlayerMode.VR) {
                        gyroTracker.start()
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    VPlayTheme(forceDark = true) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            if (settings.playerMode == PlayerMode.VR) {
                AndroidView(
                    factory = { ctx ->
                        VrGlSurfaceView(
                            context = ctx,
                            cameraController = cameraController,
                            onSurfaceReady = { surface ->
                                glError = null
                                viewModel.exoController.setVideoSurface(surface)
                            },
                            onRenderError = { msg ->
                                glError = msg
                            }
                        ).apply {
                            onSingleTap = { viewModel.toggleHud() }
                            onDoubleTapSeek = { delta -> viewModel.seekByWithFeedback(delta) }
                            onDoubleTapCenter = { viewModel.exoController.togglePlayPause() }
                            onFovChanged = { fov -> viewModel.notifyFovChanged(fov) }
                            onUserDragStarted = { gyroTracker.isPausedByUserInteraction = true }
                            onUserDragEnded = {
                                gyroTracker.isPausedByUserInteraction = false
                                gyroTracker.resetReference()
                            }
                            gyroTracker.onPoseUpdated = { scheduleVsyncRender() }
                            glSurfaceViewRef = this
                        }
                    },
                    update = { glView ->
                        glView.isUiLocked = isUiLocked
                        glView.setGyroActive(gyroEnabled)
                        glView.updateVideoFrameRate(playbackState.videoFrameRate)
                        glView.updateSettings(
                            viewMode = settings.viewMode,
                            isSbs = settings.isSbs,
                            sbsFormat = settings.sbsFormat,
                            invertStereo = settings.invertStereo,
                            videoWidth = playbackState.videoWidth,
                            videoHeight = playbackState.videoHeight,
                            sharpness = settings.sharpness,
                            vividColor = settings.vividColor
                        )
                    },
                    onRelease = { glView ->
                        if (glSurfaceViewRef === glView) {
                            glSurfaceViewRef = null
                        }
                        viewModel.exoController.clearVideoSurface()
                        glView.releaseRenderer()
                    },
                    modifier = Modifier.fillMaxSize()
                )

                VrPlayerOverlay(
                    visible = hudVisible && !isUiLocked,
                    video = currentVideo,
                    playbackState = playbackState,
                    positionStateFlow = viewModel.positionState,
                    settings = settings,
                    gyroEnabled = gyroEnabled,
                    gyroAvailable = gyroTracker.isAvailable,
                    orientationLock = orientationLock,
                    hasPrevious = currentIndex > 0,
                    hasNext = currentIndex in 0 until (playlist.size - 1),
                    onBack = handleExit,
                    onInteract = { viewModel.showHud() },
                    onTogglePlayPause = { viewModel.exoController.togglePlayPause() },
                    onSeekTo = { viewModel.seekTo(it) },
                    onSeekBy = { viewModel.seekByWithFeedback(it) },
                    onPlayPrevious = { viewModel.playPrevious() },
                    onPlayNext = { viewModel.playNext() },
                    onRecenter = {
                        glSurfaceViewRef?.recenterView() ?: cameraController.recenter()
                        gyroTracker.resetReference()
                    },
                    onLockUi = { viewModel.setUiLocked(true) },
                    onViewModeChange = { viewModel.setViewMode(it) },
                    onToggleSbs = { viewModel.toggleSbs() },
                    onToggleSbsFormat = { viewModel.toggleSbsFormat() },
                    onToggleInvertStereo = { viewModel.toggleInvertStereo() },
                    onToggleGyro = { viewModel.toggleGyro() },
                    onCycleOrientationLock = { viewModel.cycleOrientationLock() },
                    onOrientationLockChange = { viewModel.setOrientationLock(it) },
                    onPlaybackSpeedChange = { viewModel.setPlaybackSpeed(it) },
                    onCycleDecoderMode = { viewModel.cycleDecoderMode() },
                    onDecoderModeChange = { viewModel.setDecoderMode(it) },
                    onSharpnessChange = { viewModel.setSharpness(it) },
                    onVividColorChange = { viewModel.setVividColor(it) },
                    onVolumeChange = { viewModel.exoController.setVolume(it) },
                    onToggleMute = { viewModel.exoController.toggleMute() },
                    onSwitchToPortraitMode = { viewModel.setPlayerMode(PlayerMode.PORTRAIT) }
                )
            } else {
                PortraitPlayerView(
                    exoController = viewModel.exoController,
                    video = currentVideo,
                    playbackState = playbackState,
                    positionStateFlow = viewModel.positionState,
                    scaleMode = portraitScaleMode,
                    sharpness = settings.sharpness,
                    vividColor = settings.vividColor,
                    hudVisible = hudVisible,
                    isUiLocked = isUiLocked,
                    currentIndex = currentIndex,
                    playlistSize = playlist.size,
                    onBack = handleExit,
                    onInteract = { viewModel.showHud() },
                    onToggleHud = { viewModel.toggleHud() },
                    onCycleScaleMode = { viewModel.cyclePortraitScaleMode() },
                    onPlayNext = { viewModel.playNext() },
                    onPlayPrevious = { viewModel.playPrevious() },
                    onTogglePlayPause = { viewModel.exoController.togglePlayPause() },
                    onSeekTo = { viewModel.seekTo(it) },
                    onToggleMute = { viewModel.exoController.toggleMute() },
                    onSwitchToVrMode = { viewModel.setPlayerMode(PlayerMode.VR) },
                    onLockUi = { viewModel.setUiLocked(true) },
                    onRenderError = { msg -> glError = msg }
                )
            }

            // Buffering indicator
            if (playbackState.isBuffering && playbackState.errorMessage == null) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            // Double-tap seek feedback pill
            AnimatedVisibility(
                visible = seekFeedback != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(
                    if ((seekFeedback?.deltaSec ?: 0) < 0) Alignment.CenterStart else Alignment.CenterEnd
                )
            ) {
                val delta = seekFeedback?.deltaSec ?: 0
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.88f),
                    modifier = Modifier.padding(horizontal = 36.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = if (delta < 0) Icons.Rounded.FastRewind else Icons.Rounded.FastForward,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            text = if (delta < 0) "${delta}s" else "+${delta}s",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            // Live pinch FOV indicator
            AnimatedVisibility(
                visible = fovDisplayDeg != null && settings.playerMode == PlayerMode.VR,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 72.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)
                ) {
                    Text(
                        text = "FOV ${fovDisplayDeg?.roundToInt() ?: 75}°",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }

            // Non-intrusive resume notice
            AnimatedVisibility(
                visible = resumedFromMs != null && !isUiLocked,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 64.dp)
            ) {
                ElevatedCard(shape = RoundedCornerShape(20.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
                    ) {
                        Text(
                            text = "Resumed from ${VideoLibraryUtils.formatDuration(resumedFromMs ?: 0L)}",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        TextButton(onClick = { viewModel.startOver() }) {
                            Text("Start Over")
                        }
                    }
                }
            }

            // Unlock button when UI is locked
            if (isUiLocked) {
                FilledTonalIconButton(
                    onClick = { viewModel.setUiLocked(false) },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .displayCutoutPadding()
                        .padding(16.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LockOpen,
                        contentDescription = "Unlock Controls"
                    )
                }
            }

            // Playback or GL error overlay
            val activeError = glError ?: playbackState.errorMessage
            if (activeError != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.82f))
                        .padding(24.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = "Playback Error",
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White
                        )
                        Text(
                            text = activeError,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.8f),
                            textAlign = TextAlign.Center
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TextButton(onClick = handleExit) {
                                Text("Back")
                            }
                            if (glError == null && !playbackState.isUsingSoftwareDecoder) {
                                FilledTonalButton(onClick = {
                                    viewModel.retryWithSoftwareDecoder()
                                }) {
                                    Text("Use SW Decoder")
                                }
                            }
                            Button(onClick = {
                                glError = null
                                viewModel.retry()
                            }) {
                                Text("Retry")
                            }
                        }
                    }
                }
            }
        }
    }
}
