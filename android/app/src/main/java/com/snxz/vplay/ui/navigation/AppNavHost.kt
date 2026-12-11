package com.snxz.vplay.ui.navigation

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.snxz.vplay.data.VideoItem
import com.snxz.vplay.player.VideoPlayerViewModel
import com.snxz.vplay.ui.library.FolderVideosScreen
import com.snxz.vplay.ui.library.LibraryScreen
import com.snxz.vplay.ui.library.LibraryViewModel
import com.snxz.vplay.ui.player.PlayerScreen
import com.snxz.vplay.ui.settings.SettingsScreen

private object Routes {
    const val LIBRARY = "library"
    const val FOLDER = "folder/{folderId}"
    const val PLAYER = "player"
    const val SETTINGS = "settings"

    fun folder(folderId: String): String = "folder/${Uri.encode(folderId)}"
}

@Composable
fun AppNavHost(
    libraryViewModel: LibraryViewModel,
    pendingPlaylist: List<VideoItem>?,
    onPendingPlaylistConsumed: () -> Unit,
    onRequestMediaPermission: () -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onPickSafFolder: () -> Unit,
    onPickFiles: () -> Unit
) {
    val navController = rememberNavController()
    val playerViewModel: VideoPlayerViewModel = viewModel()
    val libraryState by libraryViewModel.uiState.collectAsState()

    val launchPlaylist: (List<VideoItem>, Int) -> Unit = { list, index ->
        if (list.isNotEmpty()) {
            playerViewModel.openPlaylist(list, index)
            if (navController.currentDestination?.route != Routes.PLAYER) {
                navController.navigate(Routes.PLAYER) {
                    launchSingleTop = true
                }
            }
        }
    }

    LaunchedEffect(pendingPlaylist) {
        val list = pendingPlaylist ?: return@LaunchedEffect
        onPendingPlaylistConsumed()
        if (list.isNotEmpty()) {
            launchPlaylist(list, 0)
        }
    }

    NavHost(
        navController = navController,
        startDestination = Routes.LIBRARY
    ) {
        composable(Routes.LIBRARY) {
            LibraryScreen(
                uiState = libraryState,
                demoSamples = libraryViewModel.demoSamples,
                onTabSelected = libraryViewModel::setSelectedTab,
                onSearchQueryChange = libraryViewModel::setSearchQuery,
                onSortOrderChange = libraryViewModel::setSortOrder,
                onToggleSortDirection = libraryViewModel::toggleSortDirection,
                onExtensionFilterChange = libraryViewModel::setExtensionFilter,
                onPlayerModeChange = libraryViewModel::setDefaultPlayerMode,
                onRefresh = libraryViewModel::refreshAll,
                onRequestMediaPermission = onRequestMediaPermission,
                onRequestAllFilesAccess = onRequestAllFilesAccess,
                onPickSafFolder = onPickSafFolder,
                onRemoveSafFolder = { folder ->
                    folder.treeUri?.let(libraryViewModel::removeSafFolder)
                },
                onPickFiles = onPickFiles,
                onOpenUrlStream = { url, title ->
                    val item = libraryViewModel.buildStreamItem(url, title)
                    launchPlaylist(listOf(item), 0)
                },
                onOpenSample = { sample ->
                    val item = libraryViewModel.buildStreamItem(sample.url, sample.title)
                    launchPlaylist(listOf(item), 0)
                },
                onFolderClick = { folder ->
                    navController.navigate(Routes.folder(folder.id))
                },
                onVideoClick = launchPlaylist,
                onOpenSettings = {
                    navController.navigate(Routes.SETTINGS) {
                        launchSingleTop = true
                    }
                },
                onClearStatus = libraryViewModel::clearStatusMessage
            )
        }

        composable(
            route = Routes.FOLDER,
            arguments = listOf(navArgument("folderId") { type = NavType.StringType })
        ) { backStackEntry ->
            val encodedId = backStackEntry.arguments?.getString("folderId").orEmpty()
            val folderId = Uri.decode(encodedId)
            val folder = libraryState.folders.firstOrNull { it.id == folderId }

            FolderVideosScreen(
                folder = folder,
                uiState = libraryState,
                onBack = { navController.popBackStack() },
                onEnrichFolder = { libraryViewModel.enrichFolderIfNeeded(folderId) },
                onSortOrderChange = libraryViewModel::setSortOrder,
                onToggleSortDirection = libraryViewModel::toggleSortDirection,
                onExtensionFilterChange = libraryViewModel::setExtensionFilter,
                onPlayerModeChange = libraryViewModel::setDefaultPlayerMode,
                onVideoClick = launchPlaylist
            )
        }

        composable(Routes.PLAYER) {
            PlayerScreen(
                viewModel = playerViewModel,
                onBack = { navController.popBackStack() }
            )
        }

        composable(Routes.SETTINGS) {
            SettingsScreen(
                settings = libraryState.settings,
                hasAllFilesAccess = libraryState.hasAllFilesAccess,
                onBack = { navController.popBackStack() },
                onShowHiddenFilesChange = { enabled ->
                    libraryViewModel.setShowHiddenFiles(enabled)
                    if (enabled && !libraryState.hasAllFilesAccess) {
                        onRequestAllFilesAccess()
                    }
                },
                onRequestAllFilesAccess = onRequestAllFilesAccess,
                onPlayerModeChange = libraryViewModel::setDefaultPlayerMode,
                onViewModeChange = libraryViewModel::setDefaultViewMode,
                onSbsChange = libraryViewModel::setDefaultSbs,
                onSbsFormatChange = libraryViewModel::setDefaultSbsFormat,
                onInvertStereoChange = libraryViewModel::setDefaultInvertStereo,
                onPlaybackSpeedChange = libraryViewModel::setDefaultPlaybackSpeed,
                onDecoderModeChange = libraryViewModel::setDefaultDecoderMode,
                onSharpnessChange = libraryViewModel::setDefaultSharpness,
                onVividColorChange = libraryViewModel::setDefaultVividColor
            )
        }
    }
}
