package com.ocean244.filerevpulse.engine

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.browser.customtabs.CustomTabsIntent
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min

object StorageAccessHelper {
    fun hasFullStorageAccess(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }
    }

    fun openAllFilesAccessSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
}

object CloudAuthLauncher {
    fun launchLogin(
        context: Context,
        provider: CloudProvider,
        clientId: String,
        forceAccountSelect: Boolean
    ): Result<String> {
        val cleanClientId = clientId.trim()
        if (cleanClientId.isEmpty()) {
            return Result.failure(IllegalArgumentException("Podaj Client ID dla ${provider.label} w zakladce Cloud & Storage Access."))
        }
        val state = "${provider.name}_${System.currentTimeMillis()}"
        val redirectUri = "filerevpulse://oauth"
        val builder = Uri.parse(provider.authBaseUrl).buildUpon()
            .appendQueryParameter("client_id", cleanClientId)
            .appendQueryParameter("redirect_uri", redirectUri)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("scope", provider.scope)
            .appendQueryParameter("state", state)

        if (provider == CloudProvider.GOOGLE_DRIVE && forceAccountSelect) {
            builder.appendQueryParameter("prompt", "select_account consent")
        } else if (provider == CloudProvider.ONEDRIVE && forceAccountSelect) {
            builder.appendQueryParameter("prompt", "select_account")
        } else if (provider == CloudProvider.DROPBOX && forceAccountSelect) {
            builder.appendQueryParameter("force_reapprove", "true")
        }

        val uri = builder.build()
        return runCatching {
            val customTabs = CustomTabsIntent.Builder().setShowTitle(true).build()
            customTabs.launchUrl(context, uri)
            "Uruchomiono okno logowania ${provider.label} (state=$state)"
        }.recoverCatching {
            val browserIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(browserIntent)
            "Uruchomiono przegladarke logowania ${provider.label} (state=$state)"
        }
    }
}

object FileRevScannerEngine {
    fun formatBytes(bytes: Long): String {
        val safe = max(0L, bytes)
        if (safe < 1024L) return "$safe B"
        val kb = safe / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun formatDate(millis: Long): String {
        val sdf = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("pl", "PL"))
        return sdf.format(Date(millis))
    }

