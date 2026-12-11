package com.snxz.vplay.data

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class DemoSample(
    val title: String,
    val subtitle: String,
    val url: String
)

class MediaRepository {

    val sampleVideos: List<DemoSample> = listOf(
        DemoSample(
            title = "Big Buck Bunny (Demo)",
            subtitle = "1080p MP4 stream",
            url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4"
        ),
        DemoSample(
            title = "Elephants Dream (Demo)",
            subtitle = "1080p MP4 stream",
            url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4"
        )
    )

    suspend fun scanMediaStore(
        context: Context,
        includeHidden: Boolean = false
    ): List<VideoFolder> = withContext(Dispatchers.IO) {
        @Suppress("DEPRECATION")
        val projectionList = mutableListOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.BUCKET_ID,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATE_MODIFIED,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.DATA
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projectionList.add(MediaStore.Video.Media.RELATIVE_PATH)
        }
        val projection = projectionList.toTypedArray()

        val grouped = linkedMapOf<String, MutableList<VideoItem>>()
        val folderNames = mutableMapOf<String, String>()

        val sortOrder = "${MediaStore.Video.Media.DATE_MODIFIED} DESC"
        runCatching {
            context.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val bucketIdCol = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_ID)
                val bucketNameCol = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                val durationCol = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
                val sizeCol = cursor.getColumnIndex(MediaStore.Video.Media.SIZE)
                val dateCol = cursor.getColumnIndex(MediaStore.Video.Media.DATE_MODIFIED)
                val widthCol = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH)
                val heightCol = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT)
                val mimeCol = cursor.getColumnIndex(MediaStore.Video.Media.MIME_TYPE)
                @Suppress("DEPRECATION")
                val dataCol = cursor.getColumnIndex(MediaStore.Video.Media.DATA)
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)
                } else {
                    -1
                }

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val title = cursor.getString(nameCol) ?: "Video $id"
                    val bucketId = if (bucketIdCol >= 0) {
                        cursor.getString(bucketIdCol) ?: "device_root"
                    } else {
                        "device_root"
                    }
                    val bucketName = if (bucketNameCol >= 0) {
                        cursor.getString(bucketNameCol) ?: "Device Videos"
                    } else {
                        "Device Videos"
                    }
                    val filePath = if (dataCol >= 0) cursor.getString(dataCol) else null
                    val relativePath = if (relPathCol >= 0) cursor.getString(relPathCol) else null
                    val hidden = VideoLibraryUtils.isHiddenPath(title, bucketName, relativePath ?: filePath)
                    if (!includeHidden && hidden) continue

                    val durationMs = if (durationCol >= 0) cursor.getLong(durationCol).coerceAtLeast(0L) else 0L
                    val sizeBytes = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                    val dateModifiedSec = if (dateCol >= 0) cursor.getLong(dateCol).coerceAtLeast(0L) else 0L
                    val width = if (widthCol >= 0) cursor.getInt(widthCol).coerceAtLeast(0) else 0
                    val height = if (heightCol >= 0) cursor.getInt(heightCol).coerceAtLeast(0) else 0
                    val mimeType = if (mimeCol >= 0) cursor.getString(mimeCol) ?: "video/*" else "video/*"

                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        id
                    )
                    val extension = VideoLibraryUtils.extractExtension(title)
                    val folderKey = "ms_$bucketId"
                    folderNames[folderKey] = bucketName

                    val item = VideoItem(
                        id = "ms_$id",
                        uriString = contentUri.toString(),
                        title = title,
                        folderId = folderKey,
                        folderName = bucketName,
                        durationMs = durationMs,
                        sizeBytes = sizeBytes,
                        dateModifiedSec = dateModifiedSec,
                        width = width,
                        height = height,
                        mimeType = mimeType,
                        extension = extension,
                        source = VideoSource.MEDIA_STORE,
                        vrHint = VideoLibraryUtils.detectVrHint(title, width, height),
                        isHidden = hidden,
                        filePath = filePath
                    )
                    grouped.getOrPut(folderKey) { mutableListOf() }.add(item)
                }
            }
        }

        grouped.map { (folderId, items) ->
            val name = folderNames[folderId] ?: "Videos"
            val folderHidden = name.startsWith(".") || (items.isNotEmpty() && items.all { it.isHidden })
            VideoFolder(
                id = folderId,
                name = name,
                source = VideoSource.MEDIA_STORE,
                treeUriString = null,
                videos = items,
                totalSizeBytes = items.sumOf { it.sizeBytes },
                previewUriString = items.firstOrNull()?.uriString,
                isHidden = folderHidden
            )
        }.sortedBy { it.name.lowercase() }
    }

    suspend fun scanSafFolder(
        context: Context,
        treeUri: Uri,
        includeHidden: Boolean = false
    ): VideoFolder? = withContext(Dispatchers.IO) {
        val root = runCatching { DocumentFile.fromTreeUri(context, treeUri) }.getOrNull()
            ?: return@withContext null
        if (!root.exists() || !root.canRead()) return@withContext null

        val folderName = root.name?.takeIf { it.isNotBlank() } ?: "Linked Folder"
        val folderId = "saf_${treeUri}"
        val collected = mutableListOf<VideoItem>()
        var rootHidden = folderName.startsWith(".")

        fun traverse(dir: DocumentFile, depth: Int, parentHidden: Boolean) {
            if (depth > MAX_SAF_DEPTH || collected.size >= MAX_SAF_FILES) return
            val children = runCatching { dir.listFiles() }.getOrNull() ?: return
            val hasNomedia = children.any { it.name == ".nomedia" }
            val dirHidden = parentHidden || (dir.name?.startsWith(".") == true) || hasNomedia
            if (depth == 0 && dirHidden) {
                rootHidden = true
            }
            if (!includeHidden && dirHidden) return

            for (child in children) {
                if (collected.size >= MAX_SAF_FILES) break
                val name = child.name ?: continue
                if (name == ".nomedia") continue
                val itemHidden = dirHidden || name.startsWith(".")
                if (!includeHidden && itemHidden) continue

                if (child.isDirectory) {
                    traverse(child, depth + 1, itemHidden)
                } else if (child.isFile) {
                    val mime = child.type
                    if (VideoLibraryUtils.isVideoFileName(name, mime)) {
                        val ext = VideoLibraryUtils.extractExtension(name)
                        collected.add(
                            VideoItem(
                                id = "saf_${child.uri}",
                                uriString = child.uri.toString(),
                                title = name,
                                folderId = folderId,
                                folderName = folderName,
                                durationMs = 0L,
                                sizeBytes = child.length().coerceAtLeast(0L),
                                dateModifiedSec = (child.lastModified() / 1000L).coerceAtLeast(0L),
                                width = 0,
                                height = 0,
                                mimeType = mime ?: "video/*",
                                extension = ext,
                                source = VideoSource.SAF,
                                vrHint = VideoLibraryUtils.detectVrHint(name, 0, 0),
                                isHidden = itemHidden
                            )
                        )
                    }
                }
            }
        }

        traverse(root, 0, rootHidden)

        if (!includeHidden && rootHidden) return@withContext null

        VideoFolder(
            id = folderId,
            name = folderName,
            source = VideoSource.SAF,
            treeUriString = treeUri.toString(),
            videos = collected.sortedBy { it.title.lowercase() },
            totalSizeBytes = collected.sumOf { it.sizeBytes },
            previewUriString = collected.firstOrNull()?.uriString,
            isHidden = rootHidden || (collected.isNotEmpty() && collected.all { it.isHidden })
        )
    }

    suspend fun scanDirectStorage(
        includeHidden: Boolean
    ): List<VideoFolder> = withContext(Dispatchers.IO) {
        val root = Environment.getExternalStorageDirectory()
        if (!root.exists() || !root.canRead()) return@withContext emptyList()

        val grouped = linkedMapOf<String, MutableList<VideoItem>>()
        val dirMeta = mutableMapOf<String, Pair<String, Boolean>>() // folderId -> (name, dirHidden)
        var totalCollected = 0

        fun isSystemSkipped(dir: File, depth: Int): Boolean {
            val name = dir.name
            if (name == ".thumbnails" || name == "lost+found") return true
            if (depth == 1 && name == "Android") return true
            return false
        }

        fun walk(dir: File, depth: Int, parentHidden: Boolean) {
            if (depth > MAX_FS_DEPTH || totalCollected >= MAX_FS_FILES) return
            if (depth > 0 && isSystemSkipped(dir, depth)) return

            val children = runCatching { dir.listFiles() }.getOrNull() ?: return
            val hasNomedia = children.any { it.isFile && it.name == ".nomedia" }
            val dirHidden = parentHidden || (depth > 0 && dir.name.startsWith(".")) || hasNomedia
            if (!includeHidden && dirHidden) return

            val dirPath = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
            val folderId = "fs_$dirPath"
            val folderName = dir.name.ifBlank { "Internal Storage" }

            for (child in children) {
                if (totalCollected >= MAX_FS_FILES) break
                val name = child.name
                if (name == ".nomedia") continue
                val itemHidden = dirHidden || name.startsWith(".")
                if (!includeHidden && itemHidden) continue

                if (child.isDirectory) {
                    walk(child, depth + 1, itemHidden)
                } else if (child.isFile && VideoLibraryUtils.isVideoFileName(name, null)) {
                    val canonical = runCatching { child.canonicalPath }.getOrDefault(child.absolutePath)
                    val ext = VideoLibraryUtils.extractExtension(name)
                    val uri = Uri.fromFile(child)
                    dirMeta[folderId] = folderName to dirHidden
                    grouped.getOrPut(folderId) { mutableListOf() }.add(
                        VideoItem(
                            id = "fs_$canonical",
                            uriString = uri.toString(),
                            title = name,
                            folderId = folderId,
                            folderName = folderName,
                            durationMs = 0L,
                            sizeBytes = child.length().coerceAtLeast(0L),
                            dateModifiedSec = (child.lastModified() / 1000L).coerceAtLeast(0L),
                            width = 0,
                            height = 0,
                            mimeType = "video/*",
                            extension = ext,
                            source = VideoSource.LOCAL_FILE,
                            vrHint = VideoLibraryUtils.detectVrHint(name, 0, 0),
                            isHidden = itemHidden,
                            filePath = canonical
                        )
                    )
                    totalCollected++
                }
            }
        }

        walk(root, 0, false)

        grouped.map { (folderId, items) ->
            val (folderName, dirHidden) = dirMeta[folderId] ?: ("Folder" to false)
            val sorted = items.sortedBy { it.title.lowercase() }
            VideoFolder(
                id = folderId,
                name = folderName,
                source = VideoSource.LOCAL_FILE,
                treeUriString = null,
                videos = sorted,
                totalSizeBytes = sorted.sumOf { it.sizeBytes },
                previewUriString = sorted.firstOrNull()?.uriString,
                isHidden = dirHidden || (sorted.isNotEmpty() && sorted.all { it.isHidden })
            )
        }.sortedBy { it.name.lowercase() }
    }

    suspend fun probeVideoMetadata(context: Context, item: VideoItem): VideoItem = withContext(Dispatchers.IO) {
        if (item.durationMs > 0L && item.width > 0 && item.height > 0) return@withContext item
        val retriever = MediaMetadataRetriever()
        return@withContext try {
            retriever.setDataSource(context, item.uri)
            val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            item.copy(
                durationMs = if (dur > 0L) dur else item.durationMs,
                width = if (w > 0) w else item.width,
                height = if (h > 0) h else item.height,
                vrHint = VideoLibraryUtils.detectVrHint(item.title, w, h) ?: item.vrHint
            )
        } catch (_: Throwable) {
            item
        } finally {
            runCatching { retriever.release() }
        }
    }

    suspend fun buildFromPickedFiles(context: Context, uris: List<Uri>): List<VideoItem> = withContext(Dispatchers.IO) {
        uris.mapNotNull { uri ->
            buildSingleUriItem(context, uri)
        }
    }

    fun buildSingleUriItem(context: Context, uri: Uri): VideoItem? {
        var displayName: String? = null
        var sizeBytes = 0L

        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) displayName = cursor.getString(nameIdx)
                    if (sizeIdx >= 0) sizeBytes = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                }
            }
        }

        val title = displayName?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "Video"
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull() ?: "video/*"
        val ext = VideoLibraryUtils.extractExtension(title)
        val source = if (uri.scheme == "http" || uri.scheme == "https") VideoSource.STREAM else VideoSource.SAF

        return VideoItem(
            id = "picked_$uri",
            uriString = uri.toString(),
            title = title,
            folderId = "picked",
            folderName = "Picked Files",
            durationMs = 0L,
            sizeBytes = sizeBytes,
            dateModifiedSec = System.currentTimeMillis() / 1000L,
            width = 0,
            height = 0,
            mimeType = mime,
            extension = ext,
            source = source,
            vrHint = VideoLibraryUtils.detectVrHint(title, 0, 0)
        )
    }

    fun createStreamItem(url: String, customTitle: String? = null): VideoItem {
        val cleanUrl = url.trim()
        val parsedUri = Uri.parse(cleanUrl)
        val fallbackTitle = parsedUri.lastPathSegment
            ?.substringBefore('?')
            ?.takeIf { it.isNotBlank() }
            ?: "Network Stream"
        val title = customTitle?.takeIf { it.isNotBlank() } ?: fallbackTitle
        val ext = VideoLibraryUtils.extractExtension(title)
        return VideoItem(
            id = "stream_$cleanUrl",
            uriString = parsedUri.toString(),
            title = title,
            folderId = "streams",
            folderName = "Network Streams",
            durationMs = 0L,
            sizeBytes = 0L,
            dateModifiedSec = System.currentTimeMillis() / 1000L,
            width = 0,
            height = 0,
            mimeType = "video/*",
            extension = ext,
            source = VideoSource.STREAM,
            vrHint = VideoLibraryUtils.detectVrHint(title, 0, 0)
        )
    }

    companion object {
        private const val MAX_SAF_FILES = 500
        private const val MAX_SAF_DEPTH = 4
        private const val MAX_FS_FILES = 2000
        private const val MAX_FS_DEPTH = 8
    }
}
