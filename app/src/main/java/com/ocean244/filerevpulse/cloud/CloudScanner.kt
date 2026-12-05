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
}
