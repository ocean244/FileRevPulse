package com.ocean244.filerevpulse.cloud

import android.content.Context
import android.provider.MediaStore
import com.ocean244.filerevpulse.data.CategoryBreakdown
import com.ocean244.filerevpulse.data.ScanSource
import com.ocean244.filerevpulse.data.ScanSummary
import com.ocean244.filerevpulse.data.ScannedEntry
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64

data class CloudDeviceScanResult(
    val mediaCount: Int,
    val localBytes: Long,
    val oauthConfigured: Boolean,
    val note: String
)

object CloudScanner {
    fun pkceChallenge(codeVerifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(codeVerifier.toByteArray(StandardCharsets.US_ASCII))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    fun scanDevice(
        context: Context,
        gdriveClientId: String,
        onedriveClientId: String,
        dropboxClientId: String
    ): CloudDeviceScanResult {
        var count = 0
        var bytes = 0L
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATA
        )
        context.contentResolver.query(
            MediaStore.Files.getContentUri("external"),
            projection,
            null,
            null,
            null
        )?.use { cursor ->
            val sizeIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
            while (cursor.moveToNext()) {
                count++
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                    bytes += cursor.getLong(sizeIdx).coerceAtLeast(0L)
                }
            }
        }
        val oauthConfigured = gdriveClientId.isNotBlank() || onedriveClientId.isNotBlank() || dropboxClientId.isNotBlank()
        val note = if (oauthConfigured) "OAuth client IDs configured" else "Local MediaStore scan only"
        return CloudDeviceScanResult(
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
    ): ScanSummary {
        val nonEmptyFiles = entries.filter { !it.isDirectory && it.sizeBytes > 0L }
        val dupHashes = nonEmptyFiles
            .mapNotNull { it.contentHash?.takeIf { h -> h.isNotBlank() } }
            .groupingBy { it }
            .eachCount()
            .filterValues { it > 1 }
            .keys

        val updatedEntries = entries.map { entry ->
            val isDup = !entry.isDirectory &&
                entry.sizeBytes > 0L &&
                !entry.contentHash.isNullOrBlank() &&
                entry.contentHash in dupHashes
            entry.copy(isDuplicate = isDup)
        }

        val dupItems = updatedEntries.filter { it.isDuplicate }
        val dupBytes = dupItems.sumOf { it.sizeBytes }
        val hiddenCount = updatedEntries.count { it.isHidden }
        val emptyFiles = updatedEntries.count { !it.isDirectory && it.sizeBytes == 0L }
        val emptyFolders = updatedEntries.count { it.isDirectory && it.sizeBytes == 0L }
        val cutoff = System.currentTimeMillis() - (365L * 24L * 3600L * 1000L)
        val olderThanYear = updatedEntries.count { !it.isDirectory && it.modifiedMs > 0L && it.modifiedMs < cutoff }

        val totalBreakdownBytes = updatedEntries.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        val palette = listOf(0xFF4CAF50L, 0xFF2196F3L, 0xFFFF9800L, 0xFF9C27B0L, 0xFF00BCD4L, 0xFFE91E63L)
        val breakdowns = updatedEntries
            .groupBy { it.mimeOrGroup }
            .entries
            .mapIndexed { idx, (group, list) ->
                val catBytes = list.sumOf { it.sizeBytes.coerceAtLeast(0L) }
                val pct = if (totalBreakdownBytes > 0L) {
                    val rawPct = (catBytes * 100.0) / totalBreakdownBytes.toDouble()
                    "%.1f%%".format(java.util.Locale.US, rawPct)
                } else {
                    "0.0%"
                }
                CategoryBreakdown(
                    label = group,
                    sizeBytes = catBytes,
                    percentLabel = pct,
                    colorHex = palette[idx % palette.size]
                )
            }
            .sortedByDescending { it.sizeBytes }

        val topTen = nonEmptyFiles
            .sortedByDescending { it.sizeBytes }
            .take(10)
            .map { it.name to it.sizeBytes }

        val label = "${files + folders} files & folders scanned"
        return ScanSummary(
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
            entries = updatedEntries
        )
    }
}
