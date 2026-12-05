package com.ocean244.filerevpulse.engine

enum class CloudProvider(val label: String, val authBaseUrl: String, val scope: String) {
    GOOGLE_DRIVE("Google Drive", "https://accounts.google.com/o/oauth2/v2/auth", "https://www.googleapis.com/auth/drive.readonly"),
    ONEDRIVE("OneDrive", "https://login.microsoftonline.com/common/oauth2/v2.0/authorize", "Files.ReadWrite"),
    DROPBOX("Dropbox", "https://www.dropbox.com/oauth2/authorize", "files.metadata.read files.content.read")
}

enum class NavSection {
    SUMMARY,
    CATEGORIES,
    DUPLICATES,
    BY_TYPE,
    CLOUD_ACCOUNTS
}

data class ScannedFileItem(
    val name: String,
    val path: String,
    val parentFolder: String,
    val sizeBytes: Long,
    val createdMillis: Long,
    val modifiedMillis: Long,
    val extension: String,
    val category: String,
    val sourceLabel: String,
    val fingerprint: String,
    val isHidden: Boolean
)

data class DuplicateGroup(
    val id: String,
    val title: String,
    val subtitle: String,
    val totalBytes: Long,
    val items: List<ScannedFileItem>
)

data class CategoryMetric(
    val name: String,
    val description: String,
    val fileCount: Int,
    val totalBytes: Long
)

data class ScanReport(
    val sourceName: String,
    val totalFiles: Int,
    val totalFolders: Int,
    val totalBytes: Long,
    val capacityBytes: Long,
    val lastScanFormatted: String,
    val allFiles: List<ScannedFileItem>,
    val duplicateGroups: List<DuplicateGroup>,
    val categories: List<CategoryMetric>,
    val topFolders: List<Pair<String, Long>>,
    val extensions: List<String>
)
