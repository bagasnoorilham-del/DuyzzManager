package com.duyzz.manager.utils

import android.content.Context
import android.content.Intent
import android.widget.Toast
import java.io.File
import java.util.Locale

object TermuxHelper {

    fun isRunnableScript(file: File): Boolean {
        val ext: String = file.extension.lowercase(Locale.ROOT)
        return ext == "js" || ext == "py" || ext == "sh"
    }

    fun runInTermux(context: Context, file: File) {
        val ext: String = file.extension.lowercase(Locale.ROOT)
        val executable: String = when (ext) {
            "js" -> "/data/data/com.termux/files/usr/bin/node"
            "py" -> "/data/data/com.termux/files/usr/bin/python3"
            else -> "/data/data/com.termux/files/usr/bin/bash"
        }
        try {
            val intent = Intent("com.termux.RUN_COMMAND").apply {
                setClassName("com.termux", "com.termux.app.RunCommandService")
                putExtra("com.termux.RUN_COMMAND_PATH", executable)
                putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf(file.absolutePath))
                putExtra("com.termux.RUN_COMMAND_WORKDIR", file.parentFile?.absolutePath ?: "/sdcard")
                putExtra("com.termux.RUN_COMMAND_BACKGROUND", false)
            }
            context.startService(intent)
            Toast.makeText(context, "Menjalankan ${file.name} di Termux…", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(
                context,
                "Termux tidak ditemukan atau izin allow-external-apps belum aktif: ${e.localizedMessage}",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}
