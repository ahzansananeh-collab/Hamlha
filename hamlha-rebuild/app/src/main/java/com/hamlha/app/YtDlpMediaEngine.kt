package com.hamlha.app

import android.content.Context
import android.net.Uri
import android.os.Environment
import dev.ffmpegkit_maintained.ytdlp.DownloadProgressCallback
import dev.ffmpegkit_maintained.ytdlp.YtDlp
import dev.ffmpegkit_maintained.ytdlp.YtDlpRequest
import java.io.File
import java.util.Locale
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

/** yt-dlp engine for publicly accessible media the user is allowed to save. */
object YtDlpMediaEngine {
    @Volatile private var initialized = false
    @Volatile private var browserCookiesFile: File? = null

    @Synchronized
    fun initialize(context: Context) {
        if (!initialized) {
            YtDlp.init(context.applicationContext)
            browserCookiesFile = File(context.filesDir, "hamlha-browser-cookies.txt")
            initialized = true
        }
    }

    /** Runs yt-dlp's format-list operation. The wrapper exposes exit status, not stdout. */
    fun extract(url: String): ExtractedMedia {
        check(initialized) { "محرك التنزيل لم يكتمل تشغيله بعد." }
        val cleanUrl = url.trim()
        require(cleanUrl.startsWith("https://") || cleanUrl.startsWith("http://")) {
            "أدخل رابطًا يبدأ بـ https:// أو http://"
        }
        val request = YtDlpRequest(cleanUrl)
            .addOption("-F")
            .addOption("--no-playlist")
        attachBrowserCookies(request)
        var response = awaitResponse(YtDlp.executeAsync(request, null), 180)
        if (!response.isSuccess() && isYouTubeUrl(cleanUrl)) {
            // Retry with public YouTube clients that do not require a PO token.
            val fallbackRequest = YtDlpRequest(cleanUrl)
                .addOption("-F")
                .addOption("--no-playlist")
                .addOption("--extractor-args", "youtube:player_client=android_vr,web_embedded")
            attachBrowserCookies(fallbackRequest)
            response = awaitResponse(YtDlp.executeAsync(fallbackRequest, null), 180)
        }
        if (!response.isSuccess()) {
            throw IllegalStateException(
                "تعذر قراءة صيغ يوتيوب العامة. قد يكون المقطع غير قابل للتضمين أو يتطلب تحققًا إضافيًا."
            )
        }
        val host = Uri.parse(cleanUrl).host?.removePrefix("www.").orEmpty()
        return ExtractedMedia(
            url = cleanUrl,
            title = if (host.isBlank()) "وسائط من الرابط" else "وسائط من $host",
            thumbnail = null,
            durationSeconds = 0,
            uploader = null,
            // The user chooses a ceiling; yt-dlp falls back to the best available format.
            availableHeights = listOf(720, 480, 360)
        )
    }

