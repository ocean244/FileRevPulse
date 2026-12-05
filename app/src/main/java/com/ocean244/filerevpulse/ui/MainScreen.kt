package com.ocean244.filerevpulse.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ocean244.filerevpulse.cloud.CloudScanner
import com.ocean244.filerevpulse.data.*
import com.ocean244.filerevpulse.scanner.CsvExporter
import com.ocean244.filerevpulse.scanner.LocalScanner
import kotlinx.coroutines.launch
import java.util.Locale

private enum class NavTab(val title: String) {
    SUMMARY("Summary"),
    SCAN("Scan"),
    FILES("Files"),
    DUPLICATES("Duplicates"),
    CLOUD("Cloud & Auth")
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.2f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    pendingOAuthCallback: Uri?,
    onConsumeOAuthCallback: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tokenStore = remember { TokenStore(context) }

    var creds by remember { mutableStateOf(tokenStore.load()) }
    var activeSource by remember { mutableStateOf(ScanSource.LOCAL_STORAGE) }
    var activeTab by remember { mutableStateOf(NavTab.SUMMARY) }
    var categoryFilter by remember { mutableStateOf(CategoryFilter.ALL) }
    var searchQuery by remember { mutableStateOf("") }

    var isScanning by remember { mutableStateOf(false) }
    var liveFiles by remember { mutableStateOf(0) }
    var liveFolders by remember { mutableStateOf(0) }
    var liveBytes by remember { mutableStateOf(0L) }
    var statusMessage by remember { mutableStateOf("") }
    var summary by remember { mutableStateOf<ScanSummary?>(null) }

    var gdriveCid by remember { mutableStateOf(creds.gdriveClientId) }
    var onedriveCid by remember { mutableStateOf(creds.onedriveClientId) }
    var dropboxCid by remember { mutableStateOf(creds.dropboxClientId) }
    var manualToken by remember { mutableStateOf("") }

