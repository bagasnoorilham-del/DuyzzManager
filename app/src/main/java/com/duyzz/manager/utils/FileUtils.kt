package com.duyzz.manager.utils

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Environment
import android.os.StatFs
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.core.content.FileProvider
import com.duyzz.manager.R
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object FileUtils {

    private val ARCHIVE_EXTENSIONS = setOf("zip", "rar", "7z", "tar", "gz", "tgz", "xz")
    private val CODE_EXTENSIONS = setOf(
        "js", "ts", "lua", "luau", "py", "html", "htm", "css", "json", "xml",
        "kt", "kts", "java", "c", "cpp", "h", "hpp", "sh", "yaml", "yml",
        "toml", "env", "md", "txt", "ini", "conf", "log", "properties", "gradle"
    )
    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "svg", "heic")
    private val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "avi", "mov", "webm", "3gp", "flv")
    private val AUDIO_EXTENSIONS = setOf("mp3", "wav", "ogg", "flac", "aac", "m4a", "opus")

    private val dateFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat {
            return SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
        }
    }

    fun getDefaultStorageRoot(): File {
        return Environment.getExternalStorageDirectory()
    }

    fun formatSize(bytes: Long): String {
        if (bytes < 0) return "0 B"
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.2f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun formatDate(timestamp: Long): String {
        return dateFormatter.get()?.format(Date(timestamp)) ?: ""
    }

    fun isApkFile(file: File): Boolean = !file.isDirectory && file.extension.lowercase(Locale.ROOT) == "apk"

    fun isDatabaseFile(file: File): Boolean {
        if (file.isDirectory) return false
        val ext: String = file.extension.lowercase(Locale.ROOT)
        return ext == "db" || ext == "sqlite" || ext == "sqlite3"
    }

    fun isArchiveFile(file: File): Boolean {
        val lower = file.name.lowercase(Locale.ROOT)
        if (lower.endsWith(".tar.gz") || lower.endsWith(".tar.xz")) return true
        return file.extension.lowercase(Locale.ROOT) in ARCHIVE_EXTENSIONS
    }

    fun isCodeFile(file: File): Boolean {
        val lower = file.name.lowercase(Locale.ROOT)
        if (lower == ".env" || lower == "makefile" || lower == "dockerfile") return true
        return file.extension.lowercase(Locale.ROOT) in CODE_EXTENSIONS
    }

    fun isCodeFileName(fileName: String): Boolean {
        val lower = fileName.lowercase(Locale.ROOT)
        if (lower == ".env" || lower == "makefile" || lower == "dockerfile") return true
        val ext = lower.substringAfterLast('.', "")
        return ext in CODE_EXTENSIONS
    }

    @DrawableRes
    fun getIconRes(file: File): Int {
        if (file.isDirectory) return R.drawable.ic_folder
        val ext = file.extension.lowercase(Locale.ROOT)
        return when {
            isArchiveFile(file) -> R.drawable.ic_archive
            ext == "apk" -> R.drawable.ic_apk
            isCodeFile(file) -> R.drawable.ic_code
            ext in IMAGE_EXTENSIONS -> R.drawable.ic_image
            ext in VIDEO_EXTENSIONS -> R.drawable.ic_video
            ext in AUDIO_EXTENSIONS -> R.drawable.ic_audio
            ext == "pdf" -> R.drawable.ic_pdf
            isDatabaseFile(file) -> R.drawable.ic_database
            else -> R.drawable.ic_file
        }
    }

    @ColorRes
    fun getBadgeColorRes(file: File): Int {
        if (file.isDirectory) return R.color.folder_tint
        val ext = file.extension.lowercase(Locale.ROOT)
        return when {
            isArchiveFile(file) -> R.color.archive_tint
            ext == "apk" -> R.color.apk_tint
            isCodeFile(file) -> R.color.code_tint
            ext == "pdf" -> R.color.danger_red
            else -> R.color.text_secondary
        }
    }

    fun getMimeType(file: File): String {
        if (file.isDirectory) return "inode/directory"
        val ext = file.extension.lowercase(Locale.ROOT)
        if (ext == "apk") return "application/vnd.android.package-archive"
        if (ext == "json") return "application/json"
        if (ext == "pdf") return "application/pdf"
        if (ext in CODE_EXTENSIONS) return "text/plain"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
    }

    fun getPermissionsRwx(file: File): String {
        val r = if (file.canRead()) "r" else "-"
        val w = if (file.canWrite()) "w" else "-"
        val x = if (file.canExecute()) "x" else "-"
        val d = if (file.isDirectory) "d" else "-"
        return "$d$r$w$x"
    }

    fun getStorageInfo(): StorageStats {
        val path = getDefaultStorageRoot()
        val stat = StatFs(path.absolutePath)
        val total = stat.totalBytes
        val free = stat.availableBytes
        val used = (total - free).coerceAtLeast(0L)
        return StorageStats(totalBytes = total, freeBytes = free, usedBytes = used)
    }

    fun copyTextToClipboard(context: Context, label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        PrefsManager(context).addClipboardHistory(text)
    }

    fun openFileWithExternalApp(context: Context, file: File) {
        try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val mimeType = getMimeType(file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Buka dengan"))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(
                context,
                "Tidak ada aplikasi yang dapat membuka file ini (${file.extension}).",
                Toast.LENGTH_SHORT
            ).show()
        } catch (e: Exception) {
            Toast.makeText(
                context,
                "Gagal membuka file: ${e.localizedMessage}",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun shareFiles(context: Context, files: List<File>) {
        val validFiles = files.filter { it.exists() && it.isFile }
        if (validFiles.isEmpty()) {
            Toast.makeText(context, "Pilih minimal satu file untuk dibagikan.", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val uris = ArrayList(validFiles.map { file ->
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            })
            val intent = if (uris.size == 1) {
                Intent(Intent.ACTION_SEND).apply {
                    type = getMimeType(validFiles.first())
                    putExtra(Intent.EXTRA_STREAM, uris.first())
                }
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = "*/*"
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                }
            }
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(intent, "Bagikan file"))
        } catch (e: Exception) {
            Toast.makeText(context, "Gagal membagikan file: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
        }
    }

    fun getTemplateContent(extension: String): String {
        return when (extension.lowercase(Locale.ROOT).removePrefix(".")) {
            "js" -> "// Duyzz Manager JS Template\nconsole.log('Hello from Duyzz Manager');\n"
            "lua" -> "-- Duyzz Manager Lua Template\nprint('Hello from Duyzz Manager')\n"
            "html" -> "<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n  <meta charset=\"UTF-8\" />\n  <title>Document</title>\n</head>\n<body>\n  <h1>Hello World</h1>\n</body>\n</html>\n"
            "json" -> "{\n  \"name\": \"duyzz-project\",\n  \"version\": \"1.0.0\"\n}\n"
            "py" -> "#!/usr/bin/env python3\nprint(\"Hello from Duyzz Manager\")\n"
            else -> ""
        }
    }

    fun isValidFileName(name: String): Boolean {
        if (name.isBlank() || name == "." || name == "..") return false
        val invalidChars = charArrayOf('/', 92.toChar(), 0.toChar(), '*', '?', '"', '<', '>', '|', ':')
        return name.none { it in invalidChars }
    }

    data class StorageStats(
        val totalBytes: Long,
        val freeBytes: Long,
        val usedBytes: Long
    )
}
