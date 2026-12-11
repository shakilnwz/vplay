package com.snxz.vplay.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PermMedia
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.StayCurrentPortrait
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Vrpano
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.snxz.vplay.data.DemoSample
import com.snxz.vplay.data.SortDirection
import com.snxz.vplay.data.SortOrder
import com.snxz.vplay.data.VideoFolder
import com.snxz.vplay.data.VideoItem
import com.snxz.vplay.model.PlayerMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    uiState: LibraryUiState,
    demoSamples: List<DemoSample>,
    onTabSelected: (LibraryTab) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSortOrderChange: (SortOrder) -> Unit,
    onToggleSortDirection: () -> Unit,
    onExtensionFilterChange: (String) -> Unit,
    onPlayerModeChange: (PlayerMode) -> Unit,
    onRefresh: () -> Unit,
    onRequestMediaPermission: () -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onPickSafFolder: () -> Unit,
    onRemoveSafFolder: (VideoFolder) -> Unit,
    onPickFiles: () -> Unit,
    onOpenUrlStream: (String, String?) -> Unit,
    onOpenSample: (DemoSample) -> Unit,
    onFolderClick: (VideoFolder) -> Unit,
    onVideoClick: (List<VideoItem>, Int) -> Unit,
    onOpenSettings: () -> Unit,
    onClearStatus: () -> Unit
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val snackbarHostState = remember { SnackbarHostState() }

    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showAddSheet by remember { mutableStateOf(false) }
    var showUrlDialog by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onClearStatus()
    }

    val hasActiveFilter = uiState.extensionFilter != "all"

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            LargeTopAppBar(
                title = {
                    Column {
                        Text("VPlay")
                        val countText = if (uiState.selectedTab == LibraryTab.FOLDERS) {
                            "${uiState.folders.size} folder${if (uiState.folders.size == 1) "" else "s"} • ${uiState.allVideos.size} videos"
                        } else {
                            "${uiState.filteredVideos.size} video${if (uiState.filteredVideos.size == 1) "" else "s"}"
                        }
                        Text(
                            text = countText,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = {
                        searchExpanded = !searchExpanded
                        if (!searchExpanded) onSearchQueryChange("")
                    }) {
                        Icon(
                            imageVector = if (searchExpanded) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = "Search videos"
                        )
                    }
                    IconButton(onClick = { showFilterSheet = true }) {
                        BadgedBox(
                            badge = {
                                if (hasActiveFilter) Badge()
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "Sort and filter"
                            )
                        }
                    }
                    IconButton(onClick = onRefresh) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh library"
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Settings"
                        )
                    }
                },
                scrollBehavior = scrollBehavior
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAddSheet = true },
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text("Open") }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (uiState.isScanning) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            AnimatedVisibility(visible = searchExpanded || uiState.searchQuery.isNotEmpty()) {
                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text("Search videos or folders...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (uiState.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
                    LibraryTab.entries.forEachIndexed { index, tab ->
                        SegmentedButton(
                            selected = uiState.selectedTab == tab,
                            onClick = { onTabSelected(tab) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = LibraryTab.entries.size
                            )
                        ) {
                            Text(tab.label)
                        }
                    }
                }

                FilterChip(
                    selected = uiState.settings.playerMode == PlayerMode.VR,
                    onClick = {
                        val next = if (uiState.settings.playerMode == PlayerMode.VR) {
                            PlayerMode.PORTRAIT
                        } else {
                            PlayerMode.VR
                        }
                        onPlayerModeChange(next)
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = if (uiState.settings.playerMode == PlayerMode.VR) {
                                Icons.Rounded.Vrpano
                            } else {
                                Icons.Rounded.StayCurrentPortrait
                            },
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = {
                        Text(if (uiState.settings.playerMode == PlayerMode.VR) "VR" else "Portrait")
                    }
                )
            }

            if (!uiState.hasMediaPermission) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    ),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PermMedia,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Show device video folders",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "Allow video library access or add folders manually via Open.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(onClick = onRequestMediaPermission) {
                            Text("Allow")
                        }
                    }
                }
            }

            if (uiState.settings.showHiddenFiles && !uiState.hasAllFilesAccess) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    ),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Visibility,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "All files access needed for hidden videos",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = "Grant All files access to scan dot (.) and .nomedia folders.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        FilledTonalButton(onClick = onRequestAllFilesAccess) {
                            Text("Grant")
                        }
                    }
                }
            }

            when (uiState.selectedTab) {
                LibraryTab.FOLDERS -> {
                    val visibleFolders = remember(uiState.folders, uiState.searchQuery) {
                        val q = uiState.searchQuery.trim()
                        if (q.isEmpty()) uiState.folders
                        else uiState.folders.filter { folder ->
                            folder.name.contains(q, ignoreCase = true) ||
                                folder.videos.any { it.title.contains(q, ignoreCase = true) }
                        }
                    }

                    if (visibleFolders.isEmpty() && !uiState.isScanning) {
                        EmptyLibraryState(
                            hasMediaPermission = uiState.hasMediaPermission,
                            onRequestPermission = onRequestMediaPermission,
                            onPickSafFolder = onPickSafFolder,
                            onOpenDemo = { demoSamples.firstOrNull()?.let(onOpenSample) }
                        )
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 168.dp),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 6.dp,
                                bottom = 96.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(
                                items = visibleFolders,
                                key = { it.id }
                            ) { folder ->
                                FolderCard(
                                    folder = folder,
                                    onClick = { onFolderClick(folder) },
                                    onRemoveSafFolder = if (folder.treeUri != null) {
                                        { onRemoveSafFolder(folder) }
                                    } else {
                                        null
                                    }
                                )
                            }
                        }
                    }
                }

                LibraryTab.ALL_VIDEOS -> {
                    if (uiState.filteredVideos.isEmpty() && !uiState.isScanning) {
                        EmptyLibraryState(
                            hasMediaPermission = uiState.hasMediaPermission,
                            onRequestPermission = onRequestMediaPermission,
                            onPickSafFolder = onPickSafFolder,
                            onOpenDemo = { demoSamples.firstOrNull()?.let(onOpenSample) }
                        )
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 6.dp,
                                bottom = 96.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(
                                items = uiState.filteredVideos,
                                key = { _, item -> item.id }
                            ) { index, item ->
                                VideoListItem(
                                    video = item,
                                    resumePositionMs = uiState.resumePositions[item.uri.toString()] ?: 0L,
                                    showFolderName = true,
                                    onClick = { onVideoClick(uiState.filteredVideos, index) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFilterSheet) {
        SortFilterBottomSheet(
            sortOrder = uiState.sortOrder,
            sortDirection = uiState.sortDirection,
            extensionFilter = uiState.extensionFilter,
            playerMode = uiState.settings.playerMode,
            onSortOrderChange = onSortOrderChange,
            onToggleSortDirection = onToggleSortDirection,
            onExtensionFilterChange = onExtensionFilterChange,
            onPlayerModeChange = onPlayerModeChange,
            onDismiss = { showFilterSheet = false }
        )
    }

    if (showAddSheet) {
        ModalBottomSheet(onDismissRequest = { showAddSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 20.dp)
                    .navigationBarsPadding()
            ) {
                Text(
                    text = "Open Videos",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )

                ListItem(
                    headlineContent = { Text("Add Folder (SAF)") },
                    supportingContent = { Text("Link any local, SD card, or VR folder permanently") },
                    leadingContent = {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = null)
                    },
                    modifier = Modifier.clickable {
                        showAddSheet = false
                        onPickSafFolder()
                    }
                )

                ListItem(
                    headlineContent = { Text("Pick Video File(s)") },
                    supportingContent = { Text("Select one or multiple videos directly") },
                    leadingContent = {
                        Icon(Icons.Rounded.VideoFile, contentDescription = null)
                    },
                    modifier = Modifier.clickable {
                        showAddSheet = false
                        onPickFiles()
                    }
                )

                ListItem(
                    headlineContent = { Text("Open URL / Network Stream") },
                    supportingContent = { Text("Stream HTTP/HTTPS MP4 or HLS (.m3u8)") },
                    leadingContent = {
                        Icon(Icons.Rounded.Link, contentDescription = null)
                    },
                    modifier = Modifier.clickable {
                        showAddSheet = false
                        showUrlDialog = true
                    }
                )

                if (demoSamples.isNotEmpty()) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                    Text(
                        text = "Demo Samples",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                    )
                    demoSamples.forEach { sample ->
                        ListItem(
                            headlineContent = { Text(sample.title) },
                            supportingContent = { Text(sample.subtitle) },
                            leadingContent = {
                                Icon(Icons.Rounded.PlayCircleOutline, contentDescription = null)
                            },
                            modifier = Modifier.clickable {
                                showAddSheet = false
                                onOpenSample(sample)
                            }
                        )
                    }
                }
            }
        }
    }

    if (showUrlDialog) {
        UrlStreamDialog(
            demoSamples = demoSamples,
            onPlayUrl = onOpenUrlStream,
            onPlaySample = onOpenSample,
            onDismiss = { showUrlDialog = false }
        )
    }
}

@Composable
private fun EmptyLibraryState(
    hasMediaPermission: Boolean,
    onRequestPermission: () -> Unit,
    onPickSafFolder: () -> Unit,
    onOpenDemo: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.VideoLibrary,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                modifier = Modifier.size(64.dp)
            )
            Text(
                text = "Your video library is empty",
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Scan your device folders, link an external VR folder, or try a demo stream.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!hasMediaPermission) {
                    Button(onClick = onRequestPermission) {
                        Text("Allow Media")
                    }
                }
                OutlinedButton(onClick = onPickSafFolder) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Folder")
                }
                OutlinedButton(onClick = onOpenDemo) {
                    Text("Demo")
                }
            }
        }
    }
}
