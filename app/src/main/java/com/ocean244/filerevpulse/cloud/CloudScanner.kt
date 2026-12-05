package com.ocean244.filerevpulse.cloud

import android.net.Uri
import com.ocean244.filerevpulse.data.*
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
    fun pkceChallenge(verifier: String): String = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))
    fun newVerifier(): String {
        val bytes = ByteArray(32); java.security.SecureRandom().nextBytes(bytes)
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }
    fun buildAuthUri(source: ScanSource, clientId: String, state: String, verifier: String): Uri? {
        if (clientId.isBlank()) return null
        val (endpoint, scope) = when (source) {
            ScanSource.ONEDRIVE -> "https://login.microsoftonline.com/common/oauth2/v2.0/authorize" to "Files.ReadWrite.All"
            ScanSource.DROPBOX -> "https://www.dropbox.com/oauth2/authorize" to ""
            else -> return null
        }
        return Uri.parse(endpoint).buildUpon().appendQueryParameter("client_id", clientId)
            .appendQueryParameter("redirect_uri", REDIRECT_URI).appendQueryParameter("response_type", "code")
            .appendQueryParameter("state", state).appendQueryParameter("code_challenge", pkceChallenge(verifier))
            .appendQueryParameter("code_challenge_method", "S256")
            .apply { if (scope.isNotEmpty()) appendQueryParameter("scope", scope) }.build()
    }
    suspend fun exchangeCode(source: ScanSource, clientId: String, code: String, verifier: String): String = withContext(Dispatchers.IO) {
        val endpoint = when (source) {
            ScanSource.ONEDRIVE -> "https://login.microsoftonline.com/common/oauth2/v2.0/token"
            ScanSource.DROPBOX -> "https://api.dropboxapi.com/oauth2/token"
            else -> error("Unsupported OAuth source")
        }
        val form = mapOf("client_id" to clientId, "code" to code, "grant_type" to "authorization_code", "redirect_uri" to REDIRECT_URI, "code_verifier" to verifier)
            .entries.joinToString("&") { (k, v) -> java.net.URLEncoder.encode(k, "UTF-8") + "=" + java.net.URLEncoder.encode(v, "UTF-8") }
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply { requestMethod = "POST"; doOutput = true; connectTimeout = 20000; readTimeout = 25000; setRequestProperty("Content-Type", "application/x-www-form-urlencoded") }
        try {
            conn.outputStream.use { it.write(form.toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode !in 200..299) error("Autoryzacja nie powiodła się (HTTP ${conn.responseCode})")
            JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).optString("access_token").ifBlank { error("Brak tokenu dostępu") }
        } finally { conn.disconnect() }
    }
    private fun request(url: String, token: String, post: String? = null): JSONObject {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = if (post == null) "GET" else "POST"
            setRequestProperty("Authorization", "Bearer $token")
            connectTimeout = 20000; readTimeout = 25000
            if (post != null) { doOutput = true; setRequestProperty("Content-Type", "application/json") }
        }
        try {
            if (post != null) conn.outputStream.bufferedWriter().use { it.write(post) }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: "{}"
            if (code !in 200..299) error("HTTP $code: $body")
            return JSONObject(body)
        } finally { conn.disconnect() }
    }
    suspend fun scanCloud(source: ScanSource, accessToken: String, onProgress: (Int, Int, Long) -> Unit): ScanSummary = withContext(Dispatchers.IO) {
        val entries = mutableListOf<ScannedEntry>()
        val googleParents = mutableSetOf<String>()
        var files = 0; var folders = 0; var bytes = 0L
        fun add(obj: JSONObject, folder: Boolean, path: String, created: String, modified: String, type: String) {
            val size = obj.optLong("size", 0L)
            if (folder) folders++ else { files++; bytes += size }
            val hash = when (source) {
                ScanSource.GOOGLE_DRIVE -> obj.optString("md5Checksum").takeIf { it.isNotBlank() }?.let { "md5:$it" }
                ScanSource.ONEDRIVE -> obj.optJSONObject("file")?.optJSONObject("hashes")?.optString("sha1Hash")?.takeIf { it.isNotBlank() }?.let { "sha1:${it.lowercase(Locale.ROOT)}" }
                ScanSource.DROPBOX -> obj.optString("content_hash").takeIf { it.isNotBlank() }?.let { "dropbox:$it" }
                else -> null
            }
            entries += ScannedEntry(obj.optString("id"), obj.optString("name", "unnamed"), path, if (folder) 1L else size, parseIsoMillis(created), parseIsoMillis(modified), folder, mimeOrGroup = type, source = source, contentHash = hash)
        }
        when (source) {
            ScanSource.GOOGLE_DRIVE -> {
                var page: String? = null
                do {
                    val base = "https://www.googleapis.com/drive/v3/files?pageSize=200&fields=nextPageToken,files(id,name,mimeType,size,createdTime,modifiedTime,trashed,parents,md5Checksum)"
                    val json = request(if (page == null) base else "$base&pageToken=${Uri.encode(page)}", accessToken)
                    val arr = json.optJSONArray("files")
                    if (arr != null) for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i); if (o.optBoolean("trashed")) continue
                        o.optJSONArray("parents")?.let { parents -> for (j in 0 until parents.length()) googleParents.add(parents.getString(j)) }
                        val mime = o.optString("mimeType", "application/octet-stream")
                        add(o, mime == "application/vnd.google-apps.folder", "Google Drive", o.optString("createdTime"), o.optString("modifiedTime"), mime.substringAfterLast('/'))
                    }
                    onProgress(files, folders, bytes); page = json.optString("nextPageToken").ifBlank { null }
                } while (page != null)
            }
            ScanSource.ONEDRIVE -> {
                val foldersToVisit = java.util.ArrayDeque<String>()
                val visited = mutableSetOf<String>()
                foldersToVisit.add("https://graph.microsoft.com/v1.0/me/drive/root/children?\$top=200")
                while (foldersToVisit.isNotEmpty()) {
                    var next: String? = foldersToVisit.removeFirst()
                    while (next != null) {
                        val uri = Uri.parse(next)
                        require(uri.scheme == "https" && uri.host == "graph.microsoft.com") { "Invalid OneDrive continuation URL" }
                        val json = request(next, accessToken)
                        val arr = json.optJSONArray("value")
                        if (arr != null) for (i in 0 until arr.length()) {
                            val o = arr.getJSONObject(i); val folder = o.has("folder")
                            val id = o.optString("id")
                            val parent = o.optJSONObject("parentReference")?.optString("path")?.substringAfter("root:")?.ifBlank { "/" } ?: "/"
                            add(o, folder, "OneDrive$parent", o.optString("createdDateTime"), o.optString("lastModifiedDateTime"), if (folder) "Folder" else o.optString("name").substringAfterLast('.', "bin"))
                            if (folder && o.optJSONObject("folder")?.optInt("childCount", -1) == 0) entries[entries.lastIndex] = entries.last().copy(sizeBytes = 0)
                            if (folder && id.isNotBlank() && visited.add(id)) foldersToVisit.add("https://graph.microsoft.com/v1.0/me/drive/items/${Uri.encode(id)}/children?\$top=200")
                        }
                        onProgress(files, folders, bytes)
                        next = json.optString("@odata.nextLink").ifBlank { null }
                    }
                }
            }
            ScanSource.DROPBOX -> {
                var cursor: String? = null
                var more: Boolean
                do {
                    val json = if (cursor == null) request("https://api.dropboxapi.com/2/files/list_folder", accessToken, """{"path":"","recursive":true,"limit":200}""")
                        else request("https://api.dropboxapi.com/2/files/list_folder/continue", accessToken, JSONObject().put("cursor", cursor).toString())
                    val arr = json.optJSONArray("entries")
                    if (arr != null) for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i); val tag = o.optString(".tag")
                        if (tag != "file" && tag != "folder") continue
                        val folder = tag == "folder"
                        add(o, folder, o.optString("path_display", "Dropbox"), o.optString("client_modified"), o.optString("server_modified"), if (folder) "Folder" else o.optString("name").substringAfterLast('.', "bin"))
                    }
                    onProgress(files, folders, bytes)
                    more = json.optBoolean("has_more")
                    cursor = json.optString("cursor").ifBlank { null }
                    check(!more || cursor != null) { "Dropbox continuation cursor missing" }
                } while (more)
            }
            ScanSource.LOCAL_STORAGE -> error("Use LocalScanner for local storage")
        }
        val quota = when (source) { ScanSource.GOOGLE_DRIVE -> 15L; ScanSource.ONEDRIVE -> 5L; ScanSource.DROPBOX -> 2L; else -> 0L } * 1024 * 1024 * 1024
        val resolved = when (source) {
            ScanSource.GOOGLE_DRIVE -> entries.map { if (it.isDirectory && it.id !in googleParents) it.copy(sizeBytes = 0) else it }
            ScanSource.DROPBOX -> {
                val parentPaths = entries.map { it.pathOrAccount.substringBeforeLast('/', "").lowercase(Locale.ROOT) }.toSet()
                entries.map { if (it.isDirectory && it.pathOrAccount.lowercase(Locale.ROOT) !in parentPaths) it.copy(sizeBytes = 0) else it }
            }
            else -> entries
        }
        buildSummary(source, files, folders, bytes, quota, resolved)
    }
    private fun parseIsoMillis(iso: String): Long = runCatching { SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).parse(iso.substringBefore('.').substringBefore('Z'))?.time ?: System.currentTimeMillis() }.getOrDefault(System.currentTimeMillis())
    internal fun buildSummary(source: ScanSource, files: Int, folders: Int, scannedBytes: Long, quotaBytes: Long, rawEntries: List<ScannedEntry>): ScanSummary {
        val keys = rawEntries.filter { !it.isDirectory && it.sizeBytes > 0 && it.contentHash != null }
            .groupBy { Triple(it.source, it.sizeBytes, it.contentHash) }.filterValues { it.size > 1 }.keys
        val marked = rawEntries.map { it.copy(isDuplicate = !it.isDirectory && it.sizeBytes > 0 && it.contentHash != null && Triple(it.source, it.sizeBytes, it.contentHash) in keys) }
        val old = marked.filter { !it.isDirectory && it.modifiedMs < System.currentTimeMillis() - 365L * 24 * 3600 * 1000 }
        val dup = marked.filter { it.isDuplicate }; val dupBytes = dup.sumOf { it.sizeBytes }; val oldBytes = old.filter { !it.isDuplicate }.sumOf { it.sizeBytes }
        val rest = (scannedBytes - dupBytes - oldBytes).coerceAtLeast(0L)
        fun pct(v: Long) = "${(v * 100.0 / scannedBytes.coerceAtLeast(1L)).toInt().coerceIn(0, 100)}%"
        val breakdowns = listOf(CategoryBreakdown("Aktywne pliki", rest, pct(rest), 0xFF3A86FF), CategoryBreakdown("Duplikaty", dupBytes, pct(dupBytes), 0xFFFF006E), CategoryBreakdown("Starsze > 1 rok", oldBytes, pct(oldBytes), 0xFF8338EC))
        return ScanSummary(source, files, folders, scannedBytes, quotaBytes, "Last scan ${SimpleDateFormat("MMM dd, HH:mm", Locale.US).format(Date())}: ${files + folders} files & folders scanned", dup.size, dupBytes, marked.count { it.isHidden }, marked.count { !it.isDirectory && it.sizeBytes == 0L }, marked.count { it.isDirectory && it.sizeBytes == 0L }, old.size, breakdowns, marked.filter { !it.isDirectory }.sortedByDescending { it.sizeBytes }.take(10).map { it.name to it.sizeBytes }, marked)
    }
}
