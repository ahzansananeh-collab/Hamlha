package com.hamlha.app

import android.Manifest
import android.app.DownloadManager
import android.content.ClipboardManager
import android.content.Context
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.core.content.FileProvider
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URLConnection
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private var incomingLink by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        incomingLink = intent?.dataString ?: intent?.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        setContent {
            HamlhaApp(initialLink = incomingLink)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incomingLink = intent.dataString ?: intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
    }
}

private val HamlhaBlue = Color(0xFF155B78)
private val HamlhaNavy = Color(0xFF12384B)
private val HamlhaBackground = Color(0xFFF4F7F9)
private val HamlhaGreen = Color(0xFF217A54)
private val HamlhaRed = Color(0xFFB3261E)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HamlhaApp(initialLink: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val historyStore = remember { DownloadHistory(context.applicationContext) }
    val downloadManager = remember { context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager }
    val snackbarHost = remember { SnackbarHostState() }

    var page by remember { mutableStateOf(0) }
    var link by remember { mutableStateOf(initialLink.trim()) }
    var inspecting by remember { mutableStateOf(false) }
    var inspection by remember { mutableStateOf<InspectionResult?>(null) }
    var mediaInfo by remember { mutableStateOf<ExtractedMedia?>(null) }
    var engineReady by remember { mutableStateOf(false) }
    var engineError by remember { mutableStateOf("") }
    var mediaDownloading by remember { mutableStateOf(false) }
    var mediaProgress by remember { mutableStateOf(0) }
    var mediaProgressLine by remember { mutableStateOf("") }
    var audioOnly by remember { mutableStateOf(false) }
    var selectedHeight by remember { mutableStateOf(720) }
    var downloads by remember { mutableStateOf(emptyList<DownloadStatus>()) }
    var pendingDownload by remember { mutableStateOf<InspectionResult?>(null) }
    var showAbout by remember { mutableStateOf(false) }

    LaunchedEffect(initialLink) {
        if (initialLink.isNotBlank()) {
            link = initialLink.trim()
            inspection = null
            page = 0
        }
    }

    LaunchedEffect(Unit) {
        runCatching { withContext(Dispatchers.IO) { YtDlpMediaEngine.initialize(context) } }
            .onSuccess { engineReady = true }
            .onFailure { engineError = it.message ?: "تعذر تشغيل محرك استخراج الوسائط." }
    }

    val browserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val importedUrl = result.data?.getStringExtra(BrowserActivity.EXTRA_URL).orEmpty()
            if (importedUrl.isNotBlank()) {
                link = importedUrl
                inspection = null
                mediaInfo = null
                scope.launch {
                    snackbarHost.showSnackbar(
                        "تم استيراد الرابط. إذا سجلت الدخول في المتصفح فستُستخدم جلسة الموقع المحفوظة محليًا."
                    )
                }
            }
        }
    }

    val enqueueDownload: (InspectionResult) -> Unit = { item ->
        runCatching {
            val request = DownloadManager.Request(Uri.parse(item.url))
                .setTitle(item.fileName)
                .setDescription("يتم تنزيل الملف بواسطة حمّلها")
                .setMimeType(item.mimeType)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setAllowedNetworkTypes(DownloadManager.Request.NETWORK_WIFI or DownloadManager.Request.NETWORK_MOBILE)
                .setAllowedOverRoaming(false)
                .addRequestHeader("User-Agent", "Hamlha/1.3 Android")
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "Hamlha/${item.fileName}")
            val id = downloadManager.enqueue(request)
            historyStore.add(
                SavedDownload(
                    id = id,
                    url = item.url,
                    fileName = item.fileName,
                    mimeType = item.mimeType,
                    createdAt = System.currentTimeMillis()
                )
            )
            downloads = historyStore.statuses(downloadManager)
            inspection = null
            page = 1
            scope.launch { snackbarHost.showSnackbar("بدأ تنزيل ${item.fileName}") }
        }.onFailure {
            scope.launch { snackbarHost.showSnackbar("تعذر بدء التنزيل. تحقق من مساحة التخزين والاتصال.") }
        }
    }

    val storagePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val item = pendingDownload
        pendingDownload = null
        if (granted && item != null) {
            enqueueDownload(item)
        } else if (!granted) {
            scope.launch { snackbarHost.showSnackbar("يلزم السماح بالوصول إلى التخزين على إصدارات Android القديمة.") }
        }
    }

    LaunchedEffect(page) {
        while (true) {
            downloads = historyStore.statuses(downloadManager)
            delay(1_500L)
        }
    }

    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = HamlhaBlue,
            onPrimary = Color.White,
            secondary = HamlhaGreen,
            background = HamlhaBackground,
            surface = Color.White,
            onSurface = HamlhaNavy
        )
    ) {
        androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Scaffold(
                containerColor = HamlhaBackground,
                topBar = {
                    TopAppBar(
                        title = {
                            Column {
                                Text("حمّلها", fontWeight = FontWeight.Bold, color = HamlhaNavy)
                                Text("Hamlha · تنزيل الوسائط والملفات", fontSize = 11.sp, color = Color.Gray)
                            }
                        },
                        actions = {
TextButton(onClick = {
            browserLauncher.launch(Intent(context, BrowserActivity::class.java))
        }) {
            Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(4.dp))
            Text("المتصفح")
        }

                            TextButton(onClick = { showAbout = true }) {
                                Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(4.dp))
                                Text("حول")
                            }
                        }
                    )
                },
                snackbarHost = { SnackbarHost(snackbarHost) },
                bottomBar = {
                    NavigationBar {
                        NavigationBarItem(
                            selected = page == 0,
                            onClick = { page = 0 },
                            icon = { Icon(Icons.Default.Home, contentDescription = null) },
                            label = { Text("الرئيسية") }
                        )
                        NavigationBarItem(
                            selected = page == 1,
                            onClick = { page = 1 },
                            icon = { Icon(Icons.Default.Folder, contentDescription = null) },
                            label = { Text("المكتبة") }
                        )
                    }
                }
            ) { padding ->
                when (page) {
                    0 -> HomePage(
                        modifier = Modifier.padding(padding),
                        link = link,
                        onLinkChange = { link = it; inspection = null; mediaInfo = null },
                        inspecting = inspecting,
                        inspection = inspection,
                        mediaInfo = mediaInfo,
                        engineReady = engineReady,
                        engineError = engineError,
                        mediaDownloading = mediaDownloading,
                        mediaProgress = mediaProgress,
                        mediaProgressLine = mediaProgressLine,
                        audioOnly = audioOnly,
                        onAudioOnlyChange = { audioOnly = it },
                        selectedHeight = selectedHeight,
                        onHeightChange = { selectedHeight = it },
                        onMediaDownload = { media ->
                            if (!engineReady) {
                                scope.launch { snackbarHost.showSnackbar(engineError.ifBlank { "محرك التنزيل ما زال قيد التشغيل." }) }
                            } else if (!mediaDownloading) {
                                mediaDownloading = true
                                mediaProgress = 0
                                mediaProgressLine = "بدء التنزيل"
                                scope.launch {
                                    try {
                                        val saved = withContext(Dispatchers.IO) {
                                            val file = YtDlpMediaEngine.download(context, media, audioOnly, selectedHeight) { progress, line ->
                                                scope.launch(Dispatchers.Main.immediate) {
                                                    mediaProgress = progress
                                                    if (line.isNotBlank()) mediaProgressLine = line.take(100)
                                                }
                                            }
                                            try {
                                                val uri = publishDownloadedFile(context, file)
                                                val mime = URLConnection.guessContentTypeFromName(file.name) ?: "application/octet-stream"
                                                historyStore.addLocal(media.url, file.name, mime, uri.toString())
                                                file.delete()
                                                file.name
                                            } catch (error: Exception) {
                                                throw error
                                            }
                                        }
                                        downloads = historyStore.statuses(downloadManager)
                                        mediaInfo = null
                                        page = 1
                                        snackbarHost.showSnackbar("اكتمل تنزيل $saved وحُفظ في مجلد Downloads/Hamlha")
                                    } catch (error: Exception) {
                                        snackbarHost.showSnackbar(error.message ?: "فشل تنزيل المقطع.")
                                    } finally {
                                        mediaDownloading = false
                                    }
                                }
                            }
                        },
                        onPaste = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val pasted = clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                            if (pasted.isNotBlank()) {
                                link = pasted.trim()
                                inspection = null
                                mediaInfo = null
                            } else {
                                scope.launch { snackbarHost.showSnackbar("لا يوجد رابط في الحافظة.") }
                            }
                        },
                        onInspect = {
                            if (link.isBlank()) {
                                scope.launch { snackbarHost.showSnackbar("أدخل الرابط أولاً.") }
                            } else {
                                inspecting = true
                                inspection = null
                                mediaInfo = null
                                scope.launch {
                                    try {
                                        val direct = withContext(Dispatchers.IO) { MediaLinkInspector.inspect(link) }
                                        if (direct.success) {
                                            inspection = direct
                                        } else if (engineReady) {
                                            mediaInfo = withContext(Dispatchers.IO) { YtDlpMediaEngine.extract(link) }
                                        } else {
                                            inspection = InspectionResult(false, engineError.ifBlank { direct.message })
                                        }
                                    } catch (error: Exception) {
                                        inspection = InspectionResult(false, error.message ?: "تعذر تحليل هذا الرابط.")
                                    } finally {
                                        inspecting = false
                                    }
                                }
                            }
                        },
                        onDownload = { item ->
                            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
                                context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                            ) {
                                pendingDownload = item
                                storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                            } else {
                                enqueueDownload(item)
                            }
                        }
                    )
                    else -> LibraryPage(
                        modifier = Modifier.padding(padding),
                        downloads = downloads,
                        onOpen = { item -> openDownloadedFile(context, downloadManager, item, snackbarHost, scope) },
                        onRemove = { item ->
                            if (item.item.localUri == null) runCatching { downloadManager.remove(item.item.id) }
                            historyStore.remove(item.item.id)
                            downloads = historyStore.statuses(downloadManager)
                        },
                        onCancel = { item ->
                            if (item.item.localUri == null) runCatching { downloadManager.remove(item.item.id) }
                            historyStore.remove(item.item.id)
                            downloads = historyStore.statuses(downloadManager)
                            scope.launch { snackbarHost.showSnackbar("تم إلغاء التنزيل وإزالته من المكتبة.") }
                        },
                        onRetry = { item ->
                            scope.launch {
                                val result = withContext(Dispatchers.IO) { MediaLinkInspector.inspect(item.item.url) }
                                if (result.success) {
                                    enqueueDownload(result)
                                } else {
                                    snackbarHost.showSnackbar(result.message)
                                }
                            }
                        }
                    )
                }
            }

            if (showAbout) {
                AlertDialog(
                    onDismissRequest = { showAbout = false },
                    title = { Text("حول تطبيق حمّلها") },
                    text = {
                        Text(
                            "حمّلها أداة عربية لتنزيل الملفات المباشرة والوسائط التي يسمح مصدرها بتنزيلها. " +
                                "لا تتجاوز التطبيق أنظمة DRM أو صلاحيات الوصول المقيدة.\n\n" +
                                "الإصدار 1.3.4\nتم إنشاء التطبيق بواسطة نبيل القاسمي"
                        )
                    },
                    confirmButton = { TextButton(onClick = { showAbout = false }) { Text("إغلاق") } }
                )
            }
        }
    }
}

