package com.snxz.vplay.data

import android.net.Uri
import java.util.Locale

enum class VideoSource {
    MEDIA_STORE,
    LOCAL_FILE,
    SAF,
    STREAM
}

enum class SortOrder(val label: String) {
    NAME("Name"),
    DATE("Date"),
    SIZE("Size"),
    DURATION("Duration")
}

enum class SortDirection {
    ASC,
    DESC
}

data class VideoItem(
    val id: String,
    val uriString: String,
    val title: String,
    val folderId: String,
    val folderName: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val dateModifiedSec: Long,
    val width: Int,
    val height: Int,
    val mimeType: String,
    val extension: String,
    val source: VideoSource,
    val vrHint: String? = null,
    val isHidden: Boolean = false,
    val filePath: String? = null
) {
    val uri: Uri
        get() = Uri.parse(uriString)
}

data class VideoFolder(
    val id: String,
    val name: String,
    val source: VideoSource,
    val treeUriString: String? = null,
    val videos: List<VideoItem>,
    val totalSizeBytes: Long,
    val previewUriString: String?,
    val isHidden: Boolean = false
) {
    val treeUri: Uri?
        get() = treeUriString?.let(Uri::parse)

    val previewVideoUri: Uri?
        get() = previewUriString?.let(Uri::parse)
}

object VideoLibraryUtils {
    val VIDEO_EXTENSIONS = setOf(
        "mp4", "webm", "ogv", "mov", "mkv", "avi", "m4v", "flv", "wmv", "ts", "3gp"
    )

    val FILTER_CHIPS = listOf("all", "mp4", "mkv", "webm", "mov", "avi")

    private val VR180_REGEX = Regex("""(^|[_\-.\s\[(])(180|vr180|180x180|fisheye180)([_\-.\s\])]|$)""", RegexOption.IGNORE_CASE)
    private val VR360_REGEX = Regex("""(^|[_\-.\s\[(])(360|vr360|equirect|mono360)([_\-.\s\])]|$)""", RegexOption.IGNORE_CASE)
    private val SBS_H_REGEX = Regex("""(^|[_\-.\s\[(])(sbs|lr|3dh|hsbs|sidebyside)([_\-.\s\])]|$)""", RegexOption.IGNORE_CASE)
    private val SBS_V_REGEX = Regex("""(^|[_\-.\s\[(])(ou|tb|3dv|vsbs|topbottom|overunder)([_\-.\s\])]|$)""", RegexOption.IGNORE_CASE)

    fun extractExtension(filename: String): String {
        val dot = filename.lastIndexOf('.')
        if (dot < 0 || dot == filename.length - 1) return ""
        return filename.substring(dot + 1).lowercase(Locale.US)
    }

    fun isVideoFileName(filename: String, mimeType: String?): Boolean {
        if (!mimeType.isNullOrBlank() && mimeType.startsWith("video/", ignoreCase = true)) {
            return true
        }
        return extractExtension(filename) in VIDEO_EXTENSIONS
    }

    fun isHiddenPath(
        title: String,
        folderName: String,
        relativePath: String? = null
    ): Boolean {
        if (title.startsWith(".") || folderName.startsWith(".")) return true
        if (!relativePath.isNullOrBlank()) {
            val segments = relativePath.split('/', '\\')
            if (segments.any { it.startsWith(".") }) return true
        }
        return false
    }

    fun detectVrHint(filename: String, width: Int, height: Int): String? {
        val is180 = VR180_REGEX.containsMatchIn(filename)
        val is360 = VR360_REGEX.containsMatchIn(filename)
        val isSbsH = SBS_H_REGEX.containsMatchIn(filename)
        val isSbsV = SBS_V_REGEX.containsMatchIn(filename)

        return when {
            is180 && isSbsV -> "180° TB"
            is180 && isSbsH -> "180° SBS"
            is180 -> "180° VR"
            is360 && isSbsV -> "360° TB"
            is360 && isSbsH -> "360° SBS"
            is360 -> "360° VR"
            isSbsH -> "SBS"
            isSbsV -> "3D TB"
            width > 0 && height > 0 && kotlin.math.abs((width.toFloat() / height.toFloat()) - 2.0f) < 0.08f && width >= 1920 ->
                "2:1 VR"
            else -> null
        }
    }

    fun formatResolutionBadge(width: Int, height: Int): String? {
        val maxDim = maxOf(width, height)
        val minDim = minOf(width, height)
        return when {
            maxDim >= 7680 || minDim >= 4320 -> "8K"
            maxDim >= 3840 || minDim >= 2160 -> "4K"
            maxDim >= 2560 || minDim >= 1440 -> "1440p"
            maxDim >= 1920 || minDim >= 1080 -> "1080p"
            maxDim >= 1280 || minDim >= 720 -> "720p"
            else -> null
        }
    }

