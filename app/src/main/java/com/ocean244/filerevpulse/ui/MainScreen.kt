package com.ocean244.filerevpulse.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ocean244.filerevpulse.BuildConfig
import com.ocean244.filerevpulse.engine.CloudAuthLauncher
import com.ocean244.filerevpulse.engine.CloudProvider
import com.ocean244.filerevpulse.engine.FileRevScannerEngine
import com.ocean244.filerevpulse.engine.NavSection
import com.ocean244.filerevpulse.engine.ScanReport
import com.ocean244.filerevpulse.engine.ScannedFileItem
import com.ocean244.filerevpulse.engine.StorageAccessHelper
import java.io.File
import kotlin.math.min

private val SidebarNavy = Color(0xFF1F254B)
private val SidebarActive = Color(0xFF333D75)
private val OuterSlate = Color(0xFFE6E9F2)
private val CardWhite = Color(0xFFFFFFFF)
private val SoftTint = Color(0xFFF3F5FA)
private val PrimaryIndigo = Color(0xFF4338CA)
private val ActionBlue = Color(0xFF2563EB)
private val AccentPink = Color(0xFFEC4899)
private val AccentPurple = Color(0xFF7C3AED)
private val AccentCyan = Color(0xFF06B6D4)
private val TextDark = Color(0xFF111827)
private val TextMuted = Color(0xFF6B7280)

