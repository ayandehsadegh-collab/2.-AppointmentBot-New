package com.appointmentbot.schedule

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * SAF-based output folder: persistable tree URI, HTML per applicant, TXT logs under «لاگ».
 * All I/O on Dispatchers.IO.
 */
class OutputStorage(private val context: Context) {

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val mutex = Mutex()

    fun getTreeUri(): Uri? =
        prefs.getString(KEY_URI, null)?.let { runCatching { Uri.parse(it) }.getOrNull() }

    fun getDisplayName(): String? = prefs.getString(KEY_NAME, null)

    fun hasValidAccess(): Boolean {
        val uri = getTreeUri() ?: return false
        return try {
            val doc = DocumentFile.fromTreeUri(context, uri)
            doc != null && doc.canWrite()
        } catch (_: Exception) {
            false
        }
    }

    fun setTreeUri(uri: Uri, displayName: String?) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            context.contentResolver.takePersistableUriPermission(uri, flags)
        } catch (_: SecurityException) {
            // still store; may work for session
        }
        prefs.edit()
            .putString(KEY_URI, uri.toString())
            .putString(KEY_NAME, displayName ?: uri.lastPathSegment ?: uri.toString())
            .apply()
    }

    fun clearTreeUri() {
        getTreeUri()?.let { uri ->
            try {
                context.contentResolver.releasePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            } catch (_: Exception) {}
        }
        prefs.edit().remove(KEY_URI).remove(KEY_NAME).apply()
    }

    private fun root(): DocumentFile? {
        val uri = getTreeUri() ?: return null
        return DocumentFile.fromTreeUri(context, uri)?.takeIf { it.canWrite() }
    }

    private fun logDir(root: DocumentFile): DocumentFile? {
        root.findFile(LOG_FOLDER)?.let { if (it.isDirectory) return it }
        return root.createDirectory(LOG_FOLDER)
    }

    /** Unique name: base.ext, base_2.ext, … */
    private fun uniqueFile(parent: DocumentFile, baseName: String, ext: String): DocumentFile? {
        val safeBase = sanitizeFileBase(baseName).ifBlank { "output" }
        var name = "$safeBase.$ext"
        var n = 1
        while (parent.findFile(name) != null) {
            n++
            name = "${safeBase}_$n.$ext"
            if (n > 500) return null
        }
        return parent.createFile(if (ext == "html") "text/html" else "text/plain", name)
    }

    suspend fun appendLogLine(
        profileId: String,
        profileName: String,
        line: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                val root = root() ?: return@withContext Result.failure(IllegalStateException("پوشه ذخیره‌سازی انتخاب نشده یا دسترسی ندارد"))
                val dir = logDir(root) ?: return@withContext Result.failure(IllegalStateException("ایجاد پوشه لاگ ناموفق"))
                val fileName = sanitizeFileBase(profileName.ifBlank { profileId }) + ".txt"
                var file = dir.findFile(fileName)
                if (file == null || !file.exists()) {
                    file = dir.createFile("text/plain", fileName)
                        ?: return@withContext Result.failure(IllegalStateException("ایجاد فایل لاگ ناموفق"))
                }
                val existing = readAll(file)
                val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
                val next = if (existing.isBlank()) line else existing.trimEnd() + "\n" + line
                // If line already has time prefix use as-is when caller provided; else prefix
                val toWrite = if (line.startsWith("[")) next else {
                    val withStamp = "[$stamp] $line"
                    if (existing.isBlank()) withStamp else existing.trimEnd() + "\n" + withStamp
                }
                writeAll(file, if (line.startsWith("[")) next else {
                    val withStamp = "[$stamp] $line"
                    if (existing.isBlank()) withStamp else existing.trimEnd() + "\n" + withStamp
                })
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    suspend fun writeHeaderLog(
        profileId: String,
        profileName: String,
        mode: RunMode,
        scheduledLabel: String?,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val date = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val header = buildString {
            appendLine("=== لاگ متقاضی ===")
            appendLine("نام: $profileName")
            appendLine("شناسه: $profileId")
            appendLine("تاریخ: $date")
            appendLine("نوع اجرا: ${if (mode == RunMode.IMMEDIATE) "فوری" else "زمان‌بندی‌شده"}")
            if (!scheduledLabel.isNullOrBlank()) appendLine("زمان‌بندی: $scheduledLabel")
            appendLine("--- مراحل ---")
        }
        appendLogRaw(profileId, profileName, header)
    }

    private suspend fun appendLogRaw(profileId: String, profileName: String, text: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                try {
                    val root = root() ?: return@withContext Result.failure(IllegalStateException("پوشه انتخاب نشده"))
                    val dir = logDir(root) ?: return@withContext Result.failure(IllegalStateException("پوشه لاگ"))
                    val fileName = sanitizeFileBase(profileName.ifBlank { profileId }) + ".txt"
                    var file = dir.findFile(fileName)
                    if (file == null) file = dir.createFile("text/plain", fileName)
                    if (file == null) return@withContext Result.failure(IllegalStateException("فایل لاگ"))
                    val existing = readAll(file)
                    writeAll(file, if (existing.isBlank()) text else existing.trimEnd() + "\n" + text)
                    Result.success(Unit)
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
        }

    data class HtmlSaveResult(
        val ok: Boolean,
        val fileName: String?,
        val message: String,
        val outcomeHint: ApplicantOutcome,
    )

    suspend fun saveHtml(
        profileId: String,
        profileName: String,
        html: String?,
        suffix: String = "",
        isErrorPage: Boolean = false,
    ): HtmlSaveResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                val root = root() ?: return@withContext HtmlSaveResult(
                    false, null, "پوشه ذخیره‌سازی انتخاب نشده یا دسترسی ندارد", ApplicantOutcome.NO_HTML,
                )
                val base = buildHtmlBaseName(profileName, profileId, suffix, isErrorPage)
                val content = when {
                    !html.isNullOrBlank() -> html
                    isErrorPage -> errorHtmlStub(profileName, profileId, "HTML واقعی در دسترس نبود")
                    else -> return@withContext HtmlSaveResult(
                        false, null, "محتوای HTML خالی بود", ApplicantOutcome.NO_HTML,
                    )
                }
                val file = uniqueFile(root, base, "html")
                    ?: return@withContext HtmlSaveResult(false, null, "ایجاد فایل HTML ناموفق", ApplicantOutcome.NO_HTML)
                writeAll(file, content)
                HtmlSaveResult(
                    ok = true,
                    fileName = file.name,
                    message = "ذخیره شد: ${file.name}",
                    outcomeHint = if (isErrorPage || html.isNullOrBlank()) ApplicantOutcome.PARTIAL else ApplicantOutcome.SUCCESS,
                )
            } catch (e: Exception) {
                HtmlSaveResult(false, null, e.message ?: e.javaClass.simpleName, ApplicantOutcome.NO_HTML)
            }
        }
    }

    suspend fun saveErrorReportHtml(
        profileId: String,
        profileName: String,
        stage: String,
        error: String,
    ): HtmlSaveResult {
        val body = errorHtmlStub(profileName, profileId, "مرحله شکست: $stage\n$error")
        return saveHtml(profileId, profileName, body, suffix = "_خطا", isErrorPage = true)
    }

    private fun errorHtmlStub(name: String, id: String, msg: String): String =
        """<!DOCTYPE html><html lang="fa" dir="rtl"><head><meta charset="utf-8"/>
<title>گزارش خطا — $name</title></head><body>
<h1>گزارش خطای Action (HTML واقعی سایت نیست)</h1>
<p>متقاضی: $name</p><p>شناسه: $id</p>
<pre>${msg.replace("<", "&lt;")}</pre>
</body></html>""".trimIndent()

    private fun buildHtmlBaseName(name: String, id: String, suffix: String, isError: Boolean): String {
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        val joined = if (parts.isEmpty()) id.take(8) else parts.joinToString("*")
        val base = sanitizeFileBase(joined + suffix + if (isError) "_ERR" else "")
        return if (base.isBlank()) "applicant_${id.take(8)}" else base
    }

    private fun readAll(file: DocumentFile): String {
        val uri = file.uri
        return try {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    private fun writeAll(file: DocumentFile, text: String) {
        context.contentResolver.openOutputStream(file.uri, "wt")?.use { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
            out.flush()
        } ?: error("openOutputStream null")
    }

    companion object {
        private const val PREFS = "output_storage"
        private const val KEY_URI = "tree_uri"
        private const val KEY_NAME = "tree_name"
        const val LOG_FOLDER = "لاگ"

        /** Keep letters/digits/Persian and * _ - ; strip path separators. */
        fun sanitizeFileBase(raw: String): String {
            val cleaned = raw
                .replace(Regex("[/\\\\:\\?\\\"<>|]"), "_")
                .replace(Regex("\\s+"), "_")
                .trim('.', ' ', '_')
            return cleaned.take(80).ifBlank { "file" }
        }
    }
}
