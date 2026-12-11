package com.snxz.vplay.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoFilterSortTest {

    private fun sampleItem(
        id: String,
        title: String,
        ext: String,
        size: Long,
        date: Long,
        duration: Long,
        folder: String = "Movies",
        isHidden: Boolean = false
    ) = VideoItem(
        id = id,
        uriString = "content://media/external/video/media/$id",
        title = title,
        folderId = "f1",
        folderName = folder,
        durationMs = duration,
        sizeBytes = size,
        dateModifiedSec = date,
        width = 3840,
        height = 1920,
        mimeType = "video/mp4",
        extension = ext,
        source = VideoSource.MEDIA_STORE,
        isHidden = isHidden
    )

    private val dataset = listOf(
        sampleItem("1", "Zebra_360.mp4", "mp4", size = 300L, date = 100L, duration = 60_000L),
        sampleItem("2", "Alpha_180_SBS.mkv", "mkv", size = 100L, date = 300L, duration = 120_000L),
        sampleItem("3", "Beta_Clip.mp4", "mp4", size = 200L, date = 200L, duration = 30_000L, folder = "VR")
    )

    @Test
    fun filterAndSort_filtersByQueryAndExtension() {
        val byExt = VideoLibraryUtils.filterAndSort(
            videos = dataset,
            query = "",
            extension = "mkv",
            sortOrder = SortOrder.NAME,
            sortDirection = SortDirection.ASC
        )
        assertEquals(listOf("2"), byExt.map { it.id })

        val byQueryFolder = VideoLibraryUtils.filterAndSort(
            videos = dataset,
            query = "vr",
            extension = "all",
            sortOrder = SortOrder.NAME,
            sortDirection = SortDirection.ASC
        )
        assertEquals(listOf("3"), byQueryFolder.map { it.id })
    }

    @Test
    fun filterAndSort_sortsAllOrdersAscAndDesc() {
        val byNameAsc = VideoLibraryUtils.filterAndSort(dataset, "", "all", SortOrder.NAME, SortDirection.ASC)
        assertEquals(listOf("2", "3", "1"), byNameAsc.map { it.id })

        val byNameDesc = VideoLibraryUtils.filterAndSort(dataset, "", "all", SortOrder.NAME, SortDirection.DESC)
        assertEquals(listOf("1", "3", "2"), byNameDesc.map { it.id })

        val bySizeAsc = VideoLibraryUtils.filterAndSort(dataset, "", "all", SortOrder.SIZE, SortDirection.ASC)
        assertEquals(listOf("2", "3", "1"), bySizeAsc.map { it.id })

        val byDateDesc = VideoLibraryUtils.filterAndSort(dataset, "", "all", SortOrder.DATE, SortDirection.DESC)
        assertEquals(listOf("2", "3", "1"), byDateDesc.map { it.id })

        val byDurationDesc = VideoLibraryUtils.filterAndSort(dataset, "", "all", SortOrder.DURATION, SortDirection.DESC)
        assertEquals(listOf("2", "1", "3"), byDurationDesc.map { it.id })
    }

    @Test
    fun detectVrHint_identifiesTokensAndAspectRatio() {
        assertEquals("180° SBS", VideoLibraryUtils.detectVrHint("Mountain_180_LR.mp4", 3840, 1920))
        assertEquals("360° TB", VideoLibraryUtils.detectVrHint("Space_360_OU.mkv", 4096, 4096))
        assertEquals("2:1 VR", VideoLibraryUtils.detectVrHint("ScenicRide.mp4", 3840, 1920))
        assertNull(VideoLibraryUtils.detectVrHint("RegularMovie.mp4", 1920, 1080))
    }

    @Test
    fun formatDurationAndFileSize_formatsCleanly() {
        assertEquals("0:00", VideoLibraryUtils.formatDuration(0L))
        assertEquals("4:05", VideoLibraryUtils.formatDuration(245_000L))
        assertEquals("1:01:05", VideoLibraryUtils.formatDuration(3_665_000L))
        assertEquals("512 B", VideoLibraryUtils.formatFileSize(512L))
        assertEquals("1.5 MB", VideoLibraryUtils.formatFileSize(1_572_864L))
    }

    @Test
    fun hiddenPathAndFilter_respectsShowHiddenFlag() {
        assertTrue(VideoLibraryUtils.isHiddenPath(".secret.mp4", "Movies", "Movies/"))
        assertTrue(VideoLibraryUtils.isHiddenPath("clip.mp4", ".vault", "Movies/.vault/"))
        assertTrue(VideoLibraryUtils.isHiddenPath("clip.mp4", "Private", "Download/.hidden/Private/"))
        assertFalse(VideoLibraryUtils.isHiddenPath("clip.mp4", "Movies", "Movies/VR/"))

        val mixed = dataset + sampleItem(
            id = "4",
            title = ".hidden_vr.mp4",
            ext = "mp4",
            size = 400L,
            date = 400L,
            duration = 90_000L,
            folder = ".Vault",
            isHidden = true
        )

        val hiddenExcluded = VideoLibraryUtils.filterAndSort(
            videos = mixed,
            query = "",
            extension = "all",
            sortOrder = SortOrder.NAME,
            sortDirection = SortDirection.ASC,
            includeHidden = false
        )
        assertEquals(listOf("2", "3", "1"), hiddenExcluded.map { it.id })

        val hiddenIncluded = VideoLibraryUtils.filterAndSort(
            videos = mixed,
            query = "",
            extension = "all",
            sortOrder = SortOrder.NAME,
            sortDirection = SortDirection.ASC,
            includeHidden = true
        )
        assertEquals(listOf("4", "2", "3", "1"), hiddenIncluded.map { it.id })
    }

    @Test
    fun mergeFoldersDeduplicated_mergesHiddenFilesWithoutDuplicates() {
        val msClip = sampleItem(
            id = "ms_1",
            title = "visible.mp4",
            ext = "mp4",
            size = 1000L,
            date = 10L,
            duration = 5000L,
            folder = "Movies"
        ).copy(filePath = "/storage/emulated/0/Movies/visible.mp4")

        val msFolder = VideoFolder(
            id = "ms_movies",
            name = "Movies",
            source = VideoSource.MEDIA_STORE,
            videos = listOf(msClip),
            totalSizeBytes = 1000L,
            previewUriString = msClip.uriString
        )

        val fsDuplicate = sampleItem(
            id = "fs_dup",
            title = "visible.mp4",
            ext = "mp4",
            size = 1000L,
            date = 10L,
            duration = 0L,
            folder = "Movies"
        ).copy(
            source = VideoSource.LOCAL_FILE,
            filePath = "/storage/emulated/0/Movies/visible.mp4"
        )

        val fsHiddenInMovies = sampleItem(
            id = "fs_hid_1",
            title = ".secret_in_movies.mp4",
            ext = "mp4",
            size = 2000L,
            date = 20L,
            duration = 0L,
            folder = "Movies",
            isHidden = true
        ).copy(
            source = VideoSource.LOCAL_FILE,
            filePath = "/storage/emulated/0/Movies/.secret_in_movies.mp4"
        )

        val fsVaultClip = sampleItem(
            id = "fs_vault_1",
            title = "private_vr.mp4",
            ext = "mp4",
            size = 3000L,
            date = 30L,
            duration = 0L,
            folder = ".Vault",
            isHidden = true
        ).copy(
            folderId = "fs_/storage/emulated/0/.Vault",
            source = VideoSource.LOCAL_FILE,
            filePath = "/storage/emulated/0/.Vault/private_vr.mp4"
        )

        val directMovies = VideoFolder(
            id = "fs_/storage/emulated/0/Movies",
            name = "Movies",
            source = VideoSource.LOCAL_FILE,
            videos = listOf(fsDuplicate, fsHiddenInMovies),
            totalSizeBytes = 3000L,
            previewUriString = fsDuplicate.uriString
        )

        val directVault = VideoFolder(
            id = "fs_/storage/emulated/0/.Vault",
            name = ".Vault",
            source = VideoSource.LOCAL_FILE,
            videos = listOf(fsVaultClip),
            totalSizeBytes = 3000L,
            previewUriString = fsVaultClip.uriString,
            isHidden = true
        )

        val merged = VideoLibraryUtils.mergeFoldersDeduplicated(
            mediaStoreFolders = listOf(msFolder),
            directFolders = listOf(directMovies, directVault)
        )

        assertEquals(2, merged.size)
        val moviesMerged = merged.first { it.name == "Movies" }
        assertEquals(listOf("visible.mp4", ".secret_in_movies.mp4"), moviesMerged.videos.map { it.title })
        assertEquals(3000L, moviesMerged.totalSizeBytes)

        val vaultMerged = merged.first { it.name == ".Vault" }
        assertTrue(vaultMerged.isHidden)
        assertEquals(listOf("private_vr.mp4"), vaultMerged.videos.map { it.title })
    }
}