@Composable
fun MainScreen(
    variantTitle: String = BuildConfig.VARIANT_TITLE,
    oauthCallbackUri: String? = null
) {
    val context = LocalContext.current
    var activeSection by remember { mutableStateOf(NavSection.SUMMARY) }
    var selectedSource by remember { mutableStateOf("My Drive + Local Storage") }
    var report by remember { mutableStateOf<ScanReport?>(null) }
    var bannerMessage by remember { mutableStateOf<String?>(null) }
    var exportHistory by remember { mutableStateOf<List<String>>(emptyList()) }
    var showExportMenu by remember { mutableStateOf(false) }
    var showSourceMenu by remember { mutableStateOf(false) }

    var minSizeMbText by remember { mutableStateOf("1") }
    var olderThanFilter by remember { mutableStateOf("1 Year") }
    var selectedExtension by remember { mutableStateOf("All") }
    var showExtMenu by remember { mutableStateOf(false) }
    var selectedCategoryFilter by remember { mutableStateOf<String?>(null) }

    val selectedPaths = remember { mutableStateMapOf<String, Boolean>() }

    var gdriveClientId by remember { mutableStateOf(BuildConfig.GDRIVE_CLIENT_ID) }
    var onedriveClientId by remember { mutableStateOf(BuildConfig.ONEDRIVE_CLIENT_ID) }
    var dropboxClientId by remember { mutableStateOf(BuildConfig.DROPBOX_CLIENT_ID) }
    var requireLoginEveryScan by remember { mutableStateOf(true) }
    var hasFullAccess by remember { mutableStateOf(StorageAccessHelper.hasFullStorageAccess(context)) }

    fun triggerScan(sourceOverride: String? = null, promptCloudLogin: Boolean = false) {
        hasFullAccess = StorageAccessHelper.hasFullStorageAccess(context)
        val targetSource = sourceOverride ?: selectedSource
        selectedSource = targetSource

        if (promptCloudLogin && requireLoginEveryScan) {
            val provider = when {
                targetSource.contains("OneDrive", ignoreCase = true) -> CloudProvider.ONEDRIVE
                targetSource.contains("Dropbox", ignoreCase = true) -> CloudProvider.DROPBOX
                targetSource.contains("Drive", ignoreCase = true) -> CloudProvider.GOOGLE_DRIVE
                else -> null
            }
            if (provider != null) {
                val cid = when (provider) {
                    CloudProvider.GOOGLE_DRIVE -> gdriveClientId
                    CloudProvider.ONEDRIVE -> onedriveClientId
                    CloudProvider.DROPBOX -> dropboxClientId
                }
                val authRes = CloudAuthLauncher.launchLogin(context, provider, cid, forceAccountSelect = true)
                bannerMessage = authRes.getOrElse { it.message ?: "Blad logowania chmurowego" }
            }
        }

        val fresh = FileRevScannerEngine.scanDeviceStorage(sourceName = targetSource)
        report = fresh
        if (bannerMessage == null) {
            bannerMessage = "Przeskanowano ${fresh.totalFiles} plikow (${FileRevScannerEngine.formatBytes(fresh.totalBytes)}) • ${fresh.lastScanFormatted}"
        }
    }

    LaunchedEffect(Unit) {
        triggerScan(sourceOverride = selectedSource, promptCloudLogin = false)
    }

    LaunchedEffect(oauthCallbackUri) {
        if (!oauthCallbackUri.isNullOrBlank()) {
            bannerMessage = "Odebrano zwrot autoryzacji OAuth: $oauthCallbackUri"
        }
    }

    val currentReport = report

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(OuterSlate)
    ) {
        Column(
            modifier = Modifier
                .width(60.dp)
                .fillMaxHeight()
                .background(SidebarNavy)
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(PrimaryIndigo),
                    contentAlignment = Alignment.Center
                ) {
                    Text("FR", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }

                SidebarIconBtn(activeSection == NavSection.SUMMARY, Icons.Outlined.PieChart, "Summary") { activeSection = NavSection.SUMMARY }
                SidebarIconBtn(activeSection == NavSection.CATEGORIES, Icons.Outlined.Description, "Categories") { activeSection = NavSection.CATEGORIES }
                SidebarIconBtn(activeSection == NavSection.DUPLICATES, Icons.Outlined.ContentCopy, "Duplicates") { activeSection = NavSection.DUPLICATES }
                SidebarIconBtn(activeSection == NavSection.BY_TYPE, Icons.Outlined.GridView, "By Type") { activeSection = NavSection.BY_TYPE }
                SidebarIconBtn(activeSection == NavSection.CLOUD_ACCOUNTS, Icons.Outlined.CloudQueue, "Cloud & Storage") { activeSection = NavSection.CLOUD_ACCOUNTS }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(ActionBlue)
                        .clickable { triggerScan(promptCloudLogin = true) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Scan", tint = Color.White)
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(start = 6.dp, top = 8.dp, end = 8.dp, bottom = 8.dp)
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
                color = CardWhite,
                shadowElevation = 2.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "filerevpulse • $variantTitle",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = TextDark,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Box {
                            Text(
                                text = "Scanned: $selectedSource ▾",
                                fontSize = 12.sp,
                                color = PrimaryIndigo,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clickable { showSourceMenu = true }
                            )
                            DropdownMenu(
                                expanded = showSourceMenu,
                                onDismissRequest = { showSourceMenu = false }
                            ) {
                                for (src in listOf(
                                    "My Drive + Local Storage",
                                    "Google Drive (Login)",
                                    "OneDrive (Login)",
                                    "Dropbox (Login)",
                                    "Internal Storage Only"
                                )) {
                                    DropdownMenuItem(
                                        text = { Text(src) },
                                        onClick = {
                                            showSourceMenu = false
                                            triggerScan(sourceOverride = src, promptCloudLogin = true)
                                        }
                                    )
                                }
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = { activeSection = NavSection.CLOUD_ACCOUNTS },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text("Cloud / Access", fontSize = 11.sp)
                    }
                }
            }

            bannerMessage?.let { msg ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = SoftTint
                ) {
                    Text(
                        text = msg,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        fontSize = 12.sp,
                        color = TextDark
                    )
                }
            }

            if (!hasFullAccess) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFFFEF3C7)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Wymagany pelny dostep do pamieci wewnetrznej",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextDark,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = { StorageAccessHelper.openAllFilesAccessSettings(context) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("Nadaj", fontSize = 11.sp)
                        }
                    }
                }
            }

            Surface(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp),
                color = CardWhite,
                shadowElevation = 2.dp
            ) {
                if (currentReport == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Skanowanie pamieci...")
                    }
                } else {
                    when (activeSection) {
                        NavSection.SUMMARY -> StorageSummaryView(
                            report = currentReport,
                            onOpenSection = { activeSection = it },
                            onSelectCategory = { cat ->
                                selectedCategoryFilter = cat
                                activeSection = NavSection.CATEGORIES
                            },
                            onRescan = { triggerScan(promptCloudLogin = true) }
                        )

                        NavSection.CATEGORIES -> FilesByCategoryView(
                            report = currentReport,
                            selectedCategory = selectedCategoryFilter,
                            onCategoryChange = { selectedCategoryFilter = it },
                            minSizeMbText = minSizeMbText,
                            onMinSizeMbChange = { minSizeMbText = it },
                            olderThanFilter = olderThanFilter,
                            onOlderThanChange = { olderThanFilter = it },
                            selectedExtension = selectedExtension,
                            onExtensionChange = { selectedExtension = it },
                            showExtMenu = showExtMenu,
                            onToggleExtMenu = { showExtMenu = it },
                            selectedPaths = selectedPaths,
                            onExportCsv = { itemsToExport, prefix ->
                                val res = FileRevScannerEngine.exportFilesToCsv(context, itemsToExport, prefix)
                                res.onSuccess { f ->
                                    exportHistory = listOf("${f.name} (${FileRevScannerEngine.formatBytes(f.length())})") + exportHistory
                                    bannerMessage = "Wyeksportowano CSV: ${f.absolutePath}"
                                }.onFailure { err ->
                                    bannerMessage = "Blad eksportu CSV: ${err.message}"
                                }
                            },
                            onDeleteSelected = {
                                val toRemove = selectedPaths.filterValues { it }.keys.toList()
                                var removedCount = 0
                                for (p in toRemove) {
                                    val target = File(p)
                                    if (target.exists() && target.delete()) removedCount++
                                    selectedPaths.remove(p)
                                }
                                triggerScan(promptCloudLogin = false)
                                bannerMessage = "Usunieto plikow: $removedCount"
                            }
                        )

                        NavSection.DUPLICATES -> DuplicateFilesView(
                            report = currentReport,
                            selectedPaths = selectedPaths,
                            showExportMenu = showExportMenu,
                            onToggleExportMenu = { showExportMenu = it },
                            exportHistory = exportHistory,
                            onExportCsv = { itemsToExport, prefix ->
                                val res = FileRevScannerEngine.exportFilesToCsv(context, itemsToExport, prefix)
                                res.onSuccess { f ->
                                    exportHistory = listOf("${f.name} (${FileRevScannerEngine.formatBytes(f.length())})") + exportHistory
                                    bannerMessage = "Wyeksportowano CSV: ${f.absolutePath}"
                                }.onFailure { err ->
                                    bannerMessage = "Blad eksportu CSV: ${err.message}"
                                }
                            },
                            onMoveSelected = { targetSubfolder ->
                                val baseDir = File(
                                    android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS),
                                    targetSubfolder
                                )
                                if (!baseDir.exists()) baseDir.mkdirs()
                                var moved = 0
                                val chosen = selectedPaths.filterValues { it }.keys.toList()
                                for (p in chosen) {
                                    val src = File(p)
                                    val dst = File(baseDir, src.name)
                                    if (src.exists() && src.renameTo(dst)) moved++
                                    selectedPaths.remove(p)
                                }
                                triggerScan(promptCloudLogin = false)
                                bannerMessage = "Przeniesiono do ${baseDir.absolutePath}: $moved plikow"
                            },
                            onDeleteSelected = {
                                val chosen = selectedPaths.filterValues { it }.keys.toList()
                                var deleted = 0
                                for (p in chosen) {
                                    val f = File(p)
                                    if (f.exists() && f.delete()) deleted++
                                    selectedPaths.remove(p)
                                }
                                triggerScan(promptCloudLogin = false)
                                bannerMessage = "Usunieto duplikatow: $deleted"
                            }
                        )

                        NavSection.BY_TYPE -> FilesByTypeView(
                            report = currentReport,
                            selectedPaths = selectedPaths,
                            onExportCsv = { itemsToExport ->
                                val res = FileRevScannerEngine.exportFilesToCsv(context, itemsToExport, "by_type")
                                res.onSuccess { f -> bannerMessage = "Wyeksportowano CSV: ${f.absolutePath}" }
                            }
                        )

                        NavSection.CLOUD_ACCOUNTS -> CloudAndStorageView(
                            hasFullAccess = hasFullAccess,
                            onRequestFullAccess = { StorageAccessHelper.openAllFilesAccessSettings(context) },
                            requireLoginEveryScan = requireLoginEveryScan,
                            onToggleRequireLoginEveryScan = { requireLoginEveryScan = it },
                            gdriveClientId = gdriveClientId,
                            onGdriveClientIdChange = { gdriveClientId = it },
                            onedriveClientId = onedriveClientId,
                            onOnedriveClientIdChange = { onedriveClientId = it },
                            dropboxClientId = dropboxClientId,
                            onDropboxClientIdChange = { dropboxClientId = it },
                            onLoginProvider = { provider ->
                                val cid = when (provider) {
                                    CloudProvider.GOOGLE_DRIVE -> gdriveClientId
                                    CloudProvider.ONEDRIVE -> onedriveClientId
                                    CloudProvider.DROPBOX -> dropboxClientId
                                }
                                val res = CloudAuthLauncher.launchLogin(context, provider, cid, forceAccountSelect = true)
                                bannerMessage = res.getOrElse { it.message ?: "Blad logowania" }
                            },
                            onScanSourceNow = { src ->
                                activeSection = NavSection.SUMMARY
                                triggerScan(sourceOverride = src, promptCloudLogin = false)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SidebarIconBtn(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) SidebarActive else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) Color.White else Color(0xFFB6C0E8)
        )
    }
}

