package com.ocean244.filerevpulse.scanner
import android.os.Environment
import com.ocean244.filerevpulse.cloud.CloudScanner
import com.ocean244.filerevpulse.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.util.ArrayDeque
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.FileVisitResult
import java.nio.file.attribute.BasicFileAttributes
object LocalScanner {
    suspend fun scanDeviceStorage(onProgress: (Int, Int, Long) -> Unit): ScanSummary = withContext(Dispatchers.IO) {
        val root = Environment.getExternalStorageDirectory(); val queue = ArrayDeque<File>(); queue.add(root)
        val entries = mutableListOf<ScannedEntry>(); var files = 0; var folders = 0; var bytes = 0L; var step = 0
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            val children = runCatching { current.listFiles() }.getOrNull() ?: continue
            for (child in children) {
                if (Files.isSymbolicLink(child.toPath())) continue
                val folder = child.isDirectory
                val size = if (folder) { folders++; queue.add(child); if (child.listFiles()?.isEmpty() == true) 0L else 1L } else { files++; child.length().also { bytes += it } }
                entries += ScannedEntry(child.absolutePath, child.name, child.parent ?: "/", size, child.lastModified(), child.lastModified(), folder, child.name.startsWith('.'), mimeOrGroup = if (folder) "Folder" else child.extension.ifBlank { "octet-stream" }.lowercase())
                if (++step % 150 == 0) onProgress(files, folders, bytes)
            }
        }
        onProgress(files, folders, bytes)
        val candidateSizes = entries.filter { !it.isDirectory && it.sizeBytes > 0 }.groupingBy { it.sizeBytes }.eachCount().filterValues { it > 1 }.keys
        val checked = entries.map { entry ->
            currentCoroutineContext().ensureActive()
            if (entry.isDirectory || entry.sizeBytes !in candidateSizes) entry else {
                val hash = runCatching {
                    val path = File(entry.id).toPath()
                    val before = Files.readAttributes(path, BasicFileAttributes::class.java, java.nio.file.LinkOption.NOFOLLOW_LINKS)
                    require(before.isRegularFile && before.size() == entry.sizeBytes && before.lastModifiedTime().toMillis() == entry.modifiedMs)
                    val digest = java.security.MessageDigest.getInstance("SHA-256")
                    Files.newInputStream(path, java.nio.file.LinkOption.NOFOLLOW_LINKS).use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) { currentCoroutineContext().ensureActive(); val count = input.read(buffer); if (count < 0) break; digest.update(buffer, 0, count) }
                    }
                    val after = Files.readAttributes(path, BasicFileAttributes::class.java, java.nio.file.LinkOption.NOFOLLOW_LINKS)
                    require(after.isRegularFile && after.size() == before.size() && after.lastModifiedTime() == before.lastModifiedTime())
                    "sha256:" + digest.digest().joinToString("") { "%02x".format(it) }
                }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else null }
                entry.copy(contentHash = hash)
            }
        }
        CloudScanner.buildSummary(ScanSource.LOCAL_STORAGE, files, folders, bytes, root.totalSpace.coerceAtLeast(1L), checked)
    }
    fun deleteEntries(entries: List<ScannedEntry>): Int {
        val root = Environment.getExternalStorageDirectory().toPath().toAbsolutePath().normalize()
        val realRoot = root.toRealPath()
        return entries.count { entry ->
            if (entry.source != ScanSource.LOCAL_STORAGE) return@count false
            runCatching {
                val path = File(entry.id).toPath().toAbsolutePath().normalize()
                require(path != root && path.startsWith(root) && !Files.isSymbolicLink(path))
                require(path.toRealPath().startsWith(realRoot))
                Files.walkFileTree(path, object : SimpleFileVisitor<Path>() {
                    override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult { Files.delete(file); return FileVisitResult.CONTINUE }
                    override fun postVisitDirectory(dir: Path, exc: java.io.IOException?): FileVisitResult { if (exc != null) throw exc; Files.delete(dir); return FileVisitResult.CONTINUE }
                })
                true
            }.getOrDefault(false)
        }
    }
}
