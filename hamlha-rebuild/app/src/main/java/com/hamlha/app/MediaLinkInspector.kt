package com.hamlha.app

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLConnection
import java.util.Locale

 data class InspectionResult(
    val success: Boolean,
    val message: String,
    val url: String = "",
    val mimeType: String = "application/octet-stream",
    val fileName: String = "",
    val sizeBytes: Long = -1L
)

/**
 * Checks that a URL serves a directly downloadable file. It deliberately does not
 * extract protected streams, bypass logins, defeat DRM, or scrape social-network pages.
 */
object MediaLinkInspector {
    fun inspect(rawUrl: String): InspectionResult {
        val uri = MediaUrlRules.validateHttpUrl(rawUrl)
            ?: return InspectionResult(false, "أدخل رابطًا صحيحًا يبدأ بـ https:// أو http://")

        if (MediaUrlRules.isBlockedStreamingUrl(rawUrl)) {
            return InspectionResult(false, "هذا رابط بث أو قائمة تشغيل، وليس ملفًا مباشرًا يمكن تنزيله بهذه الطريقة.")
        }

        var connection: HttpURLConnection? = null
        try {
            connection = (uri.toURL().openConnection() as? HttpURLConnection)
                ?: return InspectionResult(false, "نوع الرابط غير مدعوم.")
            connection.instanceFollowRedirects = true
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.setRequestProperty("User-Agent", USER_AGENT)
            connection.setRequestProperty("Accept", "video/*, audio/*, image/*, application/pdf, application/octet-stream;q=0.8")
            connection.requestMethod = "HEAD"

            var responseCode = connection.responseCode
            if (responseCode == HttpURLConnection.HTTP_BAD_METHOD || responseCode == HttpURLConnection.HTTP_NOT_IMPLEMENTED) {
                connection.disconnect()
                connection = (uri.toURL().openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 10_000
                    readTimeout = 10_000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", USER_AGENT)
                    setRequestProperty("Range", "bytes=0-0")
                    setRequestProperty("Accept", "*/*")
                }
                responseCode = connection.responseCode
            }

            if (responseCode !in 200..299 && responseCode != HttpURLConnection.HTTP_PARTIAL) {
                return InspectionResult(false, httpErrorMessage(responseCode))
            }

            val mime = connection.contentType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)
                ?: URLConnection.guessContentTypeFromName(uri.path)
            val disposition = connection.getHeaderField("Content-Disposition")
            val fromHeader = extractFileName(disposition)
            val extension = MediaUrlRules.extensionFromUrl(connection.url.toString())
                .ifBlank { MediaUrlRules.extensionFromUrl(rawUrl) }
                .ifBlank { MediaUrlRules.extensionFromFileName(fromHeader.orEmpty()) }
            val effectiveMime = when {
                mime.isNullOrBlank() || mime == "application/octet-stream" -> MediaUrlRules.mimeFromExtension(extension) ?: mime.orEmpty()
                else -> mime
            }

            if (effectiveMime == "text/html" || effectiveMime == "application/xhtml+xml" || effectiveMime.startsWith("text/")) {
                return InspectionResult(false, "الرابط يفتح صفحة ويب وليس ملف وسائط مباشرًا. استخدم رابط الملف المباشر أو خيار التنزيل الرسمي في المنصة.")
            }
            if (!MediaUrlRules.isAllowedMime(effectiveMime, extension)) {
                return InspectionResult(false, "لم أتمكن من التحقق من أن الرابط ملف فيديو أو صوت أو صورة أو PDF مباشر.")
            }

            val fromPath = connection.url.path?.substringAfterLast('/')
            val fileName = MediaUrlRules.safeFileName(fromHeader ?: fromPath, extension.ifBlank { extensionForMime(effectiveMime) })
            val contentRange = connection.getHeaderField("Content-Range")
            val totalFromRange = Regex("/([0-9]+)$").find(contentRange.orEmpty())?.groupValues?.getOrNull(1)?.toLongOrNull()
            val length = totalFromRange ?: connection.getHeaderFieldLong("Content-Length", -1L)
            if (length == 0L) return InspectionResult(false, "الملف فارغ ولا يحتوي على بيانات.")

            return InspectionResult(
                success = true,
                message = "تم التحقق من أن الرابط يشير إلى ملف مباشر قابل للتنزيل.",
                url = connection.url.toString(),
                mimeType = effectiveMime.ifBlank { "application/octet-stream" },
                fileName = fileName,
                sizeBytes = length
            )
        } catch (_: java.net.SocketTimeoutException) {
            return InspectionResult(false, "انتهت مهلة الاتصال. تحقق من الإنترنت أو جرّب الرابط مرة أخرى.")
        } catch (_: javax.net.ssl.SSLException) {
            return InspectionResult(false, "تعذر إنشاء اتصال آمن بالموقع. تأكد من صحة الرابط والشهادة.")
        } catch (_: Exception) {
            return InspectionResult(false, "تعذر الوصول إلى الرابط. قد يتطلب تسجيل دخول أو لا يسمح بالاتصال المباشر.")
        } finally {
            connection?.disconnect()
        }
    }

    private fun extractFileName(disposition: String?): String? {
        if (disposition.isNullOrBlank()) return null
        val encoded = Regex("filename\\*=UTF-8''([^;]+)", RegexOption.IGNORE_CASE)
            .find(disposition)?.groupValues?.getOrNull(1)
        if (!encoded.isNullOrBlank()) return encoded.trim().trim('"', '\'')
        return Regex("filename=\"?([^\";]+)\"?", RegexOption.IGNORE_CASE)
            .find(disposition)?.groupValues?.getOrNull(1)?.trim()
    }

    private fun extensionForMime(mime: String): String = when (mime) {
        "video/mp4" -> "mp4"
        "video/quicktime" -> "mov"
        "video/webm" -> "webm"
        "video/x-matroska" -> "mkv"
        "video/x-msvideo" -> "avi"
        "audio/mpeg" -> "mp3"
        "audio/mp4" -> "m4a"
        "audio/aac" -> "aac"
        "audio/wav" -> "wav"
        "audio/ogg" -> "ogg"
        "audio/opus" -> "opus"
        "audio/flac" -> "flac"
        "image/jpeg" -> "jpg"
        "image/png" -> "png"
        "image/webp" -> "webp"
        "image/gif" -> "gif"
        "application/pdf" -> "pdf"
        else -> "bin"
    }

    private fun httpErrorMessage(code: Int): String = when (code) {
        401, 403 -> "الموقع يمنع الوصول المباشر إلى الملف أو يتطلب تسجيل الدخول."
        404 -> "الملف غير موجود أو أن الرابط منتهي الصلاحية."
        405, 501 -> "الموقع لا يدعم التحقق من الملف بهذه الطريقة."
        429 -> "الموقع يقيّد الطلبات مؤقتًا. حاول لاحقًا."
        in 500..599 -> "حدث خطأ في خادم الموقع ($code). حاول لاحقًا."
        else -> "رفض الموقع الرابط (رمز الاستجابة $code)."
    }

    private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36 Hamlha/1.1"
}
