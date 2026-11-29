package com.duyzz.manager.engine

import com.duyzz.manager.utils.FileUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import kotlin.coroutines.coroutineContext

enum class ConflictAction {
    OVERWRITE,
    SKIP,
    KEEP_BOTH,
    AUTO_RENAME
}

data class ConflictDecision(
    val action: ConflictAction,
    val applyToAll: Boolean
)

data class OperationProgress(
    val operationName: String,
    val currentFile: String,
    val percent: Int
)

sealed class OperationResult {
    data class Success(val message: String) : OperationResult()
    data class Error(val message: String) : OperationResult()
    object Cancelled : OperationResult()
}

object FileOperations {

    private const val BUFFER_SIZE = 64 * 1024

    suspend fun createFolder(parentDir: File, folderName: String): OperationResult = withContext(Dispatchers.IO) {
        if (!FileUtils.isValidFileName(folderName)) {
            return@withContext OperationResult.Error("Nama folder tidak valid.")
        }
        val target = File(parentDir, folderName)
        if (target.exists()) {
            return@withContext OperationResult.Error("Folder atau file dengan nama tersebut sudah ada.")
        }
        return@withContext try {
            if (target.mkdirs()) {
                OperationResult.Success("Folder '$folderName' berhasil dibuat.")
            } else {
                OperationResult.Error("Gagal membuat folder. Periksa izin penyimpanan.")
            }
        } catch (e: SecurityException) {
            OperationResult.Error("Izin ditolak: ${e.localizedMessage}")
        } catch (e: Exception) {
            OperationResult.Error("Gagal membuat folder: ${e.localizedMessage}")
        }
    }

    suspend fun createFile(parentDir: File, fileName: String, initialContent: String = ""): OperationResult =
        withContext(Dispatchers.IO) {
            if (!FileUtils.isValidFileName(fileName)) {
                return@withContext OperationResult.Error("Nama file tidak valid.")
            }
            val target = File(parentDir, fileName)
            if (target.exists()) {
                return@withContext OperationResult.Error("File dengan nama '$fileName' sudah ada.")
            }
            return@withContext try {
                if (target.createNewFile()) {
                    if (initialContent.isNotEmpty()) {
                        target.writeText(initialContent, Charsets.UTF_8)
                    }
                    OperationResult.Success("File '$fileName' berhasil dibuat.")
                } else {
                    OperationResult.Error("Gagal membuat file '$fileName'.")
                }
            } catch (e: SecurityException) {
                OperationResult.Error("Izin ditolak: ${e.localizedMessage}")
            } catch (e: IOException) {
                OperationResult.Error("Kesalahan I/O: ${e.localizedMessage}")
            }
        }

    suspend fun rename(source: File, newName: String): OperationResult = withContext(Dispatchers.IO) {
        if (!source.exists()) {
            return@withContext OperationResult.Error("File sumber tidak ditemukan.")
        }
        if (!FileUtils.isValidFileName(newName)) {
            return@withContext OperationResult.Error("Nama baru tidak valid.")
        }
        val parent = source.parentFile ?: return@withContext OperationResult.Error("Direktori induk tidak valid.")
        val target = File(parent, newName)
        if (target.exists()) {
            return@withContext OperationResult.Error("Nama '$newName' sudah digunakan.")
        }
        return@withContext try {
            if (source.renameTo(target)) {
                OperationResult.Success("Berhasil mengubah nama menjadi '$newName'.")
            } else {
                OperationResult.Error("Gagal mengubah nama. File mungkin sedang digunakan atau izin ditolak.")
            }
        } catch (e: SecurityException) {
            OperationResult.Error("Izin ditolak: ${e.localizedMessage}")
        } catch (e: Exception) {
            OperationResult.Error("Gagal mengubah nama: ${e.localizedMessage}")
        }
    }

    suspend fun calculateFolderSize(file: File): Long = withContext(Dispatchers.IO) {
        coroutineContext.ensureActive()
        if (!file.exists()) return@withContext 0L
        if (file.isFile) return@withContext file.length()
        var total = 0L
        val stack = ArrayDeque<File>()
        stack.add(file)
        while (stack.isNotEmpty()) {
            coroutineContext.ensureActive()
            val current = stack.removeLast()
            val children = current.listFiles() ?: continue
            for (child in children) {
                if (child.isDirectory) {
                    stack.add(child)
                } else {
                    total += child.length()
                }
            }
        }
        total
    }

    suspend fun deleteFiles(
        files: List<File>,
        onProgress: (OperationProgress) -> Unit
    ): OperationResult = withContext(Dispatchers.IO) {
        try {
            val allNodes = mutableListOf<File>()
            for (root in files) {
                coroutineContext.ensureActive()
                collectNodesBottomUp(root, allNodes)
            }
            val total = allNodes.size.coerceAtLeast(1)
            allNodes.forEachIndexed { index, node ->
                coroutineContext.ensureActive()
                onProgress(
                    OperationProgress(
                        operationName = "Menghapus",
                        currentFile = node.name,
                        percent = (((index + 1) * 100) / total).coerceIn(0, 100)
                    )
                )
                if (node.exists() && !node.delete()) {
                    throw IOException("Tidak dapat menghapus ${node.name}. File mungkin sedang digunakan.")
                }
            }
            OperationResult.Success("${files.size} item berhasil dihapus.")
        } catch (e: CancellationException) {
            OperationResult.Cancelled
        } catch (e: SecurityException) {
            OperationResult.Error("Izin ditolak saat menghapus: ${e.localizedMessage}")
        } catch (e: IOException) {
            OperationResult.Error("Gagal menghapus: ${e.localizedMessage}")
        } catch (e: Exception) {
            OperationResult.Error("Terjadi kesalahan saat menghapus: ${e.localizedMessage}")
        }
    }

