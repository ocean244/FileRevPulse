package com.ocean244.filerevpulse.scanner
import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.ocean244.filerevpulse.data.ScannedEntry
import java.io.File
import java.io.Writer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
object CsvExporter {
    fun exportToCsv(context: Context, entries: List<ScannedEntry>): String {
        val name = "FileRevPulse_Export_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.csv"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "text/csv")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("Nie można utworzyć pliku CSV")
            try {
                (resolver.openOutputStream(uri) ?: error("Nie można otworzyć pliku CSV")).bufferedWriter(Charsets.UTF_8).use { writeCsv(it, entries) }
                values.clear(); values.put(MediaStore.Downloads.IS_PENDING, 0); resolver.update(uri, values, null, null)
            } catch (ex: Exception) { resolver.delete(uri, null, null); throw ex }
            return "Downloads/$name"
        }
        val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (!dir.exists() && !dir.mkdirs()) error("Nie można utworzyć katalogu Downloads")
        val out = File(dir, name)
        out.bufferedWriter(Charsets.UTF_8).use { writeCsv(it, entries) }
        return out.absolutePath
    }
    private fun writeCsv(writer: Writer, entries: List<ScannedEntry>) {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        fun csv(s: String) = "\"${s.replace("\"", "\"\"")}\""
        writer.append("Name,PathOrAccount,SizeBytes,Created,Modified,Type,Duplicate,Hidden\n")
        entries.forEach { e -> writer.append("${csv(e.name)},${csv(e.pathOrAccount)},${e.sizeBytes},${csv(fmt.format(Date(e.createdMs)))},${csv(fmt.format(Date(e.modifiedMs)))},${csv(if (e.isDirectory) "Folder" else e.mimeOrGroup)},${e.isDuplicate},${e.isHidden}\n") }
    }
}