@Composable
private fun StorageSummaryView(
    report: ScanReport,
    onOpenSection: (NavSection) -> Unit,
    onSelectCategory: (String) -> Unit,
    onRescan: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Text("Storage Summary", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextDark)
                Text(
                    text = "${report.totalFiles} FILES SCANNED  ${FileRevScannerEngine.formatBytes(report.totalBytes)}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextMuted
                )
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = CardWhite),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier.border(1.dp, Color(0xFFE5E7EB), RoundedCornerShape(14.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Storage Overview", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextDark)
                        Text(
                            text = "Last scan: ${report.lastScanFormatted} • ${report.totalFolders} folders",
                            fontSize = 11.sp,
                            color = TextMuted
                        )
                    }

                    val pct = if (report.capacityBytes > 0) {
                        min(100f, (report.totalBytes.toFloat() / report.capacityBytes.toFloat()) * 100f)
                    } else 0f

                    Text(
                        text = "${FileRevScannerEngine.formatBytes(report.totalBytes)} of ${FileRevScannerEngine.formatBytes(report.capacityBytes)} indexed • ${String.format("%.1f", pct)}%",
                        fontSize = 12.sp,
                        color = TextMuted
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFE5E7EB))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth((pct / 100f).coerceIn(0.03f, 1f))
                                .fillMaxHeight()
                                .background(AccentPink)
                        )
                    }

                    val dupBytes = report.categories.firstOrNull { it.name == "Duplicates" }?.totalBytes ?: 0L
                    val olderBytes = report.categories.firstOrNull { it.name == "Older than 1 Year" }?.totalBytes ?: 0L
                    val otherBytes = (report.totalBytes - dupBytes - olderBytes).coerceAtLeast(1L)
                    val sumSlices = (dupBytes + olderBytes + otherBytes).coerceAtLeast(1L).toFloat()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Box(modifier = Modifier.size(136.dp), contentAlignment = Alignment.Center) {
                            Canvas(modifier = Modifier.size(136.dp)) {
                                val stroke = Stroke(width = 24.dp.toPx(), cap = StrokeCap.Butt)
                                val pad = 12.dp.toPx()
                                val arcSize = Size(size.width - pad * 2, size.height - pad * 2)
                                val topLeft = Offset(pad, pad)
                                var startAngle = -90f

                                val slices = listOf(
                                    (otherBytes / sumSlices) * 360f to AccentPurple,
                                    (dupBytes / sumSlices) * 360f to AccentPink,
                                    (olderBytes / sumSlices) * 360f to AccentCyan
                                )
                                for ((sweep, color) in slices) {
                                    drawArc(
                                        color = color,
                                        startAngle = startAngle,
                                        sweepAngle = sweep,
                                        useCenter = false,
                                        topLeft = topLeft,
                                        size = arcSize,
                                        style = stroke
                                    )
                                    startAngle += sweep
                                }
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = FileRevScannerEngine.formatBytes(report.totalBytes),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = TextDark
                                )
                                Text("SCANNED", fontSize = 10.sp, color = TextMuted)
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LegendRow(AccentPurple, "Active & Media", FileRevScannerEngine.formatBytes(otherBytes))
                            LegendRow(AccentPink, "Duplicates", FileRevScannerEngine.formatBytes(dupBytes))
                            LegendRow(AccentCyan, "Older > 1 Yr", FileRevScannerEngine.formatBytes(olderBytes))
                        }
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = SoftTint),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Popular Categories", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextDark)
                    val quickCats = listOf("Duplicates", "Hidden", "Empty", "Older than 1 Year")
                    for (pair in quickCats.chunked(2)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            for (catName in pair) {
                                val metric = report.categories.firstOrNull { it.name == catName }
                                Card(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            if (catName == "Duplicates") onOpenSection(NavSection.DUPLICATES)
                                            else onSelectCategory(catName)
                                        },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = CardDefaults.cardColors(containerColor = CardWhite)
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(catName, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = PrimaryIndigo)
                                        Text("${metric?.fileCount ?: 0} Files", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = TextDark)
                                        Text("${FileRevScannerEngine.formatBytes(metric?.totalBytes ?: 0L)} in category", fontSize = 11.sp, color = TextMuted)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = CardWhite),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Color(0xFFE5E7EB), RoundedCornerShape(14.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Storage Analyzer - Top 10", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextDark)
                        Text(
                            text = "See More",
                            fontSize = 12.sp,
                            color = PrimaryIndigo,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable { onOpenSection(NavSection.CATEGORIES) }
                        )
                    }
                    if (report.topFolders.isEmpty()) {
                        Text("Brak folderow do wyswietlenia — kliknij odswiezanie.", fontSize = 12.sp, color = TextMuted)
                    } else {
                        report.topFolders.forEachIndexed { index, (folderPath, bytes) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${index + 1}. $folderPath",
                                    fontSize = 12.sp,
                                    color = TextDark,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = FileRevScannerEngine.formatBytes(bytes),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ActionBlue
                                )
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = onRescan,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Skanuj ponownie z autoryzacja")
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendRow(color: Color, label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(color))
            Text(label, fontSize = 12.sp, color = TextDark)
        }
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextMuted)
    }
}

