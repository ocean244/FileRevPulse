package com.ocean244.filerevpulse.data

enum class ScanSource(val label: String) {
    LOCAL_STORAGE("Pamiec wewnetrzna"),
    GOOGLE_DRIVE("Google Drive"),
    ONEDRIVE("OneDrive"),
    DROPBOX("Dropbox")
}

enum class CategoryFilter {
    ALL, DUPLICATES, HIDDEN, EMPTY_FILES, EMPTY_FOLDERS, OLDER_THAN_1Y
}

data class ScannedEntry(
    val id: String,
    val name: String,
    val pathOrAccount: String,
    val sizeBytes: Long,
    val createdMs: Long,
    val modifiedMs: Long,
    val isDirectory: Boolean = false,
    val isHidden: Boolean = false,
    val isDuplicate: Boolean = false,
    val mimeOrGroup: String = "Octet-Stream",
    val source: ScanSource = ScanSource.LOCAL_STORAGE,
    val selected: Boolean = false
)

data class CategoryBreakdown(
    val label: String,
    val sizeBytes: Long,
    val percentLabel: String,
    val colorHex: Long
)

data class ScanSummary(
    val source: ScanSource,
    val totalFiles: Int,
    val totalFolders: Int,
    val scannedBytes: Long,
    val quotaBytes: Long,
    val lastScanLabel: String,
    val duplicatesCount: Int,
    val duplicatesBytes: Long,
    val hiddenCount: Int,
    val emptyFilesCount: Int,
    val emptyFoldersCount: Int,
    val olderThanOneYearCount: Int,
    val breakdowns: List<CategoryBreakdown>,
    val topTen: List<Pair<String, Long>>,
    val entries: List<ScannedEntry>
)

data class CloudCredentials(
    val gdriveClientId: String = "",
    val onedriveClientId: String = "",
    val dropboxClientId: String = "",
    val gdriveToken: String = "",
    val onedriveToken: String = "",
    val dropboxToken: String = ""
)