    fun download(
        context: Context,
        media: ExtractedMedia,
        audioOnly: Boolean,
        maxHeight: Int,
        onProgress: (Int, String) -> Unit
    ): File {
        check(initialized) { "محرك التنزيل غير جاهز." }
        val root = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, "HamlhaEngine")
        check(root.exists() || root.mkdirs()) { "تعذر إنشاء مجلد التنزيل المؤقت." }
        val before = root.listFiles()?.map { it.name }?.toSet().orEmpty()
        val outputTemplate = File(root, "%(title).160B [%(id)s]-%(epoch)s.%(ext)s").absolutePath
        // The embedded free library does not bundle FFmpeg: select a progressive
        // video+audio format and retain source audio without transcoding.
        val format = if (audioOnly) "bestaudio/best" else "best[height<=$maxHeight][vcodec!=none][acodec!=none]/best[height<=$maxHeight]/best"
        val request = YtDlpRequest(media.url)
            .setOutputTemplate(outputTemplate)
            .addOption("-f", format)
            .addOption("--no-playlist")
            .addOption("--newline")
        val progress = object : DownloadProgressCallback {
            override fun onProgressUpdate(progress: Float, etaInSeconds: Long, line: String) {
                onProgress(progress.toInt().coerceIn(0, 100), line)
            }
        }
        attachBrowserCookies(request)
        var response = awaitResponse(YtDlp.executeAsync(request, progress), 2700)
        if (!response.isSuccess() && isYouTubeUrl(media.url)) {
            // Retry the actual file transfer with the same supported public clients.
            val fallbackRequest = YtDlpRequest(media.url)
                .setOutputTemplate(outputTemplate)
                .addOption("-f", format)
                .addOption("--no-playlist")
                .addOption("--newline")
                .addOption("--extractor-args", "youtube:player_client=android_vr,web_embedded")
            attachBrowserCookies(fallbackRequest)
            response = awaitResponse(YtDlp.executeAsync(fallbackRequest, progress), 2700)
        }
        if (!response.isSuccess()) {
            throw IllegalStateException(
                "رفض يوتيوب جلب الملف عبر المشغلات العامة المتاحة. قد يتطلب المقطع تحققًا أو تسجيل دخول أو قد يكون محميًا."
            )
        }
        val output = root.listFiles()?.filter { file ->
            file.isFile && !file.name.endsWith(".part") && file.length() > 0 && file.name !in before
        }?.maxByOrNull { it.lastModified() }
        return output ?: throw IllegalStateException("لم يعثر التطبيق على الملف بعد انتهاء المحرك. تحقق من مساحة التخزين.")
    }

    private fun attachBrowserCookies(request: YtDlpRequest) {
        val file = browserCookiesFile
        if (file != null && file.isFile && file.length() > 0L) {
            request.addOption("--cookies", file.absolutePath)
        }
    }

    private fun isYouTubeUrl(url: String): Boolean {
    val host = Uri.parse(url).host?.lowercase(Locale.US)?.removePrefix("www.") ?: return false
    return host == "youtu.be" || host == "youtube.com" || host.endsWith(".youtube.com")
}

    private fun awaitResponse(future: java.util.concurrent.Future<dev.ffmpegkit_maintained.ytdlp.YtDlpResponse>, timeoutSeconds: Long) = try {
        future.get(timeoutSeconds, TimeUnit.SECONDS)
    } catch (error: ExecutionException) {
        val detail = error.cause?.message ?: error.message.orEmpty()
        throw IllegalStateException(summarizeError(detail), error.cause ?: error)
    } catch (error: Exception) {
        throw IllegalStateException(summarizeError(error.message.orEmpty()), error)
    }

    private fun summarizeError(raw: String): String = when {
        raw.contains("Unsupported URL", true) -> "هذا الموقع أو الرابط غير مدعوم حاليًا."
        raw.contains("Private video", true) || raw.contains("Sign in", true) || raw.contains("login required", true) -> "المحتوى خاص أو يتطلب تسجيل الدخول من الموقع."
        raw.contains("not available", true) -> "المحتوى غير متاح من هذا الموقع أو في منطقتك."
        raw.contains("DRM", true) -> "هذا المحتوى محمي بنظام DRM ولا يدعمه التطبيق."
        raw.contains("Requested format is not available", true) -> "الجودة المطلوبة غير متاحة؛ جرّب جودة أقل."
        raw.contains("HTTP Error 403", true) || raw.contains("Forbidden", true) -> "رفض الموقع طلب التنزيل. قد يتطلب متصفحًا أو تحققًا إضافيًا."
        raw.isBlank() -> "تعذر تحليل الرابط. قد يكون الموقع غير مدعوم أو يتطلب تحققًا إضافيًا."
        else -> raw.lineSequence().map { it.trim() }.lastOrNull { it.isNotBlank() }?.take(240) ?: "تعذر تحليل الرابط."
    }
}

data class ExtractedMedia(
    val url: String,
    val title: String,
    val thumbnail: String?,
    val durationSeconds: Int,
    val uploader: String?,
    val availableHeights: List<Int>
)

fun formatDuration(seconds: Int): String {
    if (seconds <= 0) return "غير معروف"
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val secs = seconds % 60
    return if (hours > 0) String.format(Locale.US, "%d:%02d:%02d", hours, minutes, secs)
    else String.format(Locale.US, "%d:%02d", minutes, secs)
}
