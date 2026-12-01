package com.hamlha.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val shared = when (intent?.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            Intent.ACTION_VIEW -> intent.dataString.orEmpty()
            else -> ""
        }
        setContent { HamlhaApp(shared) }
    }
}

@Composable
fun HamlhaApp(sharedLink: String = "") {
    val context = LocalContext.current
    var link by remember { mutableStateOf(sharedLink) }
    var detected by remember { mutableStateOf("") }
    var showAbout by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val colors = lightColorScheme(primary = androidx.compose.ui.graphics.Color(0xFF176B5B), secondary = androidx.compose.ui.graphics.Color(0xFF48B89A), background = androidx.compose.ui.graphics.Color(0xFFF5F8F7))

    MaterialTheme(colorScheme = colors) {
        CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl) {
            Scaffold(containerColor = colors.background, bottomBar = {
                NavigationBar {
                    NavigationBarItem(selected = true, onClick = { showAbout = false }, icon = { Icon(Icons.Default.Link, null) }, label = { Text("الرئيسية") })
                    NavigationBarItem(selected = false, onClick = { message = "ستتوفر مكتبة التنزيلات بعد إضافة محرك التنزيل." }, icon = { Icon(Icons.Default.VideoLibrary, null) }, label = { Text("المكتبة") })
                    NavigationBarItem(selected = false, onClick = { showAbout = true }, icon = { Icon(Icons.Default.Info, null) }, label = { Text("حول التطبيق") })
                }
            }) { padding ->
                Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(28.dp))
                    Text("حمّلها", fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, color = colors.primary)
                    Text("Hamlha • تنزيل الوسائط بسهولة", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(28.dp))
                    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text("ضع رابط الوسائط", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            OutlinedTextField(value = link, onValueChange = { link = it; detected = platform(it) }, modifier = Modifier.fillMaxWidth(), placeholder = { Text("https://...") }, minLines = 2, leadingIcon = { Icon(Icons.Default.Link, null) })
                            OutlinedButton(onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                link = clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                detected = platform(link)
                            }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.ContentPaste, null); Spacer(Modifier.width(8.dp)); Text("لصق الرابط") }
                            if (detected.isNotBlank()) Text("المنصة: $detected", color = colors.primary, fontWeight = FontWeight.SemiBold)
                            Button(onClick = {
                                val uri = runCatching { Uri.parse(link.trim()) }.getOrNull()
                                if (uri != null && (uri.scheme == "https" || uri.scheme == "http") && uri.host != null) {
                                    message = "تم التحقق مبدئيًا من الرابط. محرك التحليل والتنزيل المركزي قيد الإضافة، لذلك لم يبدأ تنزيل الملف بعد."
                                } else message = "أدخل رابطًا صحيحًا يبدأ بـ https:// أو http://"
                            }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) { Icon(Icons.Default.Download, null); Spacer(Modifier.width(8.dp)); Text("تحليل الرابط") }
                            Text("نزّل فقط المحتوى الذي تملك حق تنزيله أو يسمح مصدره بذلك.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                    Text("سهل • عربي • بدون حساب", color = colors.primary, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(30.dp))
                }
            }
            if (showAbout) AlertDialog(onDismissRequest = { showAbout = false }, title = { Text("حول التطبيق", fontWeight = FontWeight.Bold) }, text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("حمّلها | Hamlha", fontWeight = FontWeight.Bold, color = colors.primary)
                    Text("تم إنشاء هذا التطبيق بواسطة نبيل القاسمي")
                    Text("للتواصل")
                    Text("+967 772345072", color = colors.primary, fontWeight = FontWeight.SemiBold)
                    Text("الإصدار 1.0.0", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }, confirmButton = { TextButton(onClick = { showAbout = false }) { Text("إغلاق") } })
            if (message.isNotBlank()) AlertDialog(onDismissRequest = { message = "" }, title = { Text("حمّلها") }, text = { Text(message) }, confirmButton = { TextButton(onClick = { message = "" }) { Text("حسنًا") } })
        }
    }
}

fun platform(url: String): String {
    val host = runCatching { Uri.parse(url).host?.lowercase().orEmpty() }.getOrDefault("")
    return when {
        "tiktok.com" in host -> "TikTok"
        "instagram.com" in host -> "Instagram"
        "facebook.com" in host || "fb.watch" in host -> "Facebook"
        "youtube.com" in host || "youtu.be" in host -> "YouTube"
        "twitter.com" in host || "x.com" in host -> "X / Twitter"
        "snapchat.com" in host -> "Snapchat"
        "telegram.org" in host || "t.me" in host -> "Telegram"
        "pinterest." in host -> "Pinterest"
        "reddit.com" in host -> "Reddit"
        host.isNotBlank() -> host
        else -> ""
    }
}