@Composable
private fun HomePage(
    modifier: Modifier,
    link: String,
    onLinkChange: (String) -> Unit,
    inspecting: Boolean,
    inspection: InspectionResult?,
    mediaInfo: ExtractedMedia?,
    engineReady: Boolean,
    engineError: String,
    mediaDownloading: Boolean,
    mediaProgress: Int,
    mediaProgressLine: String,
    audioOnly: Boolean,
    onAudioOnlyChange: (Boolean) -> Unit,
    selectedHeight: Int,
    onHeightChange: (Int) -> Unit,
    onMediaDownload: (ExtractedMedia) -> Unit,
    onPaste: () -> Unit,
    onInspect: () -> Unit,
    onDownload: (InspectionResult) -> Unit
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = HamlhaNavy)
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(34.dp))
                Text("ملفاتك التي تحتاجها، في مكان واحد", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(
                    "ألصق رابط فيديو أو ملف، افحص الصيغ المتاحة، اختر الفيديو أو الصوت، ثم ابدأ التنزيل.",
                    color = Color(0xFFE2EDF2), fontSize = 13.sp
                )
            }
        }

        Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("رابط الملف", fontWeight = FontWeight.Bold, color = HamlhaNavy)
                OutlinedTextField(
                    value = link,
                    onValueChange = onLinkChange,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("https://example.com/video.mp4") },
                    leadingIcon = { Icon(Icons.Default.Link, contentDescription = null) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(14.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onPaste, modifier = Modifier.weight(1f)) { Text("لصق الرابط") }
                    Button(onClick = onInspect, enabled = !inspecting, modifier = Modifier.weight(1.2f)) {
                        if (inspecting) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                            Spacer(Modifier.size(8.dp))
                            Text("جارٍ التحقق")
                        } else {
                            Text("تحليل الرابط")
                        }
                    }
                }
            }
        }

        inspection?.let { result ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = if (result.success) Color(0xFFEAF5EF) else Color(0xFFFFEFEE))
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (result.success) "تم التحقق من الرابط" else "تعذر تنزيل الرابط",
                        fontWeight = FontWeight.Bold,
                        color = if (result.success) HamlhaGreen else HamlhaRed
                    )
                    Text(result.message, color = HamlhaNavy, fontSize = 13.sp)
                    if (result.success) {
                        Divider(color = Color(0x22000000))
                        Text("اسم الملف: ${result.fileName}", fontSize = 13.sp, color = HamlhaNavy)
                        Text("النوع: ${result.mimeType}", fontSize = 12.sp, color = Color.DarkGray)
                        if (result.sizeBytes > 0) Text("الحجم: ${formatBytes(result.sizeBytes)}", fontSize = 12.sp, color = Color.DarkGray)
                        Button(onClick = { onDownload(result) }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.Download, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text("تنزيل الملف")
                        }
                    }
                }
            }
        }

        mediaInfo?.let { media ->
            Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("تم فحص رابط الوسائط", fontWeight = FontWeight.Bold, color = HamlhaGreen)
                    Text(media.title, fontWeight = FontWeight.SemiBold, color = HamlhaNavy, fontSize = 17.sp)
                    media.uploader?.let { Text("الناشر: $it", color = Color.DarkGray, fontSize = 12.sp) }
                    Text("المدة: ${formatDuration(media.durationSeconds)}", color = Color.DarkGray, fontSize = 12.sp)
                    Text("حدد الحد الأعلى للجودة؛ سيختار المحرك صيغة متاحة تلقائيًا عند عدم توفر الحد المطلوب.", color = Color.DarkGray, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        FilterChip(selected = !audioOnly, onClick = { onAudioOnlyChange(false) }, label = { Text("فيديو") })
                        FilterChip(selected = audioOnly, onClick = { onAudioOnlyChange(true) }, label = { Text("صوت فقط · الصيغة الأصلية") })
                    }
                    if (!audioOnly) {
                        Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf(360, 480, 720).forEach { height ->
                                FilterChip(
                                    selected = selectedHeight == height,
                                    onClick = { onHeightChange(height) },
                                    label = { Text("${height}p") }
                                )
                            }
                        }
                    }
                    Button(onClick = { onMediaDownload(media) }, enabled = engineReady && !mediaDownloading, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Download, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text(if (audioOnly) "تنزيل الصوت" else "تنزيل الفيديو")
                    }
                    if (!engineReady) Text(engineError.ifBlank { "يجري تجهيز محرك التنزيل أول مرة…" }, color = HamlhaRed, fontSize = 11.sp)
                    if (mediaDownloading) {
                        androidx.compose.material3.LinearProgressIndicator(progress = { mediaProgress / 100f }, modifier = Modifier.fillMaxWidth())
                        Text("$mediaProgress٪ · $mediaProgressLine", color = HamlhaBlue, fontSize = 11.sp, maxLines = 2)
                    }
                }
            }
        }

        Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFFEAF0F4))) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("تنبيه الاستخدام", fontWeight = FontWeight.Bold, color = HamlhaNavy)
                Text(
                    "يدعم التطبيق تحليل روابط الوسائط التي يستطيع محرك yt-dlp الوصول إليها، إضافة إلى الروابط المباشرة. قد تتطلب بعض المواقع تسجيل دخول أو ترفض الطلبات، ولا يدعم التطبيق المحتوى المحمي بـ DRM. نزّل فقط المحتوى الذي تملكه أو لديك إذن بحفظه، والتزم بشروط الموقع.",
                    fontSize = 12.sp,
                    color = Color(0xFF435866)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryPage(
    modifier: Modifier,
    downloads: List<DownloadStatus>,
    onOpen: (DownloadStatus) -> Unit,
    onRemove: (DownloadStatus) -> Unit,
    onCancel: (DownloadStatus) -> Unit,
    onRetry: (DownloadStatus) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("الكل") }
    val filterOptions = listOf("الكل", "فيديو", "صوت", "صور", "مستندات")
    val filteredDownloads = downloads.filter { status ->
        val matchesQuery = status.item.fileName.contains(searchQuery.trim(), ignoreCase = true)
        val category = categoryForMime(status.item.mimeType)
        val matchesFilter = selectedFilter == "الكل" || category == selectedFilter
        matchesQuery && matchesFilter
    }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("مكتبة التنزيلات", fontWeight = FontWeight.Bold, fontSize = 21.sp, color = HamlhaNavy)
        Text("تتحدث حالة الملفات تلقائيًا أثناء التنزيل.", fontSize = 12.sp, color = Color.Gray)
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("ابحث باسم الملف") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            filterOptions.forEach { option ->
                FilterChip(
                    selected = selectedFilter == option,
                    onClick = { selectedFilter = option },
                    label = { Text(option) }
                )
            }
        }

        if (downloads.isEmpty()) {
            Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Folder, contentDescription = null, tint = HamlhaBlue, modifier = Modifier.size(42.dp))
                        Text("لا توجد تنزيلات حتى الآن", fontWeight = FontWeight.SemiBold, color = HamlhaNavy)
                        Text("ابدأ بتنزيل ملف مباشر من الصفحة الرئيسية.", fontSize = 12.sp, color = Color.Gray)
                    }
                }
            }
        }

        if (downloads.isNotEmpty() && filteredDownloads.isEmpty()) {
            Text("لا توجد ملفات تطابق البحث أو التصنيف المحدد.", color = Color.Gray, fontSize = 13.sp)
        }

        filteredDownloads.forEach { status ->
            Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(status.item.fileName, fontWeight = FontWeight.SemiBold, color = HamlhaNavy)
                    Text(status.label, fontSize = 12.sp, color = if (status.failed) HamlhaRed else HamlhaBlue)
                    if (!status.complete && !status.failed) {
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { status.progress / 100f },
                            modifier = Modifier.fillMaxWidth()
                        )
                        val detail = if (status.totalBytes > 0) {
                            "${formatBytes(status.downloadedBytes)} من ${formatBytes(status.totalBytes)}"
                        } else {
                            formatBytes(status.downloadedBytes)
                        }
                        Text(detail, fontSize = 11.sp, color = Color.Gray)
                    } else if (status.complete && status.totalBytes > 0) {
                        Text(formatBytes(status.totalBytes), fontSize = 11.sp, color = Color.Gray)
                    }
                    Text("${formatDate(status.item.createdAt)} · ${status.item.mimeType}", fontSize = 10.sp, color = Color.Gray)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        if (status.complete) {
                            Button(onClick = { onOpen(status) }, modifier = Modifier.weight(1f)) { Text("فتح الملف") }
                        } else if (status.failed) {
                            Button(onClick = { onRetry(status) }, modifier = Modifier.weight(1f)) { Text("إعادة المحاولة") }
                        } else {
                            OutlinedButton(onClick = { onCancel(status) }, modifier = Modifier.weight(1f)) { Text("إلغاء التنزيل") }
                        }
                        TextButton(onClick = { onRemove(status) }) { Text("إزالة") }
                    }
                }
            }
        }
    }
}

