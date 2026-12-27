package com.appointmentbot.schedule

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * SAF output:
 *  selectedFolder/
 *    {ApplicantName}/
 *      01_initial.html          ← real WebView DOM
 *      02_form_completed.html
 *      03_before_submit.html
 *      04_after_submit.html
 *      05_final_result.html
 *      06_error_page.html       ← only if real error page DOM exists
 *    لاگ/
 *      {ApplicantName}.txt      ← execution log (not HTML)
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

    private fun applicantDir(root: DocumentFile, profileName: String, profileId: String): DocumentFile? {
        val dirName = sanitizeFileBase(profileName.ifBlank { profileId }).ifBlank { "applicant_${profileId.take(8)}" }
        root.findFile(dirName)?.let { if (it.isDirectory) return it }
        return root.createDirectory(dirName)
    }

    private fun logFile(dir: DocumentFile, profileId: String, profileName: String): DocumentFile? {
        val fileName = sanitizeFileBase(profileName.ifBlank { profileId }) + ".txt"
        dir.findFile(fileName)?.let { return it }
        return dir.createFile("text/plain", fileName)
    }

    /**
     * Save a real DOM snapshot into the applicant folder under a fixed stage name.
     * [stageFile] e.g. "01_initial.html" — must end with .html
     * Returns failure if [rawHtml] is blank (never invents site HTML).
     */
    suspend fun savePageSnapshot(
        profileId: String,
        profileName: String,
        stageFile: String,
        rawHtml: String?,
    ): HtmlSaveResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                if (rawHtml.isNullOrBlank()) {
                    return@withContext HtmlSaveResult(
                        ok = false,
                        fileName = null,
                        pathHint = null,
                        message = "DOM خالی بود — HTML واقعی قابل دریافت نبود ($stageFile)",
                        outcomeHint = ApplicantOutcome.NO_HTML,
                    )
                }
                val root = root() ?: return@withContext HtmlSaveResult(
                    false, null, null, "پوشه ذخیره‌سازی انتخاب نشده یا دسترسی ندارد", ApplicantOutcome.NO_HTML,
                )
                val dir = applicantDir(root, profileName, profileId)
                    ?: return@withContext HtmlSaveResult(false, null, null, "ایجاد پوشه متقاضی ناموفق", ApplicantOutcome.NO_HTML)

                val safeName = stageFile.trim().ifBlank { "snapshot.html" }
                    .let { if (it.endsWith(".html", ignoreCase = true)) it else "$it.html" }

                // Unique if already exists (re-runs)
                var name = safeName
                var n = 1
                while (dir.findFile(name) != null) {
                    n++
                    val base = safeName.removeSuffix(".html").removeSuffix(".HTML")
                    name = "${base}_$n.html"
                    if (n > 200) break
                }

                val file = dir.createFile("text/html", name)
                    ?: return@withContext HtmlSaveResult(false, null, null, "ایجاد فایل HTML ناموفق", ApplicantOutcome.NO_HTML)

                val cleaned = maskSensitiveInHtml(rawHtml)
                writeAll(file, cleaned)
                HtmlSaveResult(
                    ok = true,
                    fileName = file.name,
                    pathHint = "${dir.name}/${file.name}",
                    message = "DOM ذخیره شد: ${dir.name}/${file.name} (${cleaned.length} کاراکتر)",
                    outcomeHint = ApplicantOutcome.SUCCESS,
                )
            } catch (e: Exception) {
                HtmlSaveResult(false, null, null, e.message ?: e.javaClass.simpleName, ApplicantOutcome.NO_HTML)
            }
        }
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
                val file = logFile(dir, profileId, profileName)
                    ?: return@withContext Result.failure(IllegalStateException("ایجاد فایل لاگ ناموفق"))
                val existing = readAll(file)
                val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
                val entry = if (line.startsWith("[")) line else "[$stamp] $line"
                val next = if (existing.isBlank()) entry else existing.trimEnd() + "\n" + entry
                writeAll(file, next)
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
    ): Result<Unit> {
        val date = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val header = buildString {
            appendLine("=== لاگ متقاضی (TXT — نه HTML سایت) ===")
            appendLine("نام: $profileName")
            appendLine("شناسه: $profileId")
            appendLine("تاریخ: $date")
            appendLine("نوع اجرا: ${if (mode == RunMode.IMMEDIATE) "فوری" else "زمان‌بندی‌شده"}")
            if (!scheduledLabel.isNullOrBlank()) appendLine("زمان‌بندی: $scheduledLabel")
            appendLine("پوشه HTML: ${sanitizeFileBase(profileName.ifBlank { profileId })}")
            appendLine("--- مراحل ---")
        }
        return appendLogLine(profileId, profileName, header.trimEnd())
    }

    data class HtmlSaveResult(
        val ok: Boolean,
        val fileName: String?,
        val pathHint: String?,
        val message: String,
        val outcomeHint: ApplicantOutcome,
    )

    private fun readAll(file: DocumentFile): String {
        return try {
            context.contentResolver.openInputStream(file.uri)?.bufferedReader()?.use { it.readText() } ?: ""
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

        /** Stage filenames (real DOM only). */
        const val STAGE_INITIAL = "01_initial.html"
        const val STAGE_FORM_COMPLETED = "02_form_completed.html"
        const val STAGE_BEFORE_SUBMIT = "03_before_submit.html"
        const val STAGE_AFTER_SUBMIT = "04_after_submit.html"
        const val STAGE_FINAL = "05_final_result.html"
        const val STAGE_ERROR = "06_error_page.html"

        fun sanitizeFileBase(raw: String): String {
            val cleaned = raw
                .replace(Regex("[/\\\\:\\*\\?\\\"<>|]"), "_")
                .replace(Regex("\\s+"), "_")
                .trim('.', ' ', '_')
            return cleaned.take(80).ifBlank { "file" }
        }

        /**
         * Strip / mask secrets from DOM before disk write.
         * Does not invent content; only redacts sensitive field values.
         */
        fun maskSensitiveInHtml(html: String): String {
            var h = html
            // password inputs
            h = h.replace(
                Regex("(?i)(<input[^>]*type\\s*=\\s*[\"']password[\"'][^>]*value\\s*=\\s*[\"'])[^\"']*([\"'])"),
                "$1***$2",
            )
            // g-recaptcha-response / turnstile response bodies
            h = h.replace(
                Regex("(?is)(<textarea[^>]*(?:g-recaptcha-response|cf-turnstile-response)[^>]*>)(.*?)(</textarea>)"),
                "$1[REDACTED]$3",
            )
            h = h.replace(
                Regex("(?i)(<input[^>]*(?:g-recaptcha-response|cf-turnstile-response)[^>]*value\\s*=\\s*[\"'])[^\"']*([\"'])"),
                "$1[REDACTED]$2",
            )
            // Authorization-looking meta/tokens in value attributes (long base64-ish)
            h = h.replace(
                Regex("(?i)(name\\s*=\\s*[\"'](?:csrf|_token|authenticity_token)[\"'][^>]*value\\s*=\\s*[\"'])[^\"']{8,}([\"'])"),
                "$1[REDACTED]$2",
            )
            return h
        }
    }
}
