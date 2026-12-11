package com.snxz.vplay.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.snxz.vplay.data.SortDirection
import com.snxz.vplay.data.SortOrder
import com.snxz.vplay.data.VideoFolder
import com.snxz.vplay.data.VideoItem
import com.snxz.vplay.data.VideoLibraryUtils
import com.snxz.vplay.model.PlayerMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderVideosScreen(
    folder: VideoFolder?,
    uiState: LibraryUiState,
    onBack: () -> Unit,
    onEnrichFolder: () -> Unit,
    onSortOrderChange: (SortOrder) -> Unit,
    onToggleSortDirection: () -> Unit,
    onExtensionFilterChange: (String) -> Unit,
    onPlayerModeChange: (PlayerMode) -> Unit,
    onVideoClick: (List<VideoItem>, Int) -> Unit
) {
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var localSearch by rememberSaveable { mutableStateOf("") }
    var showFilterSheet by remember { mutableStateOf(false) }

    LaunchedEffect(folder?.id) {
        onEnrichFolder()
    }

    val filteredVideos = remember(
        folder?.videos,
        localSearch,
        uiState.extensionFilter,
        uiState.sortOrder,
        uiState.sortDirection,
        uiState.settings.showHiddenFiles
    ) {
        VideoLibraryUtils.filterAndSort(
            videos = folder?.videos.orEmpty(),
            query = localSearch,
            extension = uiState.extensionFilter,
            sortOrder = uiState.sortOrder,
            sortDirection = uiState.sortDirection,
            includeHidden = uiState.settings.showHiddenFiles
        )
    }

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
                title = {
                    Column {
                        Text(
                            text = folder?.name ?: "Folder",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (folder != null) {
                            Text(
                                text = "${filteredVideos.size} video${if (filteredVideos.size == 1) "" else "s"} • ${VideoLibraryUtils.formatFileSize(folder.totalSizeBytes)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = {
                        searchExpanded = !searchExpanded
                        if (!searchExpanded) localSearch = ""
                    }) {
                        Icon(
                            imageVector = if (searchExpanded) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = "Search folder"
                        )
                    }
                    IconButton(onClick = { showFilterSheet = true }) {
                        BadgedBox(
                            badge = {
                                if (uiState.extensionFilter != "all") Badge()
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "Sort and filter"
                            )
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            if (filteredVideos.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = { onVideoClick(filteredVideos, 0) },
                    icon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null) },
                    text = { Text("Play") }
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AnimatedVisibility(visible = searchExpanded || localSearch.isNotEmpty()) {
                OutlinedTextField(
                    value = localSearch,
                    onValueChange = { localSearch = it },
                    placeholder = { Text("Search in ${folder?.name ?: "folder"}...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (localSearch.isNotEmpty()) {
                            IconButton(onClick = { localSearch = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear")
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

            if (filteredVideos.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Text(
                        text = "No matching videos in this folder",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = 96.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(
                        items = filteredVideos,
                        key = { _, item -> item.id }
                    ) { index, item ->
                        VideoListItem(
                            video = item,
                            resumePositionMs = uiState.resumePositions[item.uri.toString()] ?: 0L,
                            showFolderName = false,
                            onClick = { onVideoClick(filteredVideos, index) }
                        )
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
}