@Composable
private fun FilesByCategoryView(
    report: ScanReport,
    selectedCategory: String?,
    onCategoryChange: (String?) -> Unit,
    minSizeMbText: String,
    onMinSizeMbChange: (String) -> Unit,
    olderThanFilter: String,
    onOlderThanChange: (String) -> Unit,
    selectedExtension: String,
    onExtensionChange: (String) -> Unit,
    showExtMenu: Boolean,
    onToggleExtMenu: (Boolean) -> Unit,
    selectedPaths: MutableMap<String, Boolean>,
    onExportCsv: (List<ScannedFileItem>, String) -> Unit,
    onDeleteSelected: () -> Unit
) {
    val minBytes = ((minSizeMbText.toDoubleOrNull() ?: 0.0) * 1024.0 * 1024.0).toLong()
    val filtered = report.allFiles.filter { item ->
        val matchesCat = selectedCategory == null || selectedCategory == "All Files" || item.category == selectedCategory
        val matchesSize = item.sizeBytes >= minBytes
        val matchesExt = selectedExtension == "All" || item.extension.equals(selectedExtension, ignoreCase = true)
        matchesCat && matchesSize && matchesExt
    }
    val checkedCount = selectedPaths.count { it.value }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Files by Category", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextDark)
                Text(
                    text = "${report.totalFiles} FILES  ${FileRevScannerEngine.formatBytes(report.totalBytes)}",
                    fontSize = 11.sp,
                    color = TextMuted
                )
            }
        }

        items(report.categories) { cat ->
            val active = selectedCategory == cat.name
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onCategoryChange(if (active) null else cat.name) },
                colors = CardDefaults.cardColors(containerColor = if (active) SoftTint else CardWhite),
                shape = RoundedCornerShape(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(cat.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = PrimaryIndigo)
                        Text(cat.description, fontSize = 11.sp, color = TextMuted)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(FileRevScannerEngine.formatBytes(cat.totalBytes), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TextDark)
                        Text("${cat.fileCount} Files", fontSize = 11.sp, color = TextMuted)
                    }
                }
            }
            HorizontalDivider(color = Color(0xFFF3F4F6))
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Larger than", fontSize = 13.sp, color = TextDark)
                    OutlinedTextField(
                        value = minSizeMbText,
                        onValueChange = onMinSizeMbChange,
                        singleLine = true,
                        modifier = Modifier.width(84.dp)
                    )
                    Text("MB", fontSize = 13.sp, color = TextDark)
                }

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (period in listOf("All Time", "6 Months", "1 Year", "2 Years")) {
                        FilterChip(
                            selected = olderThanFilter == period,
                            onClick = { onOlderThanChange(period) },
                            label = { Text("Older: $period", fontSize = 11.sp) }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        OutlinedButton(onClick = { onToggleExtMenu(true) }) {
                            Icon(Icons.Outlined.FilterAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Type: $selectedExtension", fontSize = 12.sp)
                        }
                        DropdownMenu(expanded = showExtMenu, onDismissRequest = { onToggleExtMenu(false) }) {
                            DropdownMenuItem(
                                text = { Text("All") },
                                onClick = { onExtensionChange("All"); onToggleExtMenu(false) }
                            )
                            for (ext in report.extensions.take(40)) {
                                DropdownMenuItem(
                                    text = { Text(ext) },
                                    onClick = { onExtensionChange(ext); onToggleExtMenu(false) }
                                )
                            }
                        }
                    }

                    Button(
                        onClick = { onExportCsv(filtered, "filtered_files") },
                        colors = ButtonDefaults.buttonColors(containerColor = ActionBlue)
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Export CSV (${filtered.size})", fontSize = 12.sp)
                    }

                    if (checkedCount > 0) {
                        Button(
                            onClick = onDeleteSelected,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                        ) {
                            Text("Delete ($checkedCount)", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        items(filtered.take(150)) { item ->
            FileRowCard(
                item = item,
                checked = selectedPaths[item.path] == true,
                onCheckedChange = { selectedPaths[item.path] = it }
            )
        }
    }
}

@Composable
private fun DuplicateFilesView(
    report: ScanReport,
    selectedPaths: MutableMap<String, Boolean>,
    showExportMenu: Boolean,
    onToggleExportMenu: (Boolean) -> Unit,
    exportHistory: List<String>,
    onExportCsv: (List<ScannedFileItem>, String) -> Unit,
    onMoveSelected: (String) -> Unit,
    onDeleteSelected: () -> Unit
) {
    val allDupItems = remember(report) { report.duplicateGroups.flatMap { it.items } }
    val allSelected = allDupItems.isNotEmpty() && allDupItems.all { selectedPaths[it.path] == true }
    val selectedCount = selectedPaths.count { it.value }
    val selectedBytes = allDupItems.filter { selectedPaths[it.path] == true }.sumOf { it.sizeBytes }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Duplicate Files", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextDark)
                Text(
                    text = "Identical files grouped together across your storage. Keep at least one copy before deleting.",
                    fontSize = 12.sp,
                    color = TextMuted
                )

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            val nextState = !allSelected
                            for (it in allDupItems) selectedPaths[it.path] = nextState
                        }
                    ) {
                        Checkbox(checked = allSelected, onCheckedChange = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Select All", fontSize = 12.sp)
                    }

                    Button(
                        onClick = { onMoveSelected("FileRevPulse_Duplicates_Moved") },
                        enabled = selectedCount > 0,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4F46E5))
                    ) {
                        Icon(Icons.Outlined.DriveFileMove, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Move", fontSize = 12.sp)
                    }

                    Button(
                        onClick = onDeleteSelected,
                        enabled = selectedCount > 0,
                        colors = ButtonDefaults.buttonColors(containerColor = ActionBlue)
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Delete", fontSize = 12.sp)
                    }

                    Box {
                        Button(
                            onClick = { onToggleExportMenu(true) },
                            colors = ButtonDefaults.buttonColors(containerColor = ActionBlue)
                        ) {
                            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Export CSV ▾", fontSize = 12.sp)
                        }
                        DropdownMenu(expanded = showExportMenu, onDismissRequest = { onToggleExportMenu(false) }) {
                            DropdownMenuItem(
                                text = { Text("Download CSV (${allDupItems.size} duplicates)") },
                                onClick = {
                                    onToggleExportMenu(false)
                                    onExportCsv(allDupItems, "duplicates")
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("View export history (${exportHistory.size})") },
                                onClick = {
                                    onToggleExportMenu(false)
                                    onExportCsv(allDupItems, "export_history_snapshot")
                                }
                            )
                        }
                    }
                }

                if (selectedCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFFEEF2FF),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "$selectedCount selected • ${FileRevScannerEngine.formatBytes(selectedBytes)}",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PrimaryIndigo
                        )
                    }
                }
            }
        }

        if (report.duplicateGroups.isEmpty()) {
            item {
                Text("Brak wykrytych duplikatow w aktualnie przeskanowanym zakresie.", fontSize = 13.sp, color = TextMuted)
            }
        } else {
            items(report.duplicateGroups, key = { it.id }) { group ->
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = CardWhite),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color(0xFFDDE3F0), RoundedCornerShape(12.dp))
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFFDBEAFE))
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Column {
                                Text(group.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextDark)
                                Text(group.subtitle, fontSize = 11.sp, color = TextMuted)
                            }
                        }

                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            for (item in group.items) {
                                FileRowCard(
                                    item = item,
                                    checked = selectedPaths[item.path] == true,
                                    onCheckedChange = { selectedPaths[item.path] = it }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilesByTypeView(
    report: ScanReport,
    selectedPaths: MutableMap<String, Boolean>,
    onExportCsv: (List<ScannedFileItem>) -> Unit
) {
    val byExt = remember(report) {
        report.allFiles
            .groupBy { it.extension }
            .entries
            .sortedByDescending { entry -> entry.value.sumOf { it.sizeBytes } }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Files By Type", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextDark)
                Button(
                    onClick = { onExportCsv(report.allFiles) },
                    colors = ButtonDefaults.buttonColors(containerColor = ActionBlue)
                ) {
                    Text("Export CSV", fontSize = 12.sp)
                }
            }
        }

        items(byExt.take(40)) { (ext, items) ->
            val sum = items.sumOf { it.sizeBytes }
            Card(
                shape = RoundedCornerShape(10.dp),
                colors = CardDefaults.cardColors(containerColor = SoftTint),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(ext, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextDark)
                        Text("${items.size} files", fontSize = 11.sp, color = TextMuted)
                    }
                    Text(FileRevScannerEngine.formatBytes(sum), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = PrimaryIndigo)
                }
            }
            items.take(5).forEach { fileItem ->
                FileRowCard(
                    item = fileItem,
                    checked = selectedPaths[fileItem.path] == true,
                    onCheckedChange = { selectedPaths[fileItem.path] = it }
                )
            }
        }
    }
}

