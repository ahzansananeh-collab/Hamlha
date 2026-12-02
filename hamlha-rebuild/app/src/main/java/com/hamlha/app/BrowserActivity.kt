package com.hamlha.app

import android.app.Activity
import android.app.DownloadManager
import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Environment
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.URLUtil
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import android.net.Uri
import java.io.File

class BrowserActivity : ComponentActivity() {
    companion object {
        const val EXTRA_URL = "hamlha.browser.url"
    }

    private lateinit var webView: WebView
    private lateinit var address: EditText
    private lateinit var cookies: CookieManager

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cookies = CookieManager.getInstance()
        cookies.setAcceptCookie(true)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(245, 247, 249))
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(8, 8, 8, 8)
            setBackgroundColor(Color.WHITE)
        }
        address = EditText(this).apply {
            hint = "رابط الموقع أو الفيديو"
            setSingleLine(true)
            setText("https://www.youtube.com")
        }
        bar.addView(address, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(Button(this).apply {
            text = "اذهب"
            setOnClickListener { loadAddress() }
        })
        root.addView(bar)
        root.addView(TextView(this).apply {
            text = "تصفح الموقع أو سجّل الدخول، ثم استخدم الزر أدناه لإرسال الرابط إلى حمّلها."
            textSize = 12f
            setTextColor(Color.DKGRAY)
            setPadding(12, 4, 12, 8)
        })

        webView = WebView(this)
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.allowFileAccess = false
        webView.settings.allowContentAccess = false
        webView.settings.javaScriptCanOpenWindowsAutomatically = false
        webView.settings.mediaPlaybackRequiresUserGesture = true
        if (android.os.Build.VERSION.SDK_INT >= 26) webView.settings.safeBrowsingEnabled = true
        cookies.setAcceptThirdPartyCookies(webView, true)
        webView.webChromeClient = WebChromeClient()
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val scheme = request?.url?.scheme ?: return false
                return scheme != "https" && scheme != "http"
            }
            override fun onPageFinished(view: WebView?, url: String?) {
                if (!url.isNullOrBlank() && !address.hasFocus()) address.setText(url)
                cookies.flush()
            }
        }
        webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            if (url.startsWith("https://") || url.startsWith("http://")) {
                try {
                    val name = URLUtil.guessFileName(url, contentDisposition, mimeType).replace("/", "_")
                    val request = DownloadManager.Request(Uri.parse(url))
                        .setTitle(name)
                        .setDescription("يتم تنزيل الملف بواسطة حمّلها")
                        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                        .setAllowedNetworkTypes(DownloadManager.Request.NETWORK_WIFI or DownloadManager.Request.NETWORK_MOBILE)
                        .setAllowedOverRoaming(false)
                        .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "Hamlha/$name")
                    request.addRequestHeader("User-Agent", userAgent ?: webView.settings.userAgentString)
                    cookies.getCookie(url)?.takeIf { it.isNotBlank() }?.let {
                        request.addRequestHeader("Cookie", it)
                    }
                    webView.url?.takeIf { it.startsWith("https://") || it.startsWith("http://") }?.let {
                        request.addRequestHeader("Referer", it)
                    }
                    val manager = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
                    manager.enqueue(request)
                    Toast.makeText(this, "بدأ تنزيل $name في مجلد Downloads/Hamlha", Toast.LENGTH_LONG).show()
                } catch (_: Exception) {
                    Toast.makeText(this, "تعذر بدء تنزيل هذا الملف", Toast.LENGTH_SHORT).show()
                }
            } else {
                Toast.makeText(this, "هذا الرابط ليس ملفًا مباشرًا قابلًا للتنزيل من مدير التنزيلات", Toast.LENGTH_LONG).show()
            }
        }
        root.addView(webView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        root.addView(Button(this).apply {
            text = "استخدام الرابط في حمّلها"
            setOnClickListener { returnCurrentPage() }
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        root.addView(Button(this).apply {
            text = "مسح جلسة التصفح"
            setOnClickListener {
                cookies.removeAllCookies {
                    cookies.flush()
                    File(filesDir, "hamlha-browser-cookies.txt").delete()
                    Toast.makeText(this@BrowserActivity, "تم مسح جلسة التصفح المحفوظة", Toast.LENGTH_SHORT).show()
                }
            }
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        setContentView(root)
        webView.loadUrl(intent.getStringExtra(EXTRA_URL) ?: "https://www.youtube.com")
    }

    private fun loadAddress() {
        val raw = address.text?.toString()?.trim().orEmpty()
        val url = if (raw.startsWith("https://") || raw.startsWith("http://")) raw else "https://$raw"
        if (Uri.parse(url).host.isNullOrBlank()) {
            Toast.makeText(this, "أدخل رابطًا صحيحًا", Toast.LENGTH_SHORT).show()
        } else webView.loadUrl(url)
    }

    private fun returnCurrentPage() {
        val url = webView.url.orEmpty()
        if (!(url.startsWith("https://") || url.startsWith("http://"))) {
            Toast.makeText(this, "افتح صفحة ويب أولاً", Toast.LENGTH_SHORT).show()
            return
        }
        cookies.flush()
        saveCookieJar(url, cookies.getCookie(url).orEmpty())
        setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_URL, url))
        finish()
    }

    private fun saveCookieJar(url: String, header: String) {
        val file = File(filesDir, "hamlha-browser-cookies.txt")
        if (header.isBlank()) return
        val host = Uri.parse(url).host?.lowercase()?.removePrefix("www.").orEmpty()
        if (host.isBlank()) return
        val domain = when {
            host == "m.youtube.com" || host.endsWith(".youtube.com") || host == "youtube.com" -> ".youtube.com"
            host.endsWith(".tiktok.com") || host == "tiktok.com" -> ".tiktok.com"
            host.endsWith(".instagram.com") || host == "instagram.com" -> ".instagram.com"
            host.endsWith(".facebook.com") || host == "facebook.com" -> ".facebook.com"
            else -> ".$host"
        }
        val secure = if (url.startsWith("https://")) "TRUE" else "FALSE"
        val rows = header.split(";").mapNotNull { raw ->
            val pair = raw.trim().split("=", limit = 2)
            if (pair.size != 2 || pair[0].isBlank()) null else {
                val name = pair[0].replace("\t", "").replace("\n", "")
                val value = pair[1].replace("\t", "").replace("\n", "")
                if (name.isBlank()) null else "$domain\tTRUE\t/\t$secure\t0\t$name\t$value"
            }
        }
        if (rows.isEmpty()) return
        val merged = linkedMapOf<String, String>()
        if (file.isFile) {
            file.readLines().filter { it.isNotBlank() && !it.startsWith("#") }.forEach { line ->
                val fields = line.split("\t")
                if (fields.size >= 7) merged[fields[0] + "|" + fields[2] + "|" + fields[5]] = line
            }
        }
        rows.forEach { line ->
            val fields = line.split("\t")
            if (fields.size >= 7) merged[fields[0] + "|" + fields[2] + "|" + fields[5]] = line
        }
        file.writeText("# Netscape HTTP Cookie File\n" + merged.values.joinToString("\n") + "\n")
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) webView.goBack()
        else super.onBackPressed()
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            webView.stopLoading()
            webView.destroy()
        }
        super.onDestroy()
    }
}
