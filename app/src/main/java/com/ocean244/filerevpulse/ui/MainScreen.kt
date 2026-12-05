package com.ocean244.filerevpulse.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.IntentSenderRequest
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.ocean244.filerevpulse.cloud.CloudScanner
import com.ocean244.filerevpulse.data.*
import com.ocean244.filerevpulse.scanner.CsvExporter
import com.ocean244.filerevpulse.scanner.LocalScanner
import kotlinx.coroutines.launch
import java.util.Locale

private enum class NavTab(val title: String) { SUMMARY("Summary"), SCAN("Scan"), FILES("Files"), DUPLICATES("Duplicates"), CLOUD("Cloud & Auth") }
private fun formatBytes(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024L * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    bytes < 1024L * 1024 * 1024 -> String.format(Locale.US, "%.2f MB", bytes / 1048576.0)
    else -> String.format(Locale.US, "%.2f GB", bytes / 1073741824.0)
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(pendingOAuthCallback: Uri?, onConsumeOAuthCallback: () -> Unit) {
    val context = LocalContext.current; val scope = rememberCoroutineScope(); val store = remember { TokenStore(context) }
    var creds by remember { mutableStateOf(store.load()) }; var source by remember { mutableStateOf(ScanSource.LOCAL_STORAGE) }
    var tab by remember { mutableStateOf(NavTab.SUMMARY) }; var filter by remember { mutableStateOf(CategoryFilter.ALL) }
    var query by remember { mutableStateOf("") }; var scanning by remember { mutableStateOf(false) }; var status by remember { mutableStateOf("") }
    var files by remember { mutableIntStateOf(0) }; var folders by remember { mutableIntStateOf(0) }; var bytes by remember { mutableLongStateOf(0L) }
    var summary by remember { mutableStateOf<ScanSummary?>(null) }; var pendingDelete by remember { mutableStateOf<List<ScannedEntry>?>(null) }
    var gd by remember { mutableStateOf(creds.gdriveClientId) }; var od by remember { mutableStateOf(creds.onedriveClientId) }; var db by remember { mutableStateOf(creds.dropboxClientId) }; var token by remember { mutableStateOf("") }
    var onGoogleToken by remember { mutableStateOf<(String) -> Unit>({}) }
    val googleClient = remember(context) { Identity.getAuthorizationClient(context) }
    val googleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        runCatching { googleClient.getAuthorizationResultFromIntent(result.data).accessToken ?: error("Brak tokenu Google") }
            .onSuccess { onGoogleToken(it) }.onFailure { status = "Błąd autoryzacji Google: ${it.message}" }
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { status = "Uruchom skan po przyznaniu dostępu do pamięci." }
    fun hasAccess(): Boolean = if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager() else ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED && ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    fun requestAccess() {
        if (Build.VERSION.SDK_INT >= 30) context.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}")))
        else permissionLauncher.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
    }
    fun login(src: ScanSource) {
        if (src == ScanSource.GOOGLE_DRIVE) {
            val activity = context as? Activity
            if (activity == null) { status = "Brak aktywności Android do logowania Google"; return }
            val request = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/drive"))).build()
            Identity.getAuthorizationClient(activity).authorize(request)
                .addOnSuccessListener { result ->
                    if (result.hasResolution()) {
                        val intent = result.pendingIntent
                        if (intent == null) status = "Brak okna autoryzacji Google"
                        else googleLauncher.launch(IntentSenderRequest.Builder(intent.intentSender).build())
                    } else result.accessToken?.let { onGoogleToken(it) } ?: run { status = "Brak tokenu Google" }
                }.addOnFailureListener { status = "Błąd autoryzacji Google: ${it.message}" }
            return
        }
        val cid = when (src) { ScanSource.ONEDRIVE -> creds.onedriveClientId; ScanSource.DROPBOX -> creds.dropboxClientId; else -> return }
        val state = java.util.UUID.randomUUID().toString()
        val verifier = CloudScanner.newVerifier()
        val uri = CloudScanner.buildAuthUri(src, cid, state, verifier)
        if (uri == null) { status = "Brak Client ID dla ${src.label}. Uzupełnij w Cloud & Auth."; tab = NavTab.CLOUD }
        else { store.beginLogin(src, state, verifier, cid); runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }.onFailure { status = "Nie można otworzyć przeglądarki: ${it.message}" } }
    }
    fun scan(src: ScanSource, useCurrentToken: Boolean = false) {
        if (scanning) return
        source = src
        if (src == ScanSource.LOCAL_STORAGE && !hasAccess()) { requestAccess(); status = "Przyznaj dostęp do pamięci, aby uruchomić skan."; return }
        val accessToken = when (src) { ScanSource.GOOGLE_DRIVE -> creds.gdriveToken; ScanSource.ONEDRIVE -> creds.onedriveToken; ScanSource.DROPBOX -> creds.dropboxToken; else -> "" }
        if (src != ScanSource.LOCAL_STORAGE && (!useCurrentToken || accessToken.isBlank())) { login(src); return }
        scope.launch {
            scanning = true; files = 0; folders = 0; bytes = 0; status = "Skanowanie: ${src.label}..."; tab = NavTab.SCAN
            try {
                val progress: (Int, Int, Long) -> Unit = { f, d, b -> scope.launch { files = f; folders = d; bytes = b } }
                val result = if (src == ScanSource.LOCAL_STORAGE) LocalScanner.scanDeviceStorage(progress) else CloudScanner.scanCloud(src, accessToken, progress)
                summary = result; status = "Zakończono: ${result.totalFiles} plików, ${result.totalFolders} folderów."; tab = NavTab.SUMMARY
            } catch (ex: Exception) { status = "Błąd skanowania (${src.label}): ${ex.message}"; if (src != ScanSource.LOCAL_STORAGE) tab = NavTab.CLOUD }
            finally { scanning = false }
        }
    }
    onGoogleToken = { accessToken -> source = ScanSource.GOOGLE_DRIVE; store.saveToken(source, accessToken); creds = store.load(); scan(source, true) }
    LaunchedEffect(pendingOAuthCallback) {
        val cb = pendingOAuthCallback ?: return@LaunchedEffect
        val attempt = store.consumeLogin(cb)
        val code = cb.getQueryParameter("code")
        onConsumeOAuthCallback()
        if (attempt == null || code.isNullOrBlank()) status = "Nie odebrano poprawnego kodu OAuth."
        else try {
            val received = CloudScanner.exchangeCode(attempt.source, attempt.clientId, code, attempt.verifier)
            source = attempt.source; store.saveToken(attempt.source, received); creds = store.load(); scan(attempt.source, true)
        } catch (ex: Exception) { status = "Błąd autoryzacji ${attempt.source.label}: ${ex.message}" }
    }
    LaunchedEffect(Unit) { if (hasAccess()) scan(ScanSource.LOCAL_STORAGE) else requestAccess() }
    pendingDelete?.let { selected ->
        AlertDialog(onDismissRequest = { pendingDelete = null }, title = { Text("Usunąć wybrane pliki?") }, text = { Text("Usunięcie ${selected.size} lokalnych pozycji, w tym zawartości folderów, jest nieodwracalne.") }, confirmButton = { TextButton(onClick = { pendingDelete = null; val count = LocalScanner.deleteEntries(selected); status = "Usunięto lokalnie pozycji: $count"; scan(ScanSource.LOCAL_STORAGE) }) { Text("Usuń") } }, dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Anuluj") } })
    }
    Scaffold(topBar = { TopAppBar(title = { Column { Text("FileRevPulse", fontWeight = FontWeight.Bold); Text(source.label, fontSize = 12.sp) } }, actions = { IconButton(onClick = { scan(source) }) { Icon(Icons.Default.Refresh, "Skanuj ponownie") } }) }, bottomBar = {
        NavigationBar { NavTab.entries.forEach { item -> NavigationBarItem(selected = tab == item, onClick = { tab = item }, icon = { Icon(when (item) { NavTab.SUMMARY -> Icons.Default.PieChart; NavTab.SCAN -> Icons.Default.Radar; NavTab.FILES -> Icons.Default.FolderCopy; NavTab.DUPLICATES -> Icons.Default.ContentCopy; NavTab.CLOUD -> Icons.Default.CloudSync }, item.title) }, label = { Text(item.title, maxLines = 1, fontSize = 10.sp) }) } }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 12.dp)) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ScanSource.entries.forEach { src -> FilterChip(selected = source == src, onClick = { source = src; if (src == ScanSource.LOCAL_STORAGE) scan(src) else login(src) }, label = { Text(src.label, maxLines = 1) }) }
            }
            if (status.isNotBlank()) Text(status, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(vertical = 6.dp))
            when (tab) {
                NavTab.SUMMARY -> SummaryView(summary, { filter = it; tab = NavTab.FILES }, { scan(source) })
                NavTab.SCAN -> LiveScanView(source, scanning, files, folders, bytes, { scan(source) })
                NavTab.FILES, NavTab.DUPLICATES -> EntriesListView(summary?.entries.orEmpty(), if (tab == NavTab.DUPLICATES) CategoryFilter.DUPLICATES else filter, { filter = it; if (tab == NavTab.DUPLICATES && it != CategoryFilter.DUPLICATES) tab = NavTab.FILES }, query, { query = it },
                    { ids, selected -> summary = summary?.let { s -> s.copy(entries = s.entries.map { if (it.id in ids) it.copy(selected = selected ?: !it.selected) else it }) } },
                    { selected -> if (selected.all { it.source == ScanSource.LOCAL_STORAGE }) pendingDelete = selected else status = "Usuwanie plików w chmurze nie jest dostępne." },
                    { selected -> runCatching { CsvExporter.exportToCsv(context, selected) }.onSuccess { status = "Wyeksportowano CSV: ${it}" }.onFailure { status = "Błąd eksportu: ${it.message}" } })
                NavTab.CLOUD -> CloudAuthView(gd, od, db, token, { gd = it }, { od = it }, { db = it }, { token = it }, { store.saveClientIds(gd, od, db); creds = store.load(); status = "Zapisano Client ID dla chmur." }, { src -> source = src; login(src) }, { src -> source = src; store.saveToken(src, token); creds = store.load(); scan(src, true) })
            }
        }
    }
}
@Composable
private fun SummaryView(summary: ScanSummary?, open: (CategoryFilter) -> Unit, rescan: () -> Unit) {
    if (summary == null) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Button(onClick = rescan) { Text("Uruchom pierwsze skanowanie") } }; return }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
        item { Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) { Column(Modifier.padding(14.dp)) {
            Text("Storage Summary", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text("Duplikaty są porównywane według sumy zawartości.", fontSize = 11.sp)
            Text("${formatBytes(summary.scannedBytes)} scanned / ${formatBytes(summary.quotaBytes)} ${if (summary.source == ScanSource.LOCAL_STORAGE) "total" else "estimated quota"}", fontWeight = FontWeight.SemiBold)
            Text(summary.lastScanLabel, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                DonutChart(summary.breakdowns.map { it.sizeBytes to Color(it.colorHex) }, formatBytes(summary.scannedBytes), Modifier.size(130.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { summary.breakdowns.forEach { b -> Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(10.dp).clip(CircleShape).background(Color(b.colorHex))); Spacer(Modifier.width(6.dp)); Text("${b.label}: ${formatBytes(b.sizeBytes)} (${b.percentLabel})", fontSize = 12.sp) } } }
            }
        } } }
        item { Text("Popular Categories", fontWeight = FontWeight.Bold, fontSize = 16.sp); Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { CategoryCard("Duplicate Files", "${summary.duplicatesCount} Files", "${formatBytes(summary.duplicatesBytes)} in duplicates", Modifier.weight(1f)) { open(CategoryFilter.DUPLICATES) }; CategoryCard("Hidden Files", "${summary.hiddenCount} Files", "Dot-prefixed entries", Modifier.weight(1f)) { open(CategoryFilter.HIDDEN) } }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { CategoryCard("Empty Files", "${summary.emptyFilesCount} Files", "0 bytes files", Modifier.weight(1f)) { open(CategoryFilter.EMPTY_FILES) }; CategoryCard("Empty Folders", "${summary.emptyFoldersCount} Folders", "0 items inside", Modifier.weight(1f)) { open(CategoryFilter.EMPTY_FOLDERS) } }
        }
        item { Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) { Column(Modifier.padding(14.dp)) { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { Text("Storage Analyzer - Top 10", fontWeight = FontWeight.Bold); TextButton(onClick = { open(CategoryFilter.ALL) }) { Text("See More") } }; summary.topTen.forEach { (name, size) -> Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) { Text(name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis); Text(formatBytes(size)) } } } } }
    }
}
@Composable
private fun CategoryCard(title: String, value: String, sub: String, modifier: Modifier, onClick: () -> Unit) { Card(modifier.clickable(onClick = onClick), shape = RoundedCornerShape(12.dp)) { Column(Modifier.padding(12.dp)) { Text(title, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary); Text(value, fontSize = 16.sp, fontWeight = FontWeight.Bold); Text(sub, fontSize = 11.sp) } } }
@Composable
private fun DonutChart(parts: List<Pair<Long, Color>>, label: String, modifier: Modifier) {
    val total = parts.sumOf { it.first }.coerceAtLeast(1L).toFloat()
    Box(modifier, contentAlignment = Alignment.Center) { Canvas(Modifier.fillMaxSize()) { val width = 24.dp.toPx(); var start = -90f; parts.forEach { (value, color) -> val sweep = value.toFloat() / total * 360; drawArc(color, start, sweep, false, Offset(width / 2, width / 2), Size(size.width - width, size.height - width), style = Stroke(width)); start += sweep } }; Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
}
@Composable
private fun LiveScanView(source: ScanSource, scanning: Boolean, files: Int, folders: Int, bytes: Long, start: () -> Unit) { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { Card(Modifier.fillMaxWidth()) { Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) { Text("Skanowanie: ${source.label}", fontWeight = FontWeight.Bold, fontSize = 18.sp); Text("${files + folders}", fontSize = 32.sp, fontWeight = FontWeight.ExtraBold); Text("ANALYZED FILES & FOLDERS", fontSize = 11.sp); if (scanning) LinearProgressIndicator(Modifier.fillMaxWidth()) else Button(onClick = start) { Text("Uruchom skan") } } }; Text("FILES: $files     FOLDERS: $folders     SCANNED: ${formatBytes(bytes)}") } }
@Composable
private fun EntriesListView(entries: List<ScannedEntry>, filter: CategoryFilter, onFilter: (CategoryFilter) -> Unit, query: String, onQuery: (String) -> Unit, select: (Set<String>, Boolean?) -> Unit, delete: (List<ScannedEntry>) -> Unit, export: (List<ScannedEntry>) -> Unit) {
    val cutoff = System.currentTimeMillis() - 365L * 24 * 3600 * 1000
    val filtered = entries.filter { e -> (when (filter) { CategoryFilter.ALL -> true; CategoryFilter.DUPLICATES -> e.isDuplicate; CategoryFilter.HIDDEN -> e.isHidden; CategoryFilter.EMPTY_FILES -> !e.isDirectory && e.sizeBytes == 0L; CategoryFilter.EMPTY_FOLDERS -> e.isDirectory && e.sizeBytes == 0L; CategoryFilter.OLDER_THAN_1Y -> !e.isDirectory && e.modifiedMs < cutoff }) && (query.isBlank() || e.name.contains(query, true) || e.pathOrAccount.contains(query, true)) }
    val selected = filtered.filter { it.selected }
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(query, onQuery, label = { Text("Szukaj nazwy lub ścieżki") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(CategoryFilter.ALL to "All", CategoryFilter.DUPLICATES to "Dup", CategoryFilter.HIDDEN to "Hidden", CategoryFilter.EMPTY_FILES to "EmptyF", CategoryFilter.EMPTY_FOLDERS to "EmptyD", CategoryFilter.OLDER_THAN_1Y to ">1Y").forEach { (f, label) -> FilterChip(filter == f, { onFilter(f) }, label = { Text(label) }) } }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { select(filtered.map { it.id }.toSet(), true) }) { Text("Select all") }; TextButton(onClick = { select(filtered.map { it.id }.toSet(), false) }) { Text("Clear") }; TextButton(onClick = { export(selected.ifEmpty { filtered }) }) { Text("Export CSV") }; if (selected.isNotEmpty()) Button(onClick = { delete(selected) }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text("Delete (${selected.size})") }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) { items(filtered, key = { it.id }) { item -> Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) { Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) { Checkbox(item.selected, { select(setOf(item.id), null) }); Column(Modifier.weight(1f)) { Text(item.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(item.pathOrAccount, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis); Text("${formatBytes(item.sizeBytes)} • ${item.mimeOrGroup}", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary) } } } } }
    }
}
@Composable
private fun CloudAuthView(gd: String, od: String, db: String, token: String, onGd: (String) -> Unit, onOd: (String) -> Unit, onDb: (String) -> Unit, onToken: (String) -> Unit, save: () -> Unit, login: (ScanSource) -> Unit, manual: (ScanSource) -> Unit) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Text("Logowanie i skanowanie chmur", fontWeight = FontWeight.Bold); Text("OneDrive / Dropbox Redirect URI: ${CloudScanner.REDIRECT_URI}. Google: konfiguracja klienta Android i certyfikatu podpisu.", fontSize = 11.sp); OutlinedTextField(gd, onGd, label = { Text("Google Drive Client ID") }, modifier = Modifier.fillMaxWidth()); OutlinedTextField(od, onOd, label = { Text("OneDrive Client ID") }, modifier = Modifier.fillMaxWidth()); OutlinedTextField(db, onDb, label = { Text("Dropbox Client ID") }, modifier = Modifier.fillMaxWidth()); Button(onClick = save, modifier = Modifier.fillMaxWidth()) { Text("Zapisz Client ID") } } } }
        item { Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Text("Logowanie i skanowanie", fontWeight = FontWeight.SemiBold); Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(ScanSource.GOOGLE_DRIVE to "GDrive", ScanSource.ONEDRIVE to "OneDrive", ScanSource.DROPBOX to "Dropbox").forEach { (src, label) -> Button(onClick = { login(src) }) { Text(label) } } }; OutlinedTextField(token, onToken, label = { Text("Opcjonalny Access Token") }, singleLine = true, modifier = Modifier.fillMaxWidth()); Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(ScanSource.GOOGLE_DRIVE to "Skan GD", ScanSource.ONEDRIVE to "Skan OD", ScanSource.DROPBOX to "Skan DB").forEach { (src, label) -> OutlinedButton(onClick = { manual(src) }) { Text(label) } } } } } }
    }
}
