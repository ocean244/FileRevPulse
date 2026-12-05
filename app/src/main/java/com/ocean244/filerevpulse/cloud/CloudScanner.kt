package com.ocean244.filerevpulse.cloud

import android.content.Context
import android.provider.MediaStore
import java.io.File

data class ScanSummary(
    val mediaCount: Int,
    val localBytes: Long,
    val oauthConfigured: Boolean,
    val note: String
)

object CloudScanner {
    fun scanDevice(context: Context, gdriveClientId: String, onedriveClientId: String, dropboxClientId: String): ScanSummary {
        var count = 0
        var bytes = 0L
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATA
        )
        val uri = MediaStore.Files.getContentUri("external")
        context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            val sizeIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
            val dataIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATA)
            while (cursor.moveToNext()) {
                val path = if (dataIdx >= 0) cursor.getString(dataIdx) else null
                if (!path.isNullOrBlank()) {
                    val f = File(path)
                    if (f.exists() && f.isFile) {
                        count += 1
                        bytes += f.length()
                    } else if (sizeIdx >= 0) {
                        count += 1
                        bytes += cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    }
                } else if (sizeIdx >= 0) {
                    count += 1
                    bytes += cursor.getLong(sizeIdx).coerceAtLeast(0L)
                }
            }
        }
        val oauthConfigured = gdriveClientId.isNotBlank() || onedriveClientId.isNotBlank() || dropboxClientId.isNotBlank()
        val note = if (oauthConfigured) {
            "Skaner lokalny i konfiguracja OAuth aktywne"
        } else {
            "Skaner lokalny aktywny (klucze OAuth nieustawione)"
        }
        return ScanSummary(
            mediaCount = count,
            localBytes = bytes,
            oauthConfigured = oauthConfigured,
            note = note
        )
    }

    fun buildSummary(
        source: ScanSource,
        files: Int,
        folders: Int,
        bytes: Long,
        quota: Long,
        entries: List<ScannedEntry>
    ): DetailedScanSummary {
        val nonFiles = entries.filter { !it.isDirectory }
        val hashed = nonFiles.filter { !it.contentHash.isNullOrBlank() }.groupBy { it.contentHash!! }
        val dupItems = hashed.values.filter { it.size > 1 }.flatten()
        val dupBytes = dupItems.sumOf { it.sizeBytes }
        val hiddenCount = entries.count { it.isHidden }
        val emptyFiles = nonFiles.count { it.sizeBytes == 0L }
        val emptyFolders = entries.count { it.isDirectory && it.sizeBytes == 0L }
        val cutoff = System.currentTimeMillis() - (365L * 24L * 3600L * 1000L)
        val olderThanYear = nonFiles.count { it.modifiedMs > 0L && it.modifiedMs < cutoff }
        val breakdowns = entries.groupBy { it.mimeOrGroup }
            .map { (k, list) ->
                val total = list.sumOf { it.sizeBytes }
                CategoryBreakdown(k, list.size, total)
            }
            .sortedByDescending { it.bytes }
        val topTen = nonFiles.sortedByDescending { it.sizeBytes }.take(10).map { it.name to it.sizeBytes }
        val label = "${files + folders} files & folders scanned"
        return DetailedScanSummary(
            source = source,
            totalFiles = files,
            totalFolders = folders,
            scannedBytes = bytes,
            quotaBytes = quota,
            lastScanLabel = label,
            duplicatesCount = dupItems.size,
            duplicatesBytes = dupBytes,
            hiddenCount = hiddenCount,
            emptyFilesCount = emptyFiles,
            emptyFoldersCount = emptyFolders,
            olderThanOneYearCount = olderThanYear,
            breakdowns = breakdowns,
            topTen = topTen,
            entries = entries
        )
    }
}
