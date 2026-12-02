package com.hamlha.app

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.database.Cursor
import org.json.JSONArray
import org.json.JSONObject

 data class SavedDownload(
    val id: Long,
    val url: String,
    val fileName: String,
    val mimeType: String,
    val createdAt: Long,
    val localUri: String? = null
)

data class DownloadStatus(
    val item: SavedDownload,
    val label: String,
    val progress: Int,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val complete: Boolean,
    val failed: Boolean
)

class DownloadHistory(context: Context) {
    private val context = context.applicationContext
    private val prefs = context.getSharedPreferences("hamlha_download_history", Context.MODE_PRIVATE)

    @Synchronized
    fun add(item: SavedDownload) {
        val items = readItems().filterNot { it.id == item.id }.toMutableList()
        items.add(0, item)
        writeItems(items.take(MAX_ITEMS))
    }

    @Synchronized
    fun addLocal(url: String, fileName: String, mimeType: String, uri: String) {
        add(SavedDownload(-System.currentTimeMillis(), url, fileName, mimeType, System.currentTimeMillis(), uri))
    }

    @Synchronized
    fun remove(id: Long) {
        writeItems(readItems().filterNot { it.id == id })
    }

    @Synchronized
    fun all(): List<SavedDownload> = readItems()

    fun statuses(manager: DownloadManager): List<DownloadStatus> {
        return all().mapNotNull { item ->
            if (item.localUri != null) queryLocalStatus(item) else queryStatus(manager, item)
        }
    }

    private fun queryLocalStatus(item: SavedDownload): DownloadStatus? {
        return try {
            val size = context.contentResolver.openFileDescriptor(Uri.parse(item.localUri), "r")?.use { it.statSize } ?: return null
            DownloadStatus(item, "اكتمل التنزيل", 100, size, size, true, false)
        } catch (_: Exception) {
            null
        }
    }

    private fun queryStatus(manager: DownloadManager, item: SavedDownload): DownloadStatus? {
        var cursor: Cursor? = null
        return try {
            cursor = manager.query(DownloadManager.Query().setFilterById(item.id))
            if (cursor == null || !cursor.moveToFirst()) return null

            val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val downloaded = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            val progress = if (total > 0L) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else 0
            val reasonIndex = cursor.getColumnIndex(DownloadManager.COLUMN_REASON)
            val reason = if (reasonIndex >= 0) cursor.getInt(reasonIndex) else 0

            val label = when (status) {
                DownloadManager.STATUS_PENDING -> "في قائمة الانتظار"
                DownloadManager.STATUS_RUNNING -> if (total > 0) "جارٍ التنزيل · $progress٪" else "جارٍ التنزيل"
                DownloadManager.STATUS_PAUSED -> "متوقف مؤقتًا"
                DownloadManager.STATUS_SUCCESSFUL -> "اكتمل التنزيل"
                DownloadManager.STATUS_FAILED -> "فشل التنزيل${reasonText(reason)}"
                else -> "حالة غير معروفة"
            }
            DownloadStatus(
                item = item,
                label = label,
                progress = progress,
                downloadedBytes = downloaded,
                totalBytes = total,
                complete = status == DownloadManager.STATUS_SUCCESSFUL,
                failed = status == DownloadManager.STATUS_FAILED
            )
        } catch (_: Exception) {
            null
        } finally {
            cursor?.close()
        }
    }

    private fun reasonText(reason: Int): String = when (reason) {
        DownloadManager.ERROR_CANNOT_RESUME -> " (تعذر الاستئناف)"
        DownloadManager.ERROR_DEVICE_NOT_FOUND -> " (مساحة التخزين غير متاحة)"
        DownloadManager.ERROR_FILE_ALREADY_EXISTS -> " (الملف موجود مسبقًا)"
        DownloadManager.ERROR_FILE_ERROR -> " (مشكلة في الملف أو التخزين)"
        DownloadManager.ERROR_HTTP_DATA_ERROR -> " (خطأ في بيانات الاتصال)"
        DownloadManager.ERROR_INSUFFICIENT_SPACE -> " (لا توجد مساحة كافية)"
        DownloadManager.ERROR_TOO_MANY_REDIRECTS -> " (تحويلات كثيرة من الموقع)"
        DownloadManager.ERROR_UNHANDLED_HTTP_CODE -> " (رفض الموقع الطلب)"
        DownloadManager.ERROR_UNKNOWN -> " (خطأ غير معروف)"
        else -> ""
    }

    private fun readItems(): List<SavedDownload> {
        val raw = prefs.getString(KEY_ITEMS, "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val obj = array.optJSONObject(index) ?: continue
                    val id = obj.optLong("id", 0L)
                    val localUri = obj.optString("localUri").takeIf { it.isNotBlank() && it != "null" }
                    if (id == 0L || (id < 0L && localUri == null)) continue
                    add(
                        SavedDownload(
                            id = id,
                            url = obj.optString("url"),
                            fileName = obj.optString("name", "ملف"),
                            mimeType = obj.optString("mime", "application/octet-stream"),
                            createdAt = obj.optLong("created", 0L),
                            localUri = localUri
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeItems(items: List<SavedDownload>) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject()
                    .put("id", item.id)
                    .put("url", item.url)
                    .put("name", item.fileName)
                    .put("mime", item.mimeType)
                    .put("created", item.createdAt)
                    .put("localUri", item.localUri ?: "")
            )
        }
        prefs.edit().putString(KEY_ITEMS, array.toString()).apply()
    }

    companion object {
        private const val KEY_ITEMS = "items"
        private const val MAX_ITEMS = 150
    }
}
