package com.ocean244.filerevpulse.cloud

import android.net.Uri
import com.ocean244.filerevpulse.data.CategoryBreakdown
import com.ocean244.filerevpulse.data.ScanSource
import com.ocean244.filerevpulse.data.ScanSummary
import com.ocean244.filerevpulse.data.ScannedEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CloudScanner {
    const val REDIRECT_URI = "filerevpulse://oauth"

    fun buildAuthUri(source: ScanSource, clientId: String): Uri? {
        if (clientId.isBlank()) return null
        return when (source) {
            ScanSource.GOOGLE_DRIVE -> Uri.parse("https://accounts.google.com/o/oauth2/v2/auth").buildUpon()
                .appendQueryParameter("client_id", clientId)
                .appendQueryParameter("redirect_uri", REDIRECT_URI)
                .appendQueryParameter("response_type", "token")
                .appendQueryParameter("scope", "https://www.googleapis.com/auth/drive")
                .appendQueryParameter("prompt", "consent")
                .build()

            ScanSource.ONEDRIVE -> Uri.parse("https://login.microsoftonline.com/common/oauth2/v2.0/authorize").buildUpon()
                .appendQueryParameter("client_id", clientId)
                .appendQueryParameter("redirect_uri", REDIRECT_URI)
                .appendQueryParameter("response_type", "token")
                .appendQueryParameter("scope", "Files.ReadWrite.All offline_access")
                .appendQueryParameter("prompt", "select_account")
                .build()

            ScanSource.DROPBOX -> Uri.parse("https://www.dropbox.com/oauth2/authorize").buildUpon()
                .appendQueryParameter("client_id", clientId)
                .appendQueryParameter("redirect_uri", REDIRECT_URI)
                .appendQueryParameter("response_type", "token")
                .appendQueryParameter("force_reapprove", "true")
                .build()

            ScanSource.LOCAL_STORAGE -> null
        }
    }

    fun extractTokenFromCallback(uri: Uri): String? {
        val fragment = uri.fragment ?: return uri.getQueryParameter("access_token")
        return fragment.split("&")
            .mapNotNull { part ->
                val idx = part.indexOf('=')
                if (idx > 0) part.substring(0, idx) to Uri.decode(part.substring(idx + 1)) else null
            }
            .toMap()["access_token"]
    }

    suspend fun scanCloud(
        source: ScanSource,
        accessToken: String,
        onProgress: (files: Int, folders: Int, bytes: Long) -> Unit
    ): ScanSummary = withContext(Dispatchers.IO) {
        when (source) {
            ScanSource.GOOGLE_DRIVE -> scanGoogleDrive(accessToken, onProgress)
            ScanSource.ONEDRIVE -> scanOneDrive(accessToken, onProgress)
            ScanSource.DROPBOX -> scanDropbox(accessToken, onProgress)
            ScanSource.LOCAL_STORAGE -> error("Use LocalScanner for local storage")
        }
    }

    private fun httpGetJson(urlStr: String, bearer: String): JSONObject {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Authorization", "Bearer $bearer")
            connectTimeout = 20000
            readTimeout = 25000
        }
        val code = conn.responseCode
        val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: "{}"
        conn.disconnect()
        if (code !in 200..299) error("HTTP $code: $body")
        return JSONObject(body)
    }

    private fun scanGoogleDrive(token: String, onProgress: (Int, Int, Long) -> Unit): ScanSummary {
        var pageToken: String? = null
        val entries = mutableListOf<ScannedEntry>()
        var files = 0
        var folders = 0
        var totalBytes = 0L

        do {
            val base = "https://www.googleapis.com/drive/v3/files?pageSize=200&fields=nextPageToken,files(id,name,mimeType,size,createdTime,modifiedTime,trashed)"
            val url = if (pageToken != null) "$base&pageToken=${Uri.encode(pageToken)}" else base
            val json = httpGetJson(url, token)
            val arr = json.optJSONArray("files")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    if (obj.optBoolean("trashed", false)) continue
                    val mime = obj.optString("mimeType", "application/octet-stream")
                    val isFolder = mime == "application/vnd.google-apps.folder"
                    val size = obj.optLong("size", 0L)
                    if (isFolder) folders++ else {
                        files++
                        totalBytes += size
                    }
                    entries += ScannedEntry(
                        id = obj.optString("id"),
                        name = obj.optString("name", "unnamed"),
                        pathOrAccount = "Google Drive",
                        sizeBytes = size,
                        createdMs = parseIsoMillis(obj.optString("createdTime")),
                        modifiedMs = parseIsoMillis(obj.optString("modifiedTime")),
                        isDirectory = isFolder,
                        mimeOrGroup = mime.substringAfterLast('/'),
                        source = ScanSource.GOOGLE_DRIVE
                    )
                }
            }
            onProgress(files, folders, totalBytes)
            pageToken = if (json.has("nextPageToken")) json.optString("nextPageToken") else null
        } while (!pageToken.isNullOrBlank())

        return buildSummary(ScanSource.GOOGLE_DRIVE, files, folders, totalBytes, 15L * 1024 * 1024 * 1024, entries)
    }

    private fun scanOneDrive(token: String, onProgress: (Int, Int, Long) -> Unit): ScanSummary {
        val json = httpGetJson("https://graph.microsoft.com/v1.0/me/drive/root/search(q='')?\$top=200", token)
        val arr = json.optJSONArray("value")
        val entries = mutableListOf<ScannedEntry>()
        var files = 0
        var folders = 0
        var totalBytes = 0L

        if (arr != null) {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val isFolder = obj.has("folder")
                val size = obj.optLong("size", 0L)
                if (isFolder) folders++ else {
                    files++
                    totalBytes += size
                }
                entries += ScannedEntry(
                    id = obj.optString("id"),
                    name = obj.optString("name", "unnamed"),
                    pathOrAccount = "OneDrive",
                    sizeBytes = size,
                    createdMs = parseIsoMillis(obj.optString("createdDateTime")),
                    modifiedMs = parseIsoMillis(obj.optString("lastModifiedDateTime")),
                    isDirectory = isFolder,
                    mimeOrGroup = if (isFolder) "Folder" else obj.optString("name").substringAfterLast('.', "bin"),
                    source = ScanSource.ONEDRIVE
                )
            }
        }
        onProgress(files, folders, totalBytes)
        return buildSummary(ScanSource.ONEDRIVE, files, folders, totalBytes, 5L * 1024 * 1024 * 1024, entries)
    }

    private fun scanDropbox(token: String, onProgress: (Int, Int, Long) -> Unit): ScanSummary {
        val conn = (URL("https://api.dropboxapi.com/2/files/list_folder").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", "application/json")
            outputStream.bufferedWriter().use { it.write("""{"path":"","recursive":true,"limit":200}""") }
        }
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        conn.disconnect()
        val json = JSONObject(body)
        val arr = json.optJSONArray("entries")
        val entries = mutableListOf<ScannedEntry>()
        var files = 0
        var folders = 0
        var totalBytes = 0L

        if (arr != null) {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val isFolder = obj.optString(".tag") == "folder"
                val size = obj.optLong("size", 0L)
                if (isFolder) folders++ else {
                    files++
                    totalBytes += size
                }
                entries += ScannedEntry(
                    id = obj.optString("id", "db_$i"),
                    name = obj.optString("name", "unnamed"),
                    pathOrAccount = obj.optString("path_display", "Dropbox"),
                    sizeBytes = size,
                    createdMs = parseIsoMillis(obj.optString("client_modified")),
                    modifiedMs = parseIsoMillis(obj.optString("server_modified")),
                    isDirectory = isFolder,
                    mimeOrGroup = if (isFolder) "Folder" else obj.optString("name").substringAfterLast('.', "bin"),
                    source = ScanSource.DROPBOX
                )
            }
        }
        onProgress(files, folders, totalBytes)
        return buildSummary(ScanSource.DROPBOX, files, folders, totalBytes, 2L * 1024 * 1024 * 1024, entries)
    }

    private fun parseIsoMillis(iso: String?): Long {
        if (iso.isNullOrBlank()) return System.currentTimeMillis()
        return runCatching {
            val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
            fmt.parse(iso.substringBefore('.').substringBefore('Z'))?.time ?: System.currentTimeMillis()
        }.getOrDefault(System.currentTimeMillis())
    }

    internal fun buildSummary(
        source: ScanSource,
        files: Int,
        folders: Int,
        scannedBytes: Long,
        quotaBytes: Long,
        rawEntries: List<ScannedEntry>
    ): ScanSummary {
        val sizeCounts = rawEntries.filter { !it.isDirectory && it.sizeBytes > 0L }
            .groupBy { "${it.name.lowercase()}_${it.sizeBytes}" }
        val dupKeys = sizeCounts.filterValues { it.size > 1 }.keys
        val marked = rawEntries.map { e ->
            val key = "${e.name.lowercase()}_${e.sizeBytes}"
            e.copy(isDuplicate = !e.isDirectory && e.sizeBytes > 0L && key in dupKeys)
        }
        val oneYearAgo = System.currentTimeMillis() - 365L * 24 * 3600 * 1000
        val dupEntries = marked.filter { it.isDuplicate }
        val hiddenEntries = marked.filter { it.isHidden }
        val emptyFiles = marked.filter { !it.isDirectory && it.sizeBytes == 0L }
        val emptyFolders = marked.filter { it.isDirectory && it.sizeBytes == 0L }
        val older1y = marked.filter { !it.isDirectory && it.modifiedMs < oneYearAgo }

        val topTen = marked.filter { !it.isDirectory }
            .sortedByDescending { it.sizeBytes }
            .take(10)
            .map { it.name to it.sizeBytes }

        val totalNonZero = scannedBytes.coerceAtLeast(1L)
        val dupBytes = dupEntries.sumOf { it.sizeBytes }
        val olderBytes = older1y.sumOf { it.sizeBytes }
        val restBytes = (scannedBytes - dupBytes - olderBytes).coerceAtLeast(0L)

        fun pct(v: Long) = "${((v * 100.0) / totalNonZero).toInt().coerceIn(0, 100)}%"

        val breakdowns = listOf(
            CategoryBreakdown("Aktywne pliki", restBytes, pct(restBytes), 0xFF3A86FF),
            CategoryBreakdown("Duplikaty", dupBytes, pct(dupBytes), 0xFFFF006E),
            CategoryBreakdown("Starsze > 1 rok", olderBytes, pct(olderBytes), 0xFF8338EC)
        )

        val nowLabel = SimpleDateFormat("MMM dd, HH:mm", Locale.US).format(Date())
        return ScanSummary(
            source = source,
            totalFiles = files,
            totalFolders = folders,
            scannedBytes = scannedBytes,
            quotaBytes = quotaBytes,
            lastScanLabel = "Last scan $nowLabel: ${files + folders} files & folders scanned",
            duplicatesCount = dupEntries.size,
            duplicatesBytes = dupBytes,
            hiddenCount = hiddenEntries.size,
            emptyFilesCount = emptyFiles.size,
            emptyFoldersCount = emptyFolders.size,
            olderThanOneYearCount = older1y.size,
            breakdowns = breakdowns,
            topTen = topTen,
            entries = marked
        )
    }
}
