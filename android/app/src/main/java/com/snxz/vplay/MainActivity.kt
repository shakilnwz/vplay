package com.snxz.vplay

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.snxz.vplay.data.VideoItem
import com.snxz.vplay.ui.library.LibraryViewModel
import com.snxz.vplay.ui.navigation.AppNavHost
import com.snxz.vplay.ui.theme.VPlayTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val libraryViewModel: LibraryViewModel by viewModels()
    private var pendingPlaylist by mutableStateOf<List<VideoItem>?>(null)

    private val mediaPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        libraryViewModel.onPermissionResult(granted)
    }

    private val safFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            libraryViewModel.addSafFolder(uri)
        }
    }

    private val pickFilesLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                runCatching {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
            lifecycleScope.launch {
                val items = libraryViewModel.buildPickedPlaylist(uris)
                if (items.isNotEmpty()) {
                    pendingPlaylist = items
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleViewIntent(intent)
        libraryViewModel.onAllFilesAccessResult(hasAllFilesAccess())
        syncMediaPermission()

        setContent {
            VPlayTheme {
                AppNavHost(
                    libraryViewModel = libraryViewModel,
                    pendingPlaylist = pendingPlaylist,
                    onPendingPlaylistConsumed = { pendingPlaylist = null },
                    onRequestMediaPermission = { requestMediaPermission() },
                    onRequestAllFilesAccess = { requestAllFilesAccess() },
                    onPickSafFolder = { safFolderLauncher.launch(null) },
                    onPickFiles = { pickFilesLauncher.launch(arrayOf("video/*")) }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleViewIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        val granted = hasMediaPermission()
        if (granted != libraryViewModel.uiState.value.hasMediaPermission) {
            libraryViewModel.onPermissionResult(granted)
        }
        libraryViewModel.onAllFilesAccessResult(hasAllFilesAccess())
    }

    private fun handleViewIntent(intent: Intent?) {
        val data = intent?.data
        if (intent?.action == Intent.ACTION_VIEW && data != null) {
            libraryViewModel.buildExternalUriItem(data)?.let { item ->
                pendingPlaylist = listOf(item)
            }
        }
    }

    private fun requiredMediaPermission(): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }

    private fun hasMediaPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            requiredMediaPermission()
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun syncMediaPermission() {
        val granted = hasMediaPermission()
        libraryViewModel.onPermissionResult(granted)
        if (!granted) {
            requestMediaPermission()
        }
    }

    private fun requestMediaPermission() {
        mediaPermissionLauncher.launch(requiredMediaPermission())
    }

    private fun hasAllFilesAccess(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.R ||
            Environment.isExternalStorageManager()
    }

    private fun requestAllFilesAccess() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val appSpecific = Intent(
            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            Uri.parse("package:$packageName")
        )
        runCatching {
            startActivity(appSpecific)
        }.onFailure {
            runCatching {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        }
    }
}