    fun filterAndSort(
        videos: List<VideoItem>,
        query: String,
        extension: String,
        sortOrder: SortOrder,
        sortDirection: SortDirection,
        includeHidden: Boolean = true
    ): List<VideoItem> {
        val trimmedQuery = query.trim().lowercase(Locale.US)
        val extFilter = extension.trim().lowercase(Locale.US)

        val filtered = videos.filter { item ->
            val matchesHidden = includeHidden || !item.isHidden
            val matchesQuery = trimmedQuery.isEmpty() ||
                item.title.lowercase(Locale.US).contains(trimmedQuery) ||
                item.folderName.lowercase(Locale.US).contains(trimmedQuery)
            val matchesExt = extFilter == "all" || extFilter.isEmpty() ||
                item.extension.equals(extFilter, ignoreCase = true)
            matchesHidden && matchesQuery && matchesExt
        }

        val comparator = when (sortOrder) {
            SortOrder.NAME -> Comparator<VideoItem> { a, b ->
                a.title.compareTo(b.title, ignoreCase = true)
            }
            SortOrder.DATE -> Comparator<VideoItem> { a, b ->
                a.dateModifiedSec.compareTo(b.dateModifiedSec)
            }
            SortOrder.SIZE -> Comparator<VideoItem> { a, b ->
                a.sizeBytes.compareTo(b.sizeBytes)
            }
            SortOrder.DURATION -> Comparator<VideoItem> { a, b ->
                a.durationMs.compareTo(b.durationMs)
            }
        }

        val directed = if (sortDirection == SortDirection.ASC) comparator else comparator.reversed()
        return filtered.sortedWith(directed)
    }

    fun formatDuration(ms: Long): String {
        if (ms <= 0L) return "0:00"
        val totalSeconds = ms / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
            else -> "$bytes B"
        }
    }

    fun mergeFoldersDeduplicated(
        mediaStoreFolders: List<VideoFolder>,
        directFolders: List<VideoFolder>
    ): List<VideoFolder> {
        if (directFolders.isEmpty()) return mediaStoreFolders

        val seenPaths = HashSet<String>()
        val seenKeys = HashSet<String>()
        val mergedById = linkedMapOf<String, VideoFolder>()
        val folderIdByDir = hashMapOf<String, String>()

        for (folder in mediaStoreFolders) {
            mergedById[folder.id] = folder
            for (item in folder.videos) {
                item.filePath?.let { path ->
                    val norm = path.lowercase(Locale.US)
                    seenPaths.add(norm)
                    val dir = norm.substringBeforeLast('/', "")
                    if (dir.isNotEmpty() && !folderIdByDir.containsKey(dir)) {
                        folderIdByDir[dir] = folder.id
                    }
                }
                seenKeys.add("${folder.name.lowercase(Locale.US)}|${item.title.lowercase(Locale.US)}|${item.sizeBytes}")
            }
        }

        for (direct in directFolders) {
            val directDir = direct.videos.firstNotNullOfOrNull {
                it.filePath?.lowercase(Locale.US)?.substringBeforeLast('/', "")
            } ?: direct.id.removePrefix("fs_").lowercase(Locale.US)

            val targetId = folderIdByDir[directDir]
            val existing = targetId?.let { mergedById[it] }

            val uniqueVideos = direct.videos.filter { item ->
                val normPath = item.filePath?.lowercase(Locale.US)
                val key = "${direct.name.lowercase(Locale.US)}|${item.title.lowercase(Locale.US)}|${item.sizeBytes}"
                (normPath == null || normPath !in seenPaths) && key !in seenKeys
            }
            if (uniqueVideos.isEmpty()) continue

            for (item in uniqueVideos) {
                item.filePath?.lowercase(Locale.US)?.let { seenPaths.add(it) }
                seenKeys.add("${direct.name.lowercase(Locale.US)}|${item.title.lowercase(Locale.US)}|${item.sizeBytes}")
            }

            if (existing != null) {
                val relocated = uniqueVideos.map {
                    it.copy(folderId = existing.id, folderName = existing.name)
                }
                val combinedVideos = existing.videos + relocated
                mergedById[existing.id] = existing.copy(
                    videos = combinedVideos,
                    totalSizeBytes = combinedVideos.sumOf { it.sizeBytes },
                    previewUriString = existing.previewUriString ?: relocated.firstOrNull()?.uriString,
                    isHidden = existing.isHidden && direct.isHidden
                )
            } else {
                mergedById[direct.id] = direct.copy(
                    videos = uniqueVideos,
                    totalSizeBytes = uniqueVideos.sumOf { it.sizeBytes },
                    previewUriString = uniqueVideos.firstOrNull()?.uriString
                )
            }
        }

        return mergedById.values.sortedBy { it.name.lowercase(Locale.US) }
    }
}
