package com.ocean244.filerevpulse.scanner

import android.os.Environment
import com.ocean244.filerevpulse.cloud.CloudScanner
import com.ocean244.filerevpulse.data.ScanSource
import com.ocean244.filerevpulse.data.ScanSummary
import com.ocean244.filerevpulse.data.ScannedEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.ArrayDeque

object LocalScanner {
    suspend fun scanDeviceStorage(
        onProgress: (files: Int, folders: Int, bytes: Long) -> Unit
    ): ScanSummary = withContext(Dispatchers.IO) {
        val root = Environment.getExternalStorageDirectory()
        val totalSpace = root.totalSpace.coerceAtLeast(1L)
        val queue = ArrayDeque<File>()
        queue.add(root)

        val entries = mutableListOf<ScannedEntry>()
        var filesCount = 0
        var foldersCount = 0
        var totalBytes = 0L
        var step = 0

        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            val children = runCatching { current.listFiles() }.getOrNull() ?: continue
            for (child in children) {
                val isHidden = child.name.startsWith(".")
                if (child.isDirectory) {
                    foldersCount++
                    val subItems = runCatching { child.listFiles()?.size ?: 0 }.getOrDefault(0)
                    entries += ScannedEntry(
                        id = child.absolutePath,
                        name = child.name,
                        pathOrAccount = child.parent ?: "/",
                        sizeBytes = if (subItems == 0) 0L else 1L,
                        createdMs = child.lastModified(),
                        modifiedMs = child.lastModified(),
                        isDirectory = true,
                        isHidden = isHidden,
                        mimeOrGroup = "Folder",
                        source = ScanSource.LOCAL_STORAGE
                    )
                    queue.add(child)
                } else {
                    filesCount++
                    val len = child.length()
                    totalBytes += len
                    entries += ScannedEntry(
                        id = child.absolutePath,
                        name = child.name,
                        pathOrAccount = child.parent ?: "/",
                        sizeBytes = len,
                        createdMs = child.lastModified(),
                        modifiedMs = child.lastModified(),
                        isDirectory = false,
                        isHidden = isHidden,
                        mimeOrGroup = child.extension.ifBlank { "octet-stream" }.lowercase(),
                        source = ScanSource.LOCAL_STORAGE
                    )
                }
                step++
                if (step % 150 == 0) {
                    onProgress(filesCount, foldersCount, totalBytes)
                }
            }
        }
        onProgress(filesCount, foldersCount, totalBytes)
        CloudScanner.buildSummary(
            source = ScanSource.LOCAL_STORAGE,
            files = filesCount,
            folders = foldersCount,
            scannedBytes = totalBytes,
            quotaBytes = totalSpace,
            rawEntries = entries
        )
    }

    fun deleteEntries(entries: List<ScannedEntry>): Int {
        var deleted = 0
        for (item in entries) {
            if (item.source == ScanSource.LOCAL_STORAGE) {
                val f = File(item.id)
                if (f.exists() && runCatching { f.deleteRecursively() }.getOrDefault(false)) {
                    deleted++
                }
            }
        }
        return deleted
    }
}
