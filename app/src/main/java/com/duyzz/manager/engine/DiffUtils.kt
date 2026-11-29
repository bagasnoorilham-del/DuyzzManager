package com.duyzz.manager.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object DiffUtils {

    suspend fun compareFiles(fileA: File, fileB: File): String = withContext(Dispatchers.IO) {
        val linesA: List<String> = fileA.readLines(Charsets.UTF_8)
        val linesB: List<String> = fileB.readLines(Charsets.UTF_8)
        val maxLen: Int = maxOf(linesA.size, linesB.size)
        var added = 0
        var removed = 0
        val sb = StringBuilder()
        sb.appendLine("--- ${fileA.name} (${linesA.size} baris)")
        sb.appendLine("+++ ${fileB.name} (${linesB.size} baris)")
        sb.appendLine()

        for (i in 0 until maxLen) {
            val a: String? = linesA.getOrNull(i)
            val b: String? = linesB.getOrNull(i)
            when {
                a == b -> sb.appendLine("  ${i + 1}: ${a ?: ""}")
                a != null && b == null -> {
                    removed++
                    sb.appendLine("- ${i + 1}: $a")
                }
                a == null && b != null -> {
                    added++
                    sb.appendLine("+ ${i + 1}: $b")
                }
                else -> {
                    removed++
                    added++
                    sb.appendLine("- ${i + 1}: $a")
                    sb.appendLine("+ ${i + 1}: $b")
                }
            }
        }
        sb.appendLine()
        sb.append("Ringkasan: +$added baris ditambah/diubah, -$removed baris dihapus/berbeda.")
        sb.toString()
    }
}