    suspend fun copyOrMoveFiles(
        sources: List<File>,
        destinationDir: File,
        isMove: Boolean,
        onConflict: suspend (source: File, target: File) -> ConflictDecision,
        onProgress: (OperationProgress) -> Unit
    ): OperationResult = withContext(Dispatchers.IO) {
        if (!destinationDir.exists() || !destinationDir.isDirectory) {
            return@withContext OperationResult.Error("Folder tujuan tidak valid.")
        }
        val opLabel = if (isMove) "Memindahkan" else "Menyalin"
        try {
            val totalBytes = sources.sumOf { calculateFolderSize(it) }.coerceAtLeast(1L)
            var processedBytes = 0L
            var stickyDecision: ConflictAction? = null

            for (source in sources) {
                coroutineContext.ensureActive()
                if (!source.exists()) {
                    throw IOException("File tidak ditemukan: ${source.name}")
                }
                if (source.isDirectory && destinationDir.canonicalPath.startsWith(source.canonicalPath + File.separator)) {
                    throw IOException("Tidak dapat menyalin folder '${source.name}' ke dalam dirinya sendiri.")
                }

                var target = File(destinationDir, source.name)
                if (target.exists()) {
                    val action = stickyDecision ?: run {
                        val decision = onConflict(source, target)
                        if (decision.applyToAll) {
                            stickyDecision = decision.action
                        }
                        decision.action
                    }
                    when (action) {
                        ConflictAction.SKIP -> {
                            processedBytes += calculateFolderSize(source)
                            continue
                        }
                        ConflictAction.KEEP_BOTH, ConflictAction.AUTO_RENAME -> {
                            target = generateUniqueFile(destinationDir, source.name)
                        }
                        ConflictAction.OVERWRITE -> {
                            if (target.canonicalPath == source.canonicalPath) {
                                processedBytes += calculateFolderSize(source)
                                continue
                            }
                        }
                    }
                }

                if (isMove && !target.exists() && source.renameTo(target)) {
                    processedBytes += calculateFolderSize(target)
                    val pct = ((processedBytes * 100) / totalBytes).toInt().coerceIn(0, 100)
                    onProgress(OperationProgress(opLabel, source.name, pct))
                    continue
                }

                processedBytes = copyRecursive(
                    source = source,
                    target = target,
                    opLabel = opLabel,
                    totalBytes = totalBytes,
                    startProcessed = processedBytes,
                    onProgress = onProgress
                )

                if (isMove) {
                    val nodes = mutableListOf<File>()
                    collectNodesBottomUp(source, nodes)
                    for (node in nodes) {
                        coroutineContext.ensureActive()
                        node.delete()
                    }
                }
            }
            OperationResult.Success(
                if (isMove) "${sources.size} item berhasil dipindahkan."
                else "${sources.size} item berhasil disalin."
            )
        } catch (e: CancellationException) {
            OperationResult.Cancelled
        } catch (e: SecurityException) {
            OperationResult.Error("Izin ditolak: ${e.localizedMessage}")
        } catch (e: IOException) {
            val msg = e.localizedMessage ?: "Kesalahan I/O"
            if (msg.contains("ENOSPC", ignoreCase = true) || msg.contains("No space", ignoreCase = true)) {
                OperationResult.Error("Penyimpanan penuh. Tidak cukup ruang kosong.")
            } else {
                OperationResult.Error(msg)
            }
        } catch (e: Exception) {
            OperationResult.Error("Operasi gagal: ${e.localizedMessage}")
        }
    }

    private suspend fun copyRecursive(
        source: File,
        target: File,
        opLabel: String,
        totalBytes: Long,
        startProcessed: Long,
        onProgress: (OperationProgress) -> Unit
    ): Long {
        coroutineContext.ensureActive()
        var processed = startProcessed
        if (source.isDirectory) {
            if (!target.exists() && !target.mkdirs()) {
                throw IOException("Gagal membuat direktori tujuan: ${target.name}")
            }
            val children = source.listFiles() ?: emptyArray()
            for (child in children) {
                processed = copyRecursive(
                    source = child,
                    target = File(target, child.name),
                    opLabel = opLabel,
                    totalBytes = totalBytes,
                    startProcessed = processed,
                    onProgress = onProgress
                )
            }
        } else {
            target.parentFile?.mkdirs()
            val buffer = ByteArray(BUFFER_SIZE)
            FileInputStream(source).use { input ->
                FileOutputStream(target).use { output ->
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        processed += read
                        val pct = ((processed * 100) / totalBytes).toInt().coerceIn(0, 100)
                        onProgress(OperationProgress(opLabel, source.name, pct))
                    }
                    output.flush()
                }
            }
        }
        return processed
    }

    private suspend fun collectNodesBottomUp(root: File, out: MutableList<File>) {
        coroutineContext.ensureActive()
        if (!root.exists()) return
        if (root.isDirectory) {
            val children = root.listFiles() ?: emptyArray()
            for (child in children) {
                collectNodesBottomUp(child, out)
            }
        }
        out.add(root)
    }

    fun generateUniqueFile(parent: File, originalName: String): File {
        val dotIndex = originalName.lastIndexOf('.')
        val baseName = if (dotIndex > 0) originalName.substring(0, dotIndex) else originalName
        val ext = if (dotIndex > 0) originalName.substring(dotIndex) else ""
        var counter = 1
        var candidate = File(parent, "$baseName ($counter)$ext")
        while (candidate.exists()) {
            counter++
            candidate = File(parent, "$baseName ($counter)$ext")
        }
        return candidate
    }
}