private fun openDownloadedFile(
    context: Context,
    manager: DownloadManager,
    status: DownloadStatus,
    snackbarHost: SnackbarHostState,
    scope: kotlinx.coroutines.CoroutineScope
) {
    val uri = status.item.localUri?.let(Uri::parse) ?: manager.getUriForDownloadedFile(status.item.id)
    if (uri == null) {
        scope.launch { snackbarHost.showSnackbar("لم يتم العثور على الملف في التنزيلات.") }
        return
    }
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, status.item.mimeType)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching { context.startActivity(Intent.createChooser(intent, "فتح الملف")) }
        .onFailure { scope.launch { snackbarHost.showSnackbar("لا يوجد تطبيق مناسب لفتح هذا الملف.") } }
}


private fun publishDownloadedFile(context: Context, source: File): Uri {
    val mime = URLConnection.guessContentTypeFromName(source.name) ?: "application/octet-stream"
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, source.name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Hamlha")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("تعذر إنشاء ملف في مجلد التنزيلات.")
        try {
            context.contentResolver.openOutputStream(uri, "w")?.use { output -> source.inputStream().use { it.copyTo(output) } }
                ?: throw IllegalStateException("تعذر كتابة الملف في مجلد التنزيلات.")
            val ready = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            context.contentResolver.update(uri, ready, null, null)
            return uri
        } catch (error: Exception) {
            context.contentResolver.delete(uri, null, null)
            throw error
        }
    }
    val destinationDir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, "Hamlha").apply { mkdirs() }
    val destination = File(destinationDir, source.name)
    source.copyTo(destination, overwrite = true)
    return FileProvider.getUriForFile(context, "${context.packageName}.provider", destination)
}

private fun categoryForMime(mime: String): String = when {
    mime.startsWith("video/") -> "فيديو"
    mime.startsWith("audio/") -> "صوت"
    mime.startsWith("image/") -> "صور"
    mime == "application/pdf" -> "مستندات"
    else -> "أخرى"
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 0) return "غير معروف"
    if (bytes < 1_024) return "$bytes بايت"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var index = -1
    do {
        value /= 1_024.0
        index++
    } while (value >= 1_024 && index < units.lastIndex)
    return String.format(Locale.US, "%.1f %s", value, units[index])
}

private fun formatDate(timestamp: Long): String =
    SimpleDateFormat("yyyy/MM/dd · hh:mm a", Locale("ar")).format(Date(timestamp))
