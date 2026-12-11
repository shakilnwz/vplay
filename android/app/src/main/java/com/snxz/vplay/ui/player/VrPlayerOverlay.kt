package com.snxz.vplay.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.StayCurrentPortrait
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.snxz.vplay.data.VideoItem
import com.snxz.vplay.data.VideoLibraryUtils
import com.snxz.vplay.model.DecoderMode
import com.snxz.vplay.model.OrientationLockMode
import com.snxz.vplay.model.PlayerMode
import com.snxz.vplay.model.PlayerSettings
import com.snxz.vplay.model.SbsFormat
import com.snxz.vplay.model.SharpnessPreset
import com.snxz.vplay.model.ViewMode
import com.snxz.vplay.player.PlaybackUiState

private val PLAYBACK_SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VrPlayerOverlay(
    visible: Boolean,
    video: VideoItem?,
    playbackState: PlaybackUiState,
    settings: PlayerSettings,
    gyroEnabled: Boolean,
    gyroAvailable: Boolean,
    orientationLock: OrientationLockMode,
    hasPrevious: Boolean,
    hasNext: Boolean,
    onBack: () -> Unit,
    onInteract: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onPlayPrevious: () -> Unit,
    onPlayNext: () -> Unit,
    onRecenter: () -> Unit,
    onLockUi: () -> Unit,
    onViewModeChange: (ViewMode) -> Unit,
    onToggleSbs: () -> Unit,
    onToggleSbsFormat: () -> Unit,
    onToggleInvertStereo: () -> Unit,
    onToggleGyro: () -> Unit,
    onCycleOrientationLock: () -> Unit,
    onOrientationLockChange: (OrientationLockMode) -> Unit,
    onPlaybackSpeedChange: (Float) -> Unit,
    onCycleDecoderMode: () -> Unit,
    onDecoderModeChange: (DecoderMode) -> Unit,
    onSharpnessChange: (Float) -> Unit,
    onVividColorChange: (Boolean) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    onSwitchToPortraitMode: () -> Unit
) {
    var showSettingsSheet by remember { mutableStateOf(false) }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.fillMaxSize()
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Top bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent)
                        )
                    )
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 6.dp)
                ) {
                    Text(
                        text = video?.title ?: "VPlay",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee()
                    )
                    val modeText = buildString {
                        append(settings.viewMode.shortLabel)
                        if (settings.isSbs) {
                            append(" • SBS ")
                            append(settings.sbsFormat.shortLabel)
                            if (settings.invertStereo) append(" (Swapped)")
                        } else {
                            append(" • Mono")
                        }
                        if (playbackState.activeDecoderName != null) {
                            append(if (playbackState.isUsingSoftwareDecoder) " • SW" else " • HW")
                        }
                    }
                    Text(
                        text = modeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.75f)
                    )
                }

                FilledTonalIconButton(
                    onClick = {
                        onInteract()
                        onSwitchToPortraitMode()
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.StayCurrentPortrait,
                        contentDescription = "Switch to Portrait Mode"
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                FilledTonalIconButton(
                    onClick = {
                        onInteract()
                        onRecenter()
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MyLocation,
                        contentDescription = "Recenter View"
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                FilledTonalIconButton(onClick = onLockUi) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = "Lock Controls"
                    )
                }
            }

            // Bottom floating Material You deck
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
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    // Scrubber
                    var isScrubbing by remember { mutableStateOf(false) }
                    var scrubFraction by remember { mutableFloatStateOf(0f) }

                    val durationMs = playbackState.durationMs.coerceAtLeast(0L)
                    val displayPosMs = if (isScrubbing && durationMs > 0L) {
                        (scrubFraction * durationMs).toLong()
                    } else {
                        playbackState.positionMs
                    }
                    val sliderValue = if (isScrubbing) {
                        scrubFraction
                    } else if (durationMs > 0L) {
                        (playbackState.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = VideoLibraryUtils.formatDuration(displayPosMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Slider(
                            value = sliderValue,
                            onValueChange = { frac ->
                                isScrubbing = true
                                scrubFraction = frac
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

                    // Transport row
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        IconButton(
                            onClick = {
                                onInteract()
                                onPlayPrevious()
                            },
                            enabled = hasPrevious
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = "Previous Video"
                            )
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        IconButton(
                            onClick = {
                                onInteract()
                                onSeekBy(-15_000L)
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FastRewind,
                                contentDescription = "Rewind 15s"
                            )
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
                            modifier = Modifier.size(54.dp)
                        ) {
                            Icon(
                                imageVector = if (playbackState.isPlaying) {
                                    Icons.Rounded.Pause
                                } else {
                                    Icons.Rounded.PlayArrow
                                },
                                contentDescription = if (playbackState.isPlaying) "Pause" else "Play",
                                modifier = Modifier.size(30.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        IconButton(
                            onClick = {
                                onInteract()
                                onSeekBy(15_000L)
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FastForward,
                                contentDescription = "Forward 15s"
                            )
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        IconButton(
                            onClick = {
                                onInteract()
                                onPlayNext()
                            },
                            enabled = hasNext
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = "Next Video"
                            )
                        }
                    }

                    // Scrollable Material 3 quick-control chips
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        ViewMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.viewMode == mode,
                                onClick = {
                                    onInteract()
                                    onViewModeChange(mode)
                                },
                                label = { Text(mode.shortLabel) }
                            )
                        }

                        FilterChip(
                            selected = settings.isSbs,
                            onClick = {
                                onInteract()
                                onToggleSbs()
                            },
                            label = { Text(if (settings.isSbs) "SBS On" else "Mono") }
                        )

                        if (settings.isSbs) {
                            FilterChip(
                                selected = settings.sbsFormat == SbsFormat.VERTICAL,
                                onClick = {
                                    onInteract()
                                    onToggleSbsFormat()
                                },
                                label = {
                                    Text(if (settings.sbsFormat == SbsFormat.HORIZONTAL) "L/R" else "T/B")
                                }
                            )

                            FilterChip(
                                selected = settings.invertStereo,
                                onClick = {
                                    onInteract()
                                    onToggleInvertStereo()
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.SwapHoriz,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = { Text("Swap") }
                            )
                        }

                        if (gyroAvailable) {
                            FilterChip(
                                selected = gyroEnabled,
                                onClick = {
                                    onInteract()
                                    onToggleGyro()
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Explore,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = { Text("Gyro") }
                            )
                        }

                        FilterChip(
                            selected = settings.playbackSpeed != 1.0f,
                            onClick = {
                                onInteract()
                                showSettingsSheet = true
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Speed,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text("${settings.playbackSpeed}x") }
                        )

                        FilterChip(
                            selected = orientationLock != OrientationLockMode.AUTO,
                            onClick = {
                                onInteract()
                                onCycleOrientationLock()
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.ScreenRotation,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text(orientationLock.label) }
                        )

                        FilterChip(
                            selected = settings.decoderMode != DecoderMode.AUTO || playbackState.autoFallbackActive,
                            onClick = {
                                onInteract()
                                onCycleDecoderMode()
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Memory,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                val label = if (settings.decoderMode == DecoderMode.AUTO && playbackState.autoFallbackActive) {
                                    "Auto (SW)"
                                } else {
                                    settings.decoderMode.shortLabel
                                }
                                Text(label)
                            }
                        )

                        FilterChip(
                            selected = false,
                            onClick = {
                                onInteract()
                                showSettingsSheet = true
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text("Options") }
                        )
                    }
                }
            }
        }
    }

    if (showSettingsSheet) {
        VrOptionsBottomSheet(
            settings = settings,
            playbackState = playbackState,
            gyroEnabled = gyroEnabled,
            gyroAvailable = gyroAvailable,
            orientationLock = orientationLock,
            onViewModeChange = onViewModeChange,
            onToggleSbs = onToggleSbs,
            onToggleSbsFormat = onToggleSbsFormat,
            onToggleInvertStereo = onToggleInvertStereo,
            onToggleGyro = onToggleGyro,
            onOrientationLockChange = onOrientationLockChange,
            onPlaybackSpeedChange = onPlaybackSpeedChange,
            onDecoderModeChange = onDecoderModeChange,
            onSharpnessChange = onSharpnessChange,
            onVividColorChange = onVividColorChange,
            onVolumeChange = onVolumeChange,
            onToggleMute = onToggleMute,
            onRecenter = onRecenter,
            onSwitchToPortraitMode = {
                showSettingsSheet = false
                onSwitchToPortraitMode()
            },
            onDismiss = { showSettingsSheet = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun VrOptionsBottomSheet(
    settings: PlayerSettings,
    playbackState: PlaybackUiState,
    gyroEnabled: Boolean,
    gyroAvailable: Boolean,
    orientationLock: OrientationLockMode,
    onViewModeChange: (ViewMode) -> Unit,
    onToggleSbs: () -> Unit,
    onToggleSbsFormat: () -> Unit,
    onToggleInvertStereo: () -> Unit,
    onToggleGyro: () -> Unit,
    onOrientationLockChange: (OrientationLockMode) -> Unit,
    onPlaybackSpeedChange: (Float) -> Unit,
    onDecoderModeChange: (DecoderMode) -> Unit,
    onSharpnessChange: (Float) -> Unit,
    onVividColorChange: (Boolean) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    onRecenter: () -> Unit,
    onSwitchToPortraitMode: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "VR & Playback Controls",
                    style = MaterialTheme.typography.titleLarge
                )
                TextButton(onClick = {
                    onRecenter()
                    onDismiss()
                }) {
                    Icon(
                        imageVector = Icons.Rounded.CenterFocusStrong,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Reset View")
                }
            }

            // Projection
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Projection",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    ViewMode.entries.forEachIndexed { index, mode ->
                        SegmentedButton(
                            selected = settings.viewMode == mode,
                            onClick = { onViewModeChange(mode) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = ViewMode.entries.size
                            )
                        ) {
                            Text(mode.label)
                        }
                    }
                }
            }

            // Stereoscopic SBS
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Stereoscopic Format",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = settings.isSbs,
                        onClick = onToggleSbs,
                        label = { Text(if (settings.isSbs) "SBS Enabled" else "Mono 2D") }
                    )
                    if (settings.isSbs) {
                        FilterChip(
                            selected = settings.sbsFormat == SbsFormat.HORIZONTAL,
                            onClick = {
                                if (settings.sbsFormat != SbsFormat.HORIZONTAL) onToggleSbsFormat()
                            },
                            label = { Text("Horizontal (L/R)") }
                        )
                        FilterChip(
                            selected = settings.sbsFormat == SbsFormat.VERTICAL,
                            onClick = {
                                if (settings.sbsFormat != SbsFormat.VERTICAL) onToggleSbsFormat()
                            },
                            label = { Text("Vertical (T/B)") }
                        )
                        FilterChip(
                            selected = settings.invertStereo,
                            onClick = onToggleInvertStereo,
                            label = { Text("Swap Eyes") }
                        )
                    }
                }
            }

            // Volume
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Volume",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (playbackState.isMuted) "Muted" else "${(playbackState.volume * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    IconButton(onClick = onToggleMute) {
                        Icon(
                            imageVector = if (playbackState.isMuted) {
                                Icons.AutoMirrored.Rounded.VolumeOff
                            } else {
                                Icons.AutoMirrored.Rounded.VolumeUp
                            },
                            contentDescription = "Mute"
                        )
                    }
                    Slider(
                        value = playbackState.volume,
                        onValueChange = onVolumeChange,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Speed
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Playback Speed",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PLAYBACK_SPEEDS.forEach { speed ->
                        FilterChip(
                            selected = settings.playbackSpeed == speed,
                            onClick = { onPlaybackSpeedChange(speed) },
                            label = { Text("${speed}x") }
                        )
                    }
                }
            }

            // Video Decoder
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Video Decoder",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (playbackState.activeDecoderName != null) {
                        Text(
                            text = playbackState.activeDecoderName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    DecoderMode.entries.forEachIndexed { index, mode ->
                        SegmentedButton(
                            selected = settings.decoderMode == mode,
                            onClick = { onDecoderModeChange(mode) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = DecoderMode.entries.size
                            )
                        ) {
                            Text(mode.shortLabel)
                        }
                    }
                }
            }

            // Visual Quality (Sharpness & Vivid Color)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Visual Quality",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val activePreset = SharpnessPreset.fromAmount(settings.sharpness)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SharpnessPreset.entries.forEachIndexed { index, preset ->
                        SegmentedButton(
                            selected = activePreset == preset,
                            onClick = { onSharpnessChange(preset.amount) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = SharpnessPreset.entries.size
                            )
                        ) {
                            Text("Sharp: ${preset.label}")
                        }
                    }
                }
                FilterChip(
                    selected = settings.vividColor,
                    onClick = { onVividColorChange(!settings.vividColor) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text("Vivid Color") }
                )
            }

            HorizontalDivider()

            // Sensors & Screen Orientation
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Orientation & Sensors",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (gyroAvailable) {
                        FilterChip(
                            selected = gyroEnabled,
                            onClick = onToggleGyro,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Explore,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text(if (gyroEnabled) "Gyro On" else "Gyro Off") }
                        )
                    }
                    OrientationLockMode.entries.forEach { lock ->
                        FilterChip(
                            selected = orientationLock == lock,
                            onClick = { onOrientationLockChange(lock) },
                            label = { Text(lock.label) }
                        )
                    }
                    FilterChip(
                        selected = false,
                        onClick = onSwitchToPortraitMode,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.ViewInAr,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text(PlayerMode.PORTRAIT.label) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}
