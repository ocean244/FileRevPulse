package com.ocean244.filerevpulse.scanner

import android.os.Environment
import com.ocean244.filerevpulse.data.ScannedEntry
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CsvExporter {
    fun exportToCsv(entries: List<ScannedEntry>): File {
        val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (!dir.exists()) dir.mkdirs()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val out = File(dir, "FileRevPulse_Export_$stamp.csv")
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

        val sb = StringBuilder()
        sb.append("Name,PathOrAccount,SizeBytes,Created,Modified,Type,Duplicate,Hidden\n")
        for (e in entries) {
            val safeName = "\"${e.name.replace("\"", "\"\"")}\""
            val safePath = "\"${e.pathOrAccount.replace("\"", "\"\"")}\""
            sb.append(
                "$safeName,$safePath,${e.sizeBytes},\"${fmt.format(Date(e.createdMs))}\",\"${fmt.format(Date(e.modifiedMs))}\",${if (e.isDirectory) "Folder" else e.mimeOrGroup},${e.isDuplicate},${e.isHidden}\n"
            )
        }
        out.writeText(sb.toString(), Charsets.UTF_8)
        return out
    }
}