@Composable
private fun CloudAndStorageView(
    hasFullAccess: Boolean,
    onRequestFullAccess: () -> Unit,
    requireLoginEveryScan: Boolean,
    onToggleRequireLoginEveryScan: (Boolean) -> Unit,
    gdriveClientId: String,
    onGdriveClientIdChange: (String) -> Unit,
    onedriveClientId: String,
    onOnedriveClientIdChange: (String) -> Unit,
    dropboxClientId: String,
    onDropboxClientIdChange: (String) -> Unit,
    onLoginProvider: (CloudProvider) -> Unit,
    onScanSourceNow: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Cloud & Storage Access", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextDark)
        }

        item {
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = SoftTint),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.Security, contentDescription = null, tint = PrimaryIndigo)
                        Text(
                            text = if (hasFullAccess) "Pelny dostep do pamieci: AKTYWNY" else "Pelny dostep do pamieci: WYMAGA AKTYWACJI",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = TextDark
                        )
                    }
                    Text(
                        text = "Aplikacja posiada zadeklarowane uprawnienia MANAGE_EXTERNAL_STORAGE, READ/WRITE_EXTERNAL_STORAGE oraz READ_MEDIA_*.",
                        fontSize = 12.sp,
                        color = TextMuted
                    )
                    Button(
                        onClick = onRequestFullAccess,
                        colors = ButtonDefaults.buttonColors(containerColor = PrimaryIndigo)
                    ) {
                        Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Otworz ustawienia pelnego dostepu do plikow", fontSize = 12.sp)
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Wymagaj logowania konta przy kazdym skanowaniu chmury",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextDark,
                    modifier = Modifier.weight(1f)
                )
                Switch(checked = requireLoginEveryScan, onCheckedChange = onToggleRequireLoginEveryScan)
            }
        }

        item {
            ProviderLoginCard(
                title = "Google Drive",
                clientId = gdriveClientId,
                onClientIdChange = onGdriveClientIdChange,
                onLogin = { onLoginProvider(CloudProvider.GOOGLE_DRIVE) },
                onScan = { onScanSourceNow("Google Drive + Local") }
            )
        }

        item {
            ProviderLoginCard(
                title = "OneDrive",
                clientId = onedriveClientId,
                onClientIdChange = onOnedriveClientIdChange,
                onLogin = { onLoginProvider(CloudProvider.ONEDRIVE) },
                onScan = { onScanSourceNow("OneDrive + Local") }
            )
        }

        item {
            ProviderLoginCard(
                title = "Dropbox",
                clientId = dropboxClientId,
                onClientIdChange = onDropboxClientIdChange,
                onLogin = { onLoginProvider(CloudProvider.DROPBOX) },
                onScan = { onScanSourceNow("Dropbox + Local") }
            )
        }
    }
}

@Composable
private fun ProviderLoginCard(
    title: String,
    clientId: String,
    onClientIdChange: (String) -> Unit,
    onLogin: () -> Unit,
    onScan: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = CardWhite),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color(0xFFDDE3F0), RoundedCornerShape(12.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextDark)
            OutlinedTextField(
                value = clientId,
                onValueChange = onClientIdChange,
                label = { Text("$title OAuth Client ID") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onLogin,
                    colors = ButtonDefaults.buttonColors(containerColor = ActionBlue)
                ) {
                    Text("Zaloguj ($title)", fontSize = 12.sp)
                }
                OutlinedButton(onClick = onScan) {
                    Text("Skanuj z $title", fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun FileRowCard(
    item: ScannedFileItem,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(SoftTint)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.size(22.dp)
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = item.name,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = TextDark,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Modified: ${FileRevScannerEngine.formatDate(item.modifiedMillis)}",
                fontSize = 11.sp,
                color = TextMuted
            )
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color(0xFFE5E7EB)
            ) {
                Text(
                    text = item.parentFolder,
                    fontSize = 10.sp,
                    color = TextDark,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                }
            }
        }
        Text(
            text = FileRevScannerEngine.formatBytes(item.sizeBytes),
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = TextDark
        )
    }
}
