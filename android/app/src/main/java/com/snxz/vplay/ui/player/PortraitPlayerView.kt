package com.snxz.vplay.ui.player

import android.view.TextureView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Vrpano
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.snxz.vplay.data.VideoItem
import com.snxz.vplay.data.VideoLibraryUtils
import com.snxz.vplay.model.PortraitScaleMode
import com.snxz.vplay.player.ExoPlayerController
import com.snxz.vplay.player.PlaybackUiState
import kotlin.math.abs
import kotlin.math.hypot

@Composable
fun PortraitPlayerView(
    exoController: ExoPlayerController,
    video: VideoItem?,
    playbackState: PlaybackUiState,
    scaleMode: PortraitScaleMode,
    hudVisible: Boolean,
    isUiLocked: Boolean,
    currentIndex: Int,
    playlistSize: Int,
    onBack: () -> Unit,
    onInteract: () -> Unit,
    onToggleHud: () -> Unit,
    onCycleScaleMode: () -> Unit,
    onPlayNext: () -> Unit,
    onPlayPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleMute: () -> Unit,
    onSwitchToVrMode: () -> Unit,
    onLockUi: () -> Unit
) {
    var scale by remember(video?.id) { mutableFloatStateOf(1f) }
    var offsetX by remember(video?.id) { mutableFloatStateOf(0f) }
    var offsetY by remember(video?.id) { mutableFloatStateOf(0f) }

    LaunchedEffect(scaleMode) {
        when (scaleMode) {
            PortraitScaleMode.FIT_HEIGHT -> {
                scale = 1f
                offsetX = 0f
                offsetY = 0f
            }
            PortraitScaleMode.FIT_SCREEN -> {
                scale = 1f
                offsetX = 0f
                offsetY = 0f
            }
            PortraitScaleMode.CENTER_FOCUS -> {
                offsetX = 0f
                offsetY = 0f
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            exoController.clearVideoSurface()
        }
    }

    val hasNext = currentIndex in 0 until (playlistSize - 1)
    val hasPrev = currentIndex > 0

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val density = LocalDensity.current
        val containerWpx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val containerHpx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val videoAspect = playbackState.aspectRatio.coerceIn(0.25f, 4f)
        val containerAspect = containerWpx / containerHpx

        val (baseWpx, baseHpx) = when (scaleMode) {
            PortraitScaleMode.FIT_HEIGHT, PortraitScaleMode.CENTER_FOCUS -> {
                val h = containerHpx
                val w = h * videoAspect
                w to h
            }
            PortraitScaleMode.FIT_SCREEN -> {
                if (videoAspect > containerAspect) {
                    containerWpx to (containerWpx / videoAspect)
                } else {
                    (containerHpx * videoAspect) to containerHpx
                }
            }
        }

        val maxPanX = ((baseWpx * scale - containerWpx) / 2f).coerceAtLeast(0f)
        val maxPanY = ((baseHpx * scale - containerHpx) / 2f).coerceAtLeast(0f)

        val displayWdp = with(density) { baseWpx.toDp() }
        val displayHdp = with(density) { baseHpx.toDp() }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(isUiLocked) {
                    detectTapGestures(
                        onTap = { onToggleHud() },
                        onDoubleTap = {
                            if (!isUiLocked) {
                                onCycleScaleMode()
                            }
                        }
                    )
                }
                .pointerInput(
                    isUiLocked,
                    hasPrev,
                    hasNext,
                    maxPanX,
                    maxPanY
                ) {
                    val touchSlop = viewConfiguration.touchSlop
                    val swipeThresholdPx = 110f

                    awaitEachGesture {
                        val firstDown = awaitFirstDown(requireUnconsumed = false)
                        if (isUiLocked) return@awaitEachGesture

                        var totalDx = 0f
                        var totalDy = 0f
                        var isHorizontalPan = false
                        var isMultiTouch = false
                        var gestureDecided = false

                        while (true) {
                            val event = awaitPointerEvent()
                            val pressedCount = event.changes.count { it.pressed }
                            if (pressedCount == 0) break

                            if (pressedCount >= 2) {
                                isMultiTouch = true
                                gestureDecided = true
                                val zoom = event.calculateZoom()
                                val pan = event.calculatePan()

                                val newScale = (scale * zoom).coerceIn(1f, 4f)
                                val newMaxX = ((baseWpx * newScale - containerWpx) / 2f).coerceAtLeast(0f)
                                val newMaxY = ((baseHpx * newScale - containerHpx) / 2f).coerceAtLeast(0f)

                                scale = newScale
                                offsetX = (offsetX + pan.x).coerceIn(-newMaxX, newMaxX)
                                offsetY = (offsetY + pan.y).coerceIn(-newMaxY, newMaxY)
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                                onInteract()
                            } else if (!isMultiTouch) {
                                val change = event.changes.firstOrNull() ?: break
                                val dx = change.position.x - change.previousPosition.x
                                val dy = change.position.y - change.previousPosition.y
                                totalDx += dx
                                totalDy += dy

                                if (!gestureDecided && hypot(totalDx, totalDy) > touchSlop) {
                                    gestureDecided = true
                                    isHorizontalPan = abs(totalDx) > abs(totalDy) && maxPanX > 4f
                                }

                                if (gestureDecided) {
                                    if (isHorizontalPan || scale > 1.02f) {
                                        offsetX = (offsetX + dx).coerceIn(-maxPanX, maxPanX)
                                        if (scale > 1.02f) {
                                            offsetY = (offsetY + dy).coerceIn(-maxPanY, maxPanY)
                                        }
                                        if (change.positionChanged()) change.consume()
                                        onInteract()
                                    } else {
                                        // Vertical swipe gesture for next/previous video
                                        if (change.positionChanged()) change.consume()
                                    }
                                }
                            }
                        }

                        if (!isMultiTouch && !isHorizontalPan && gestureDecided) {
                            val nearHorizontalCenter = abs(offsetX) < 32f || scale <= 1.02f
                            if (nearHorizontalCenter && abs(totalDy) > swipeThresholdPx && abs(totalDy) > abs(totalDx)) {
                                if (totalDy < 0f && hasNext) {
                                    onPlayNext()
                                } else if (totalDy > 0f && hasPrev) {
                                    onPlayPrevious()
                                }
                            }
                        }
                    }
                }
        ) {
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).also { tv ->
                        exoController.setVideoTextureView(tv)
                    }
                },
                onRelease = {
                    exoController.clearVideoSurface()
                },
                modifier = Modifier
                    .width(displayWdp)
                    .height(displayHdp)
                    .graphicsLayer {
                        translationX = offsetX
                        translationY = offsetY
                        scaleX = scale
                        scaleY = scale
                    }
            )
        }

        // Video counter & zoom pill
        if (!isUiLocked && playlistSize > 0) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .padding(16.dp)
            ) {
                if (scale > 1.05f) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.Black.copy(alpha = 0.6f)
                    ) {
                        Text(
                            text = "${(scale * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                if (playlistSize > 1) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.Black.copy(alpha = 0.6f)
                    ) {
                        Text(
                            text = "${currentIndex + 1} / $playlistSize",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        // Swipe up/down hint arrows when multiple videos exist
        if (playlistSize > 1 && hudVisible && !isUiLocked) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 14.dp)
            ) {
                if (hasPrev) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color.Black.copy(alpha = 0.45f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowUp,
                            contentDescription = "Swipe down for previous",
                            tint = Color.White.copy(alpha = 0.8f),
                            modifier = Modifier.padding(6.dp)
                        )
                    }
                }
                if (hasNext) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color.Black.copy(alpha = 0.45f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Swipe up for next",
                            tint = Color.White.copy(alpha = 0.8f),
                            modifier = Modifier.padding(6.dp)
                        )
                    }
                }
            }
        }

        // Portrait HUD overlay
        AnimatedVisibility(
            visible = hudVisible && !isUiLocked,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopStart)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                            )
                        )
                        .statusBarsPadding()
                        .displayCutoutPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White
                        )
                    }
                    Text(
                        text = video?.title ?: "Portrait Player",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f),
                    tonalElevation = 6.dp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .displayCutoutPadding()
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        var isScrubbing by remember { mutableStateOf(false) }
                        var scrubFraction by remember { mutableFloatStateOf(0f) }

                        val durationMs = playbackState.durationMs.coerceAtLeast(0L)
                        val displayPos = if (isScrubbing && durationMs > 0L) {
                            (scrubFraction * durationMs).toLong()
                        } else {
                            playbackState.positionMs
                        }
                        val sliderVal = if (isScrubbing) {
                            scrubFraction
                        } else if (durationMs > 0L) {
                            (playbackState.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                        } else {
                            0f
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = VideoLibraryUtils.formatDuration(displayPos),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Slider(
                                value = sliderVal,
                                onValueChange = {
                                    isScrubbing = true
                                    scrubFraction = it
                                    onInteract()
                                },
                                onValueChangeFinished = {
                                    if (durationMs > 0L) {
                                        onSeekTo((scrubFraction * durationMs).toLong())
                                    }
                                    isScrubbing = false
                                    onInteract()
                                },
                                enabled = durationMs > 0L,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = VideoLibraryUtils.formatDuration(durationMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            FilledTonalIconButton(onClick = {
                                onInteract()
                                onToggleMute()
                            }) {
                                Icon(
                                    imageVector = if (playbackState.isMuted) {
                                        Icons.AutoMirrored.Rounded.VolumeOff
                                    } else {
                                        Icons.AutoMirrored.Rounded.VolumeUp
                                    },
                                    contentDescription = "Mute"
                                )
                            }

                            Spacer(modifier = Modifier.width(10.dp))

                            FilledTonalIconButton(onClick = {
                                onInteract()
                                onCycleScaleMode()
                            }) {
                                val icon = when (scaleMode) {
                                    PortraitScaleMode.FIT_HEIGHT -> Icons.Rounded.AspectRatio
                                    PortraitScaleMode.FIT_SCREEN -> Icons.Rounded.FitScreen
                                    PortraitScaleMode.CENTER_FOCUS -> Icons.Rounded.CropFree
                                }
                                Icon(imageVector = icon, contentDescription = scaleMode.label)
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            FilledIconButton(
                                onClick = {
                                    onInteract()
                                    onTogglePlayPause()
                                },
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier.size(52.dp)
                            ) {
                                Icon(
                                    imageVector = if (playbackState.isPlaying) {
                                        Icons.Rounded.Pause
                                    } else {
                                        Icons.Rounded.PlayArrow
                                    },
                                    contentDescription = "Play/Pause",
                                    modifier = Modifier.size(28.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            FilledTonalIconButton(onClick = {
                                onInteract()
                                onSwitchToVrMode()
                            }) {
                                Icon(
                                    imageVector = Icons.Rounded.Vrpano,
                                    contentDescription = "Switch to VR Mode"
                                )
                            }

                            Spacer(modifier = Modifier.width(10.dp))

                            FilledTonalIconButton(onClick = onLockUi) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = "Lock UI"
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
