package com.snxz.vplay.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.StayCurrentPortrait
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Vrpano
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.snxz.vplay.model.DecoderMode
import com.snxz.vplay.model.PlayerMode
import com.snxz.vplay.model.PlayerSettings
import com.snxz.vplay.model.SbsFormat
import com.snxz.vplay.model.SharpnessPreset
import com.snxz.vplay.model.ViewMode

private val SPEED_OPTIONS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: PlayerSettings,
    hasAllFilesAccess: Boolean,
    onBack: () -> Unit,
    onShowHiddenFilesChange: (Boolean) -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onPlayerModeChange: (PlayerMode) -> Unit,
    onViewModeChange: (ViewMode) -> Unit,
    onSbsChange: (Boolean) -> Unit,
    onSbsFormatChange: (SbsFormat) -> Unit,
    onInvertStereoChange: (Boolean) -> Unit,
    onPlaybackSpeedChange: (Float) -> Unit,
    onDecoderModeChange: (DecoderMode) -> Unit,
    onSharpnessChange: (Float) -> Unit,
    onVividColorChange: (Boolean) -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                title = { Text("Settings") }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            item {
                SectionLabel("Library")
                Spacer(modifier = Modifier.height(8.dp))
                ElevatedCard(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ListItem(
                        headlineContent = { Text("Show hidden files") },
                        supportingContent = {
                            val sub = if (settings.showHiddenFiles && hasAllFilesAccess) {
                                "Scanning dot-prefixed (.) files, hidden folders, and .nomedia folders across storage"
                            } else {
                                "Include dot-prefixed (.) files, hidden folders, and .nomedia directories in Library and SAF folders"
                            }
                            Text(sub)
                        },
                        leadingContent = {
                            Icon(
                                imageVector = if (settings.showHiddenFiles) {
                                    Icons.Rounded.Visibility
                                } else {
                                    Icons.Rounded.VisibilityOff
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        trailingContent = {
                            Switch(
                                checked = settings.showHiddenFiles,
                                onCheckedChange = onShowHiddenFilesChange
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable {
                            onShowHiddenFilesChange(!settings.showHiddenFiles)
                        }
                    )

                    if (settings.showHiddenFiles && !hasAllFilesAccess) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, bottom = 14.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FolderOpen,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "All files access is required on Android 11+ to read hidden (.) and .nomedia folders.",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                FilledTonalButton(onClick = onRequestAllFilesAccess) {
                                    Text("Grant")
                                }
                            }
                        }
                    }
                }
            }

            item {
                SectionLabel("Playback Defaults")
                Spacer(modifier = Modifier.height(8.dp))
                ElevatedCard(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Player Mode",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                PlayerMode.entries.forEachIndexed { index, mode ->
                                    SegmentedButton(
                                        selected = settings.playerMode == mode,
                                        onClick = { onPlayerModeChange(mode) },
                                        shape = SegmentedButtonDefaults.itemShape(
                                            index = index,
                                            count = PlayerMode.entries.size
                                        ),
                                        icon = {
                                            Icon(
                                                imageVector = if (mode == PlayerMode.VR) {
                                                    Icons.Rounded.Vrpano
                                                } else {
                                                    Icons.Rounded.StayCurrentPortrait
                                                },
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    ) {
                                        Text(mode.label)
                                    }
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "VR Projection",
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

                        HorizontalDivider()

                        ListItem(
                            headlineContent = { Text("Stereoscopic 3D (SBS)") },
                            supportingContent = { Text("Enable side-by-side or top-bottom VR flattening") },
                            trailingContent = {
                                Switch(
                                    checked = settings.isSbs,
                                    onCheckedChange = onSbsChange
                                )
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSbsChange(!settings.isSbs) }
                        )

                        if (settings.isSbs) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "SBS Layout",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    SbsFormat.entries.forEach { format ->
                                        FilterChip(
                                            selected = settings.sbsFormat == format,
                                            onClick = { onSbsFormatChange(format) },
                                            label = { Text(format.label) }
                                        )
                                    }
                                    FilterChip(
                                        selected = settings.invertStereo,
                                        onClick = { onInvertStereoChange(!settings.invertStereo) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.SwapHoriz,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        label = { Text("Swap Eyes") }
                                    )
                                }
                            }
                        }

                        HorizontalDivider()

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Default Playback Speed",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SPEED_OPTIONS.forEach { speed ->
                                    FilterChip(
                                        selected = settings.playbackSpeed == speed,
                                        onClick = { onPlaybackSpeedChange(speed) },
                                        leadingIcon = if (settings.playbackSpeed == speed) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Rounded.Speed,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        } else {
                                            null
                                        },
                                        label = { Text("${speed}x") }
                                    )
                                }
                            }
                        }

                        HorizontalDivider()

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Video Decoder",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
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

                        HorizontalDivider()

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "VR Edge Sharpness",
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
                                        Text(preset.label)
                                    }
                                }
                            }
                        }

                        ListItem(
                            headlineContent = { Text("Vivid color enhancement") },
                            supportingContent = { Text("Subtle GPU saturation & contrast boost during VR playback") },
                            leadingContent = {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            },
                            trailingContent = {
                                Switch(
                                    checked = settings.vividColor,
                                    onCheckedChange = onVividColorChange
                                )
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onVividColorChange(!settings.vividColor) }
                        )
                    }
                }
            }

            item {
                SectionLabel("About")
                Spacer(modifier = Modifier.height(8.dp))
                ElevatedCard(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ListItem(
                        headlineContent = { Text("VPlay") },
                        supportingContent = { Text("Version 2.1.0 • com.snxz.vplay") },
                        leadingContent = {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}