    fun scanDeviceStorage(
        sourceName: String = "Internal Storage + Media",
        maxFilesCap: Int = 8000
    ): ScanReport {
        val roots = linkedSetOf<File>()
        val primaryExt = Environment.getExternalStorageDirectory()
        if (primaryExt != null && primaryExt.exists()) roots.add(primaryExt)
        for (sub in listOf("Download", "Documents", "DCIM", "Pictures", "Music", "Movies")) {
            val f = File(primaryExt, sub)
            if (f.exists()) roots.add(f)
        }

        val files = ArrayList<ScannedFileItem>(min(maxFilesCap, 2048))
        val folderBytes = HashMap<String, Long>()
        val folderSet = HashSet<String>()
        val stack = ArrayDeque<File>()
        for (r in roots) stack.add(r)

        var totalBytes = 0L
        while (stack.isNotEmpty() && files.size < maxFilesCap) {
            val current = stack.removeLast()
            val children = runCatching { current.listFiles() }.getOrNull() ?: continue
            for (child in children) {
                if (files.size >= maxFilesCap) break
                val name = child.name
                val isHidden = name.startsWith(".")
                if (child.isDirectory) {
                    folderSet.add(child.absolutePath)
                    if (!isHidden) {
                        stack.add(child)
                    }
                } else if (child.isFile) {
                    val len = runCatching { child.length() }.getOrDefault(0L)
                    totalBytes += len
                    val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    val dotExt = if (ext.isNotEmpty()) ".$ext" else ".bin"
                    val parentPath = child.parentFile?.absolutePath ?: "Root"
                    folderBytes[parentPath] = (folderBytes[parentPath] ?: 0L) + len
                    val mod = runCatching { child.lastModified() }.getOrDefault(System.currentTimeMillis())
                    val created = mod
                    val category = classifyCategory(ext, len, isHidden, mod)
                    val fp = "$name|$len|$dotExt"
                    files.add(
                        ScannedFileItem(
                            name = name,
                            path = child.absolutePath,
                            parentFolder = parentPath,
                            sizeBytes = len,
                            createdMillis = created,
                            modifiedMillis = mod,
                            extension = dotExt,
                            category = category,
                            sourceLabel = sourceName,
                            fingerprint = fp,
                            isHidden = isHidden
                        )
                    )
                }
            }
        }

        val groupedByFp = files.groupBy { it.fingerprint }
        val dupGroups = groupedByFp.values
            .filter { it.size >= 2 }
            .sortedByDescending { list -> list.sumOf { it.sizeBytes } }
            .mapIndexed { idx, list ->
                val sum = list.sumOf { it.sizeBytes }
                val sample = list.first()
                DuplicateGroup(
                    id = "dup_$idx",
                    title = "${list.size} identical copies",
                    subtitle = "Only names, dates or locations differ • ${formatBytes(sum)} total (${sample.name})",
                    totalBytes = sum,
                    items = list
                )
            }

        val dupFilesCount = dupGroups.sumOf { it.items.size }
        val dupBytes = dupGroups.sumOf { it.totalBytes }
        val hiddenFiles = files.filter { it.isHidden }
        val emptyFiles = files.filter { it.sizeBytes == 0L }
        val oneYearAgo = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(365)
        val olderFiles = files.filter { it.modifiedMillis < oneYearAgo }
        val tempFiles = files.filter {
            it.extension in setOf(".tmp", ".temp", ".log", ".bak", ".cache", ".part") ||
                it.path.contains("/cache/", ignoreCase = true)
        }

        val categories = listOf(
            CategoryMetric("Duplicates", "Identical copies found across folders", dupFilesCount, dupBytes),
            CategoryMetric("Hidden", "Dot-prefixed hidden files", hiddenFiles.size, hiddenFiles.sumOf { it.sizeBytes }),
            CategoryMetric("Empty", "Zero-byte files", emptyFiles.size, 0L),
            CategoryMetric("Older than 1 Year", "Files untouched for over 365 days", olderFiles.size, olderFiles.sumOf { it.sizeBytes }),
            CategoryMetric("Temporary", "Cache, logs, temp & partial files", tempFiles.size, tempFiles.sumOf { it.sizeBytes }),
            CategoryMetric("All Files", "Complete scanned file index", files.size, totalBytes)
        )

        val topFolders = folderBytes.entries
            .sortedByDescending { it.value }
            .take(10)
            .map { it.key to it.value }

        val extensions = files
            .map { it.extension }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()

        val capacity = max(totalBytes * 2L, 15L * 1024L * 1024L * 1024L)
        val nowStr = SimpleDateFormat("MMM dd, HH:mm", Locale.US).format(Date())

        return ScanReport(
            sourceName = sourceName,
            totalFiles = files.size,
            totalFolders = folderSet.size,
            totalBytes = totalBytes,
            capacityBytes = capacity,
            lastScanFormatted = nowStr,
            allFiles = files,
            duplicateGroups = dupGroups,
            categories = categories,
            topFolders = topFolders,
            extensions = extensions
        )
    }

    private fun classifyCategory(ext: String, sizeBytes: Long, isHidden: Boolean, modifiedMillis: Long): String {
        if (sizeBytes == 0L) return "Empty"
        if (isHidden) return "Hidden"
        val oneYearAgo = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(365)
        if (modifiedMillis < oneYearAgo) return "Older than 1 Year"
        if (ext in setOf("tmp", "temp", "log", "bak", "cache")) return "Temporary"
        return "All Files"
    }

    fun exportFilesToCsv(context: Context, items: List<ScannedFileItem>, prefix: String = "filerevpulse_export"): Result<File> {
        return runCatching {
            val outDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "FileRevPulse_Exports")
            if (!outDir.exists()) outDir.mkdirs()
            val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val outFile = File(outDir, "${prefix}_${ts}.csv")
            val sb = StringBuilder()
            sb.append("Name,Extension,SizeBytes,Created,Modified,ParentFolder,FullPath,Source\n")
            for (item in items) {
                fun esc(s: String): String = "\"" + s.replace("\"", "\"\"") + "\""
                sb.append(esc(item.name)).append(",")
                    .append(esc(item.extension)).append(",")
                    .append(item.sizeBytes).append(",")
                    .append(esc(formatDate(item.createdMillis))).append(",")
                    .append(esc(formatDate(item.modifiedMillis))).append(",")
                    .append(esc(item.parentFolder)).append(",")
                    .append(esc(item.path)).append(",")
                    .append(esc(item.sourceLabel)).append("\n")
            }
            outFile.writeText(sb.toString(), Charsets.UTF_8)
            outFile
        }.recoverCatching {
            val fallback = File(context.cacheDir, "${prefix}_${System.currentTimeMillis()}.csv")
            fallback.writeText("Name,SizeBytes,Path\n" + items.joinToString("\n") { "\"${it.name}\",${it.sizeBytes},\"${it.path}\"" }, Charsets.UTF_8)
            fallback
        }
    }

    fun sha256Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(12)
    }
}
