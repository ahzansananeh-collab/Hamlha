package com.hamlha.app

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale

/** Pure URL and filename rules; kept separate so they can be unit-tested without Android. */
object MediaUrlRules {
    private val extensions = mapOf(
        "mp4" to "video/mp4",
        "m4v" to "video/mp4",
        "mov" to "video/quicktime",
        "webm" to "video/webm",
        "mkv" to "video/x-matroska",
        "avi" to "video/x-msvideo",
        "mp3" to "audio/mpeg",
        "m4a" to "audio/mp4",
        "aac" to "audio/aac",
        "wav" to "audio/wav",
        "ogg" to "audio/ogg",
        "opus" to "audio/opus",
        "flac" to "audio/flac",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
        "webp" to "image/webp",
        "gif" to "image/gif",
        "bmp" to "image/bmp",
        "heic" to "image/heic",
        "pdf" to "application/pdf"
    )

    private val blockedStreamingExtensions = setOf("m3u8", "mpd", "ts", "m4s", "ism", "isml")

    fun validateHttpUrl(raw: String): URI? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > 8_192) return null
        return try {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase(Locale.ROOT)
            if (scheme !in setOf("http", "https")) return null
            if (uri.host.isNullOrBlank() || uri.userInfo != null) return null
            uri
        } catch (_: Exception) {
            null
        }
    }

    fun extensionFromUrl(raw: String): String {
        val uri = validateHttpUrl(raw) ?: return ""
        return extensionFromFileName(uri.path?.substringAfterLast('/').orEmpty())
    }

    fun extensionFromFileName(raw: String): String {
        val name = raw.substringAfterLast('/').substringAfterLast('\\').substringBefore(';').trim()
        val last = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return last.takeIf { it.matches(Regex("[a-z0-9]{1,8}")) }.orEmpty()
    }

    fun isBlockedStreamingUrl(raw: String): Boolean = extensionFromUrl(raw) in blockedStreamingExtensions

    fun mimeFromExtension(extension: String): String? = extensions[extension.lowercase(Locale.ROOT)]

    fun isAllowedMime(mime: String?, extension: String): Boolean {
        val normalized = mime?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (normalized in setOf(
                "application/vnd.apple.mpegurl", "application/x-mpegurl", "application/dash+xml",
                "video/mp2t", "application/vnd.ms-sstr+xml"
            )) return false
        if (normalized.startsWith("video/") || normalized.startsWith("audio/") || normalized.startsWith("image/")) {
            return !isBlockedStreamingUrl("https://example.invalid/file.$extension")
        }
        if (normalized == "application/pdf") return true
        return normalized == "application/octet-stream" && mimeFromExtension(extension) != null
    }

    fun safeFileName(candidate: String?, fallbackExtension: String = "bin"): String {
        val decoded = candidate
            ?.let { runCatching { URLDecoder.decode(it.replace("+", "%2B"), StandardCharsets.UTF_8.name()) }.getOrNull() }
            .orEmpty()
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("[\\u0000-\\u001F\\\\/:*?\"<>|]"), "_")
            .trim()
            .trim('.')
            .take(160)

        val base = decoded.ifBlank { "media_${System.currentTimeMillis()}" }
        val validExt = fallbackExtension.lowercase(Locale.ROOT).takeIf { it.matches(Regex("[a-z0-9]{1,8}")) }
        return if (base.substringAfterLast('.', "").isNotBlank()) base else "$base.${validExt ?: "bin"}"
    }
}