    fun hasAllStorageAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else true
    }

    fun requestStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun startLogin(source: ScanSource) {
        val cid = when (source) {
            ScanSource.GOOGLE_DRIVE -> creds.gdriveClientId
            ScanSource.ONEDRIVE -> creds.onedriveClientId
            ScanSource.DROPBOX -> creds.dropboxClientId
            ScanSource.LOCAL_STORAGE -> return
        }
        val uri = CloudScanner.buildAuthUri(source, cid)
        if (uri == null) {
            statusMessage = "Brak Client ID dla ${source.label}. Uzupelnij w zakladce Cloud & Auth."
            activeTab = NavTab.CLOUD
            return
        }
        context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun runScan(source: ScanSource, forceLoginFirst: Boolean = false) {
        if (isScanning) return
        activeSource = source
        if (source == ScanSource.LOCAL_STORAGE && !hasAllStorageAccess()) {
            requestStoragePermission()
            statusMessage = "Przyznaj pelny dostep do pamieci wewnetrznej."
            return
        }
        if (source != ScanSource.LOCAL_STORAGE && forceLoginFirst) {
            startLogin(source)
            return
        }

        scope.launch {
            isScanning = true
            liveFiles = 0
            liveFolders = 0
            liveBytes = 0L
            statusMessage = "Skanowanie: ${source.label}..."
            activeTab = NavTab.SCAN
            try {
                val res = if (source == ScanSource.LOCAL_STORAGE) {
                    LocalScanner.scanDeviceStorage { f, d, b ->
                        liveFiles = f
                        liveFolders = d
                        liveBytes = b
                    }
                } else {
                    val tok = when (source) {
                        ScanSource.GOOGLE_DRIVE -> creds.gdriveToken
                        ScanSource.ONEDRIVE -> creds.onedriveToken
                        ScanSource.DROPBOX -> creds.dropboxToken
                        ScanSource.LOCAL_STORAGE -> ""
                    }
                    if (tok.isBlank()) {
                        isScanning = false
                        startLogin(source)
                        return@launch
                    }
                    CloudScanner.scanCloud(source, tok) { f, d, b ->
                        liveFiles = f
                        liveFolders = d
                        liveBytes = b
                    }
                }
                summary = res
                statusMessage = "Zakonczono: ${res.totalFiles} plikow, ${res.totalFolders} folderow."
                activeTab = NavTab.SUMMARY
            } catch (ex: Exception) {
                statusMessage = "Blad skanowania (${source.label}): ${ex.message}"
                if (source != ScanSource.LOCAL_STORAGE) activeTab = NavTab.CLOUD
            } finally {
                isScanning = false
            }
        }
    }

    LaunchedEffect(pendingOAuthCallback) {
        val cb = pendingOAuthCallback ?: return@LaunchedEffect
        val tok = CloudScanner.extractTokenFromCallback(cb)
        onConsumeOAuthCallback()
        if (!tok.isNullOrBlank()) {
            tokenStore.saveToken(activeSource, tok)
            creds = tokenStore.load()
            statusMessage = "Zalogowano do ${activeSource.label}. Uruchamianie skanowania..."
            runScan(activeSource, forceLoginFirst = false)
        } else {
            statusMessage = "Nie odebrano tokenu OAuth z powrotu przegladarki."
        }
    }

    LaunchedEffect(Unit) {
        if (hasAllStorageAccess()) {
            runScan(ScanSource.LOCAL_STORAGE, forceLoginFirst = false)
        } else {
            requestStoragePermission()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("FileRevPulse", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text(activeSource.label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                actions = {
                    IconButton(onClick = { runScan(activeSource, forceLoginFirst = activeSource != ScanSource.LOCAL_STORAGE) }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Skanuj ponownie")
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        icon = {
                            Icon(
                                when (tab) {
                                    NavTab.SUMMARY -> Icons.Default.PieChart
                                    NavTab.SCAN -> Icons.Default.Radar
                                    NavTab.FILES -> Icons.Default.FolderCopy
                                    NavTab.DUPLICATES -> Icons.Default.ContentCopy
                                    NavTab.CLOUD -> Icons.Default.CloudSync
                                },
                                contentDescription = tab.title
                            )
                        },
                        label = { Text(tab.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.sp) }
                    )
                }
            }
        }
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .padding(horizontal = 12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ScanSource.entries.forEach { src ->
                    FilterChip(
                        selected = activeSource == src,
                        onClick = {
                            activeSource = src
                            if (src == ScanSource.LOCAL_STORAGE) runScan(src, forceLoginFirst = false)
                            else startLogin(src)
                        },
                        label = { Text(src.label, maxLines = 1, softWrap = false, fontSize = 11.sp) }
                    )
                }
            }

            if (statusMessage.isNotBlank()) {
                Text(
                    text = statusMessage,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }

            when (activeTab) {
                NavTab.SUMMARY -> SummaryView(
                    summary = summary,
                    onOpenCategory = { filter ->
                        categoryFilter = filter
                        activeTab = NavTab.FILES
                    },
                    onRescan = { runScan(activeSource, forceLoginFirst = activeSource != ScanSource.LOCAL_STORAGE) }
                )

                NavTab.SCAN -> LiveScanView(
                    source = activeSource,
                    isScanning = isScanning,
                    files = liveFiles,
                    folders = liveFolders,
                    bytes = liveBytes,
                    duplicates = summary?.duplicatesCount ?: 0,
                    emptyFolders = summary?.emptyFoldersCount ?: 0,
                    older1y = summary?.olderThanOneYearCount ?: 0,
                    onStart = { runScan(activeSource, forceLoginFirst = activeSource != ScanSource.LOCAL_STORAGE) }
                )

                NavTab.FILES, NavTab.DUPLICATES -> {
                    val baseList = summary?.entries.orEmpty()
                    val effectiveFilter = if (activeTab == NavTab.DUPLICATES) CategoryFilter.DUPLICATES else categoryFilter
                    EntriesListView(
                        entries = baseList,
                        filter = effectiveFilter,
                        onFilterChange = { categoryFilter = it },
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        onToggleSelect = { id ->
                            summary = summary?.copy(
                                entries = summary!!.entries.map {
                                    if (it.id == id) it.copy(selected = !it.selected) else it
                                }
                            )
                        },
                        onSelectAll = { selectAll ->
                            summary = summary?.copy(
                                entries = summary!!.entries.map { it.copy(selected = selectAll) }
                            )
                        },
                        onDeleteSelected = { selectedItems ->
                            val count = LocalScanner.deleteEntries(selectedItems)
                            statusMessage = "Usunieto lokalnie pozycji: $count"
                            runScan(ScanSource.LOCAL_STORAGE, forceLoginFirst = false)
                        },
                        onExportCsv = { itemsToExport ->
                            val file = CsvExporter.exportToCsv(itemsToExport)
                            statusMessage = "Wyeksportowano CSV: ${file.absolutePath}"
                        }
                    )
                }

                NavTab.CLOUD -> CloudAuthView(
                    gdriveCid = gdriveCid,
                    onedriveCid = onedriveCid,
                    dropboxCid = dropboxCid,
                    manualToken = manualToken,
                    onGdriveCidChange = { gdriveCid = it },
                    onOnedriveCidChange = { onedriveCid = it },
                    onDropboxCidChange = { dropboxCid = it },
                    onManualTokenChange = { manualToken = it },
                    onSaveClientIds = {
                        tokenStore.saveClientIds(gdriveCid, onedriveCid, dropboxCid)
                        creds = tokenStore.load()
                        statusMessage = "Zapisano Client ID dla chmur."
                    },
                    onLoginAndScan = { src ->
                        activeSource = src
                        startLogin(src)
                    },
                    onApplyManualTokenAndScan = { src ->
                        activeSource = src
                        tokenStore.saveToken(src, manualToken)
                        creds = tokenStore.load()
                        runScan(src, forceLoginFirst = false)
                    }
                )
            }
        }
    }
}

@Composable
private fun SummaryView(
    summary: ScanSummary?,
    onOpenCategory: (CategoryFilter) -> Unit,
    onRescan: () -> Unit
) {
    if (summary == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Button(onClick = onRescan) { Text("Uruchom pierwsze skanowanie") }
        }
        return
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
        item {
            Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text("Storage Summary", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Spacer(Modifier.height(4.dp))
                    Text("${formatBytes(summary.scannedBytes)} scanned / ${formatBytes(summary.quotaBytes)} total", fontWeight = FontWeight.SemiBold)
                    Text(summary.lastScanLabel, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        DonutChart(
                            parts = summary.breakdowns.map { it.sizeBytes to Color(it.colorHex) },
                            centerLabel = formatBytes(summary.scannedBytes),
                            modifier = Modifier.size(130.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            summary.breakdowns.forEach { b ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(10.dp).clip(CircleShape).background(Color(b.colorHex)))
                                    Spacer(Modifier.width(6.dp))
                                    Text("${b.label}: ${formatBytes(b.sizeBytes)} (${b.percentLabel})", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Text("Popular Categories", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                CategoryCard("Duplicate Files", "${summary.duplicatesCount} Files", "${formatBytes(summary.duplicatesBytes)} in duplicates", Modifier.weight(1f)) {
                    onOpenCategory(CategoryFilter.DUPLICATES)
                }
                CategoryCard("Hidden Files", "${summary.hiddenCount} Files", "Dot-prefixed entries", Modifier.weight(1f)) {
                    onOpenCategory(CategoryFilter.HIDDEN)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                CategoryCard("Empty Files", "${summary.emptyFilesCount} Files", "0 bytes files", Modifier.weight(1f)) {
                    onOpenCategory(CategoryFilter.EMPTY_FILES)
                }
                CategoryCard("Empty Folders", "${summary.emptyFoldersCount} Folders", "0 items inside", Modifier.weight(1f)) {
                    onOpenCategory(CategoryFilter.EMPTY_FOLDERS)
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Storage Analyzer - Top 10", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        TextButton(onClick = { onOpenCategory(CategoryFilter.ALL) }) { Text("See More") }
                    }
                    summary.topTen.forEach { (name, sz) ->
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(name, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            Text(formatBytes(sz), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryCard(
    title: String,
    mainValue: String,
    subValue: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(shape = RoundedCornerShape(12.dp), modifier = modifier.clickable(onClick = onClick)) {
        Column(Modifier.padding(12.dp)) {
            Text(title, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(mainValue, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(subValue, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DonutChart(
    parts: List<Pair<Long, Color>>,
    centerLabel: String,
    modifier: Modifier = Modifier
) {
    val total = parts.sumOf { it.first }.coerceAtLeast(1L).toFloat()
    Box(contentAlignment = Alignment.Center, modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 24.dp.toPx()
            val inset = strokeWidth / 2f
            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
            var startAngle = -90f
            for ((valBytes, color) in parts) {
                val sweep = (valBytes.toFloat() / total) * 360f
                if (sweep > 0.5f) {
                    drawArc(
                        color = color,
                        startAngle = startAngle,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                    )
                    startAngle += sweep
                }
            }
        }
        Text(centerLabel, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun LiveScanView(
    source: ScanSource,
    isScanning: Boolean,
    files: Int,
    folders: Int,
    bytes: Long,
    duplicates: Int,
    emptyFolders: Int,
    older1y: Int,
    onStart: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
        Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Skanowanie: ${source.label}", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Spacer(Modifier.height(8.dp))
                Text("${files + folders}", fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                Text("ANALYZED FILES & FOLDERS", fontSize = 11.sp)
                Spacer(Modifier.height(12.dp))
                if (isScanning) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else {
                    Button(onClick = onStart) { Text("Uruchom skan") }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            StatTile("FILES", "$files", Modifier.weight(1f))
            StatTile("FOLDERS", "$folders", Modifier.weight(1f))
            StatTile("SCANNED", formatBytes(bytes), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            StatTile("OLDER > 1Y", "$older1y", Modifier.weight(1f))
            StatTile("EMPTY FOLDERS", "$emptyFolders", Modifier.weight(1f))
            StatTile("DUPLICATES", "$duplicates", Modifier.weight(1f))
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Card(shape = RoundedCornerShape(10.dp), modifier = modifier) {
        Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(2.dp))
            Text(value, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun EntriesListView(
    entries: List<ScannedEntry>,
    filter: CategoryFilter,
    onFilterChange: (CategoryFilter) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    onToggleSelect: (String) -> Unit,
    onSelectAll: (Boolean) -> Unit,
    onDeleteSelected: (List<ScannedEntry>) -> Unit,
    onExportCsv: (List<ScannedEntry>) -> Unit
) {
    val oneYearAgo = System.currentTimeMillis() - 365L * 24 * 3600 * 1000
    val filtered = entries.filter { e ->
        val matchesFilter = when (filter) {
            CategoryFilter.ALL -> true
            CategoryFilter.DUPLICATES -> e.isDuplicate
            CategoryFilter.HIDDEN -> e.isHidden
            CategoryFilter.EMPTY_FILES -> !e.isDirectory && e.sizeBytes == 0L
            CategoryFilter.EMPTY_FOLDERS -> e.isDirectory && e.sizeBytes == 0L
            CategoryFilter.OLDER_THAN_1Y -> !e.isDirectory && e.modifiedMs < oneYearAgo
        }
        val matchesQuery = query.isBlank() ||
            e.name.contains(query, ignoreCase = true) ||
            e.pathOrAccount.contains(query, ignoreCase = true)
        matchesFilter && matchesQuery
    }

    val selected = filtered.filter { it.selected }

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            label = { Text("Szukaj nazwy lub sciezki") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            listOf(
                CategoryFilter.ALL to "All",
                CategoryFilter.DUPLICATES to "Dup",
                CategoryFilter.EMPTY_FILES to "EmptyF",
                CategoryFilter.EMPTY_FOLDERS to "EmptyD",
                CategoryFilter.OLDER_THAN_1Y to ">1Y"
            ).forEach { (f, lbl) ->
                FilterChip(
                    selected = filter == f,
                    onClick = { onFilterChange(f) },
                    label = { Text(lbl, fontSize = 11.sp, maxLines = 1, softWrap = false) }
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { onSelectAll(true) }) { Text("Select all") }
            TextButton(onClick = { onSelectAll(false) }) { Text("Clear") }
            TextButton(onClick = { onExportCsv(if (selected.isNotEmpty()) selected else filtered) }) { Text("Export CSV") }
            if (selected.isNotEmpty()) {
                Button(
                    onClick = { onDeleteSelected(selected) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete (${selected.size})", fontSize = 12.sp)
                }
            }
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxSize()) {
            items(filtered, key = { it.id }) { item ->
                Card(shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(10.dp)) {
                        Checkbox(checked = item.selected, onCheckedChange = { onToggleSelect(item.id) })
                        Column(Modifier.weight(1f)) {
                            Text(item.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(item.pathOrAccount, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${formatBytes(item.sizeBytes)} • ${item.mimeOrGroup}", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CloudAuthView(
    gdriveCid: String,
    onedriveCid: String,
    dropboxCid: String,
    manualToken: String,
    onGdriveCidChange: (String) -> Unit,
    onOnedriveCidChange: (String) -> Unit,
    onDropboxCidChange: (String) -> Unit,
    onManualTokenChange: (String) -> Unit,
    onSaveClientIds: () -> Unit,
    onLoginAndScan: (ScanSource) -> Unit,
    onApplyManualTokenAndScan: (ScanSource) -> Unit
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
        item {
            Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Logowanie i skanowanie chmur", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("Redirect URI: ${CloudScanner.REDIRECT_URI}", fontSize = 11.sp)
                    OutlinedTextField(value = gdriveCid, onValueChange = onGdriveCidChange, label = { Text("Google Drive Client ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = onedriveCid, onValueChange = onOnedriveCidChange, label = { Text("OneDrive Client ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = dropboxCid, onValueChange = onDropboxCidChange, label = { Text("Dropbox Client ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(onClick = onSaveClientIds, modifier = Modifier.fillMaxWidth()) { Text("Zapisz Client ID") }
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Szybkie logowanie i skan przy kazdym uzyciu", fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = { onLoginAndScan(ScanSource.GOOGLE_DRIVE) }, modifier = Modifier.weight(1f)) { Text("GDrive", fontSize = 12.sp) }
                        Button(onClick = { onLoginAndScan(ScanSource.ONEDRIVE) }, modifier = Modifier.weight(1f)) { Text("OneDrive", fontSize = 12.sp) }
                        Button(onClick = { onLoginAndScan(ScanSource.DROPBOX) }, modifier = Modifier.weight(1f)) { Text("Dropbox", fontSize = 12.sp) }
                    }
                    OutlinedTextField(value = manualToken, onValueChange = onManualTokenChange, label = { Text("Opcjonalny Access Token (szybki start)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { onApplyManualTokenAndScan(ScanSource.GOOGLE_DRIVE) }, modifier = Modifier.weight(1f)) { Text("Skan GD", fontSize = 11.sp) }
                        OutlinedButton(onClick = { onApplyManualTokenAndScan(ScanSource.ONEDRIVE) }, modifier = Modifier.weight(1f)) { Text("Skan OD", fontSize = 11.sp) }
                        OutlinedButton(onClick = { onApplyManualTokenAndScan(ScanSource.DROPBOX) }, modifier = Modifier.weight(1f)) { Text("Skan DB", fontSize = 11.sp) }
                    }
                }
            }
        }
    }
}
