package com.duyzz.manager.engine

import com.duyzz.manager.model.ArchiveEntryItem
import com.github.junrar.Archive
import com.github.junrar.exception.UnsupportedRarV5Exception
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.exception.ZipException
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionLevel
import net.lingala.zip4j.model.enums.CompressionMethod
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale
import kotlin.coroutines.coroutineContext

enum class ZipCompressionMode {
    STORE,
    NORMAL,
    MAXIMUM
}

data class ArchiveProgress(
    val archiveName: String,
    val currentEntry: String,
    val percent: Int
)

sealed class ArchiveResult {
    data class Success(val message: String) : ArchiveResult()
    data class PasswordRequired(val message: String) : ArchiveResult()
    data class Error(val message: String) : ArchiveResult()
    object Cancelled : ArchiveResult()
}

private interface ByteReadCallback {
    fun onBytesRead(delta: Int)
}

private class ByteCountingInputStream(
    private val delegate: InputStream,
    private val callback: ByteReadCallback
) : InputStream() {
    override fun read(): Int {
        val b = delegate.read()
        if (b != -1) {
            callback.onBytesRead(1)
        }
        return b
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val count = delegate.read(b, off, len)
        if (count > 0) {
            callback.onBytesRead(count)
        }
        return count
    }

    override fun close() {
        delegate.close()
    }
}

object ArchiveManager {

    private const val BUFFER_SIZE = 64 * 1024

    fun isZipEncrypted(archiveFile: File): Boolean {
        return try {
            if (!archiveFile.name.lowercase(Locale.ROOT).endsWith(".zip")) return false
            ZipFile(archiveFile).isEncrypted
        } catch (_: Exception) {
            false
        }
    }

    suspend fun createZipArchive(
        sources: List<File>,
        outputZip: File,
        compressionMode: ZipCompressionMode,
        password: String?,
        onProgress: (ArchiveProgress) -> Unit
    ): ArchiveResult = withContext(Dispatchers.IO) {
        try {
            if (outputZip.exists()) outputZip.delete()
            val zipFile = if (!password.isNullOrEmpty()) {
                ZipFile(outputZip, password.toCharArray())
            } else {
                ZipFile(outputZip)
            }

            val params = ZipParameters().apply {
                when (compressionMode) {
                    ZipCompressionMode.STORE -> {
                        compressionMethod = CompressionMethod.STORE
                        compressionLevel = CompressionLevel.NO_COMPRESSION
                    }
                    ZipCompressionMode.NORMAL -> {
                        compressionMethod = CompressionMethod.DEFLATE
                        compressionLevel = CompressionLevel.NORMAL
                    }
                    ZipCompressionMode.MAXIMUM -> {
                        compressionMethod = CompressionMethod.DEFLATE
                        compressionLevel = CompressionLevel.ULTRA
                    }
                }
                if (!password.isNullOrEmpty()) {
                    isEncryptFiles = true
                    encryptionMethod = EncryptionMethod.AES
                    aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
                }
            }

            val flatEntries = mutableListOf<Pair<File, String>>()
            var totalBytes = 0L
            for (src in sources) {
                coroutineContext.ensureActive()
                collectZipEntries(src, src.name, flatEntries)
            }
            for ((f, _) in flatEntries) {
                if (f.isFile) totalBytes += f.length()
            }
            val safeTotal = totalBytes.coerceAtLeast(1L)
            var processedBytes = 0L

            for ((file, entryPath) in flatEntries) {
                coroutineContext.ensureActive()
                val entryParams = ZipParameters(params).apply {
                    fileNameInZip = if (file.isDirectory && !entryPath.endsWith("/")) "$entryPath/" else entryPath
                }
                if (file.isDirectory) {
                    zipFile.addFolder(file, entryParams)
                } else {
                    FileInputStream(file).use { fis ->
                        val callback = object : ByteReadCallback {
                            override fun onBytesRead(delta: Int) {
                                processedBytes += delta.toLong()
                                val pct = ((processedBytes * 100L) / safeTotal).toInt().coerceIn(0, 100)
                                onProgress(ArchiveProgress(outputZip.name, entryPath, pct))
                            }
                        }
                        val tracked: InputStream = ByteCountingInputStream(fis, callback)
                        zipFile.addStream(tracked, entryParams)
                    }
                }
            }

            onProgress(ArchiveProgress(outputZip.name, outputZip.name, 100))
            ArchiveResult.Success("Arsip '${outputZip.name}' berhasil dibuat.")
        } catch (e: CancellationException) {
            if (outputZip.exists()) outputZip.delete()
            ArchiveResult.Cancelled
        } catch (e: Exception) {
            if (outputZip.exists()) outputZip.delete()
            ArchiveResult.Error("Gagal membuat arsip ZIP: ${e.localizedMessage}")
        }
    }

    suspend fun extractArchive(
        archiveFile: File,
        destinationDir: File,
        password: String? = null,
        onProgress: (ArchiveProgress) -> Unit
    ): ArchiveResult = withContext(Dispatchers.IO) {
        if (!archiveFile.exists()) {
            return@withContext ArchiveResult.Error("File arsip tidak ditemukan.")
        }
        if (!destinationDir.exists() && !destinationDir.mkdirs()) {
            return@withContext ArchiveResult.Error("Gagal membuat folder tujuan ekstraksi.")
        }
        val lower = archiveFile.name.lowercase(Locale.ROOT)
        return@withContext try {
            when {
                lower.endsWith(".zip") -> extractZip(archiveFile, destinationDir, password, onProgress)
                lower.endsWith(".7z") -> extractSevenZ(archiveFile, destinationDir, onProgress)
                lower.endsWith(".tar.gz") || lower.endsWith(".tgz") ->
                    extractTarStream(archiveFile, destinationDir, TarCompression.GZIP, onProgress)
                lower.endsWith(".tar.xz") ->
                    extractTarStream(archiveFile, destinationDir, TarCompression.XZ, onProgress)
                lower.endsWith(".tar") ->
                    extractTarStream(archiveFile, destinationDir, TarCompression.NONE, onProgress)
                lower.endsWith(".rar") -> extractRar(archiveFile, destinationDir, onProgress)
                else -> ArchiveResult.Error("Format arsip tidak didukung: ${archiveFile.extension}")
            }
        } catch (e: CancellationException) {
            ArchiveResult.Cancelled
        } catch (e: UnsupportedRarV5Exception) {
            ArchiveResult.Error("Arsip RAR5 belum didukung oleh library pure-Java junrar. Gunakan format RAR4, ZIP, 7Z, atau TAR.")
        } catch (e: ZipException) {
            if (e.type == ZipException.Type.WRONG_PASSWORD) {
                ArchiveResult.PasswordRequired("Password salah. Silakan coba lagi.")
            } else {
                ArchiveResult.Error("Arsip ZIP rusak atau tidak dapat diekstrak: ${e.localizedMessage}")
            }
        } catch (e: SecurityException) {
            ArchiveResult.Error("Keamanan: ${e.localizedMessage}")
        } catch (e: Exception) {
            ArchiveResult.Error("Gagal mengekstrak arsip: ${e.localizedMessage}")
        }
    }

    suspend fun listEntries(archiveFile: File, password: String? = null): List<ArchiveEntryItem> =
        withContext(Dispatchers.IO) {
            val lower = archiveFile.name.lowercase(Locale.ROOT)
            val entries = mutableListOf<ArchiveEntryItem>()
            when {
                lower.endsWith(".zip") -> {
                    val zip = if (!password.isNullOrEmpty()) {
                        ZipFile(archiveFile, password.toCharArray())
                    } else {
                        ZipFile(archiveFile)
                    }
                    for (header in zip.fileHeaders) {
                        coroutineContext.ensureActive()
                        val clean = header.fileName.trimEnd('/')
                        if (clean.isNotEmpty()) {
                            entries.add(
                                ArchiveEntryItem(
                                    fullPath = clean,
                                    displayName = clean.substringAfterLast('/'),
                                    isDirectory = header.isDirectory,
                                    size = header.uncompressedSize
                                )
                            )
                        }
                    }
                }
                lower.endsWith(".7z") -> {
                    SevenZFile.Builder().setFile(archiveFile).get().use { sevenZ ->
                        for (entry in sevenZ.entries) {
                            coroutineContext.ensureActive()
                            val clean = entry.name.trimEnd('/')
                            if (clean.isNotEmpty()) {
                                entries.add(
                                    ArchiveEntryItem(
                                        fullPath = clean,
                                        displayName = clean.substringAfterLast('/'),
                                        isDirectory = entry.isDirectory,
                                        size = entry.size
                                    )
                                )
                            }
                        }
                    }
                }
                lower.endsWith(".tar") || lower.endsWith(".tar.gz") || lower.endsWith(".tgz") || lower.endsWith(".tar.xz") -> {
                    val comp = when {
                        lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> TarCompression.GZIP
                        lower.endsWith(".tar.xz") -> TarCompression.XZ
                        else -> TarCompression.NONE
                    }
                    openTarStream(archiveFile, comp).use { tar ->
                        var entry = tar.nextEntry
                        while (entry != null) {
                            coroutineContext.ensureActive()
                            val clean = entry.name.trimEnd('/')
                            if (clean.isNotEmpty()) {
                                entries.add(
                                    ArchiveEntryItem(
                                        fullPath = clean,
                                        displayName = clean.substringAfterLast('/'),
                                        isDirectory = entry.isDirectory,
                                        size = entry.size
                                    )
                                )
                            }
                            entry = tar.nextEntry
                        }
                    }
                }
                lower.endsWith(".rar") -> {
                    Archive(archiveFile).use { rar ->
                        for (header in rar.fileHeaders) {
                            coroutineContext.ensureActive()
                            val clean = header.fileName.replace(92.toChar(), '/').trimEnd('/')
                            if (clean.isNotEmpty()) {
                                entries.add(
                                    ArchiveEntryItem(
                                        fullPath = clean,
                                        displayName = clean.substringAfterLast('/'),
                                        isDirectory = header.isDirectory,
                                        size = header.fullUnpackSize
                                    )
                                )
                            }
                        }
                    }
                }
            }
            entries
        }

    suspend fun extractSingleEntry(
        archiveFile: File,
        entryFullPath: String,
        destinationFile: File,
        password: String? = null
    ): ArchiveResult = withContext(Dispatchers.IO) {
        val lower = archiveFile.name.lowercase(Locale.ROOT)
        try {
            destinationFile.parentFile?.mkdirs()
            when {
                lower.endsWith(".zip") -> {
                    val zip = if (!password.isNullOrEmpty()) {
                        ZipFile(archiveFile, password.toCharArray())
                    } else {
                        ZipFile(archiveFile)
                    }
                    val header = zip.fileHeaders.firstOrNull { it.fileName.trimEnd('/') == entryFullPath }
                        ?: return@withContext ArchiveResult.Error("Entry tidak ditemukan di dalam ZIP.")
                    zip.getInputStream(header).use { input ->
                        writeStreamToFile(input, destinationFile)
                    }
                }
                lower.endsWith(".7z") -> {
                    SevenZFile.Builder().setFile(archiveFile).get().use { sevenZ ->
                        var entry = sevenZ.nextEntry
                        var found = false
                        while (entry != null) {
                            coroutineContext.ensureActive()
                            if (entry.name.trimEnd('/') == entryFullPath && !entry.isDirectory) {
                                FileOutputStream(destinationFile).use { out ->
                                    val buf = ByteArray(BUFFER_SIZE)
                                    while (true) {
                                        val r = sevenZ.read(buf)
                                        if (r <= 0) break
                                        out.write(buf, 0, r)
                                    }
                                }
                                found = true
                                break
                            }
                            entry = sevenZ.nextEntry
                        }
                        if (!found) return@withContext ArchiveResult.Error("Entry tidak ditemukan di dalam 7Z.")
                    }
                }
                lower.endsWith(".tar") || lower.endsWith(".tar.gz") || lower.endsWith(".tgz") || lower.endsWith(".tar.xz") -> {
                    val comp = when {
                        lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> TarCompression.GZIP
                        lower.endsWith(".tar.xz") -> TarCompression.XZ
                        else -> TarCompression.NONE
                    }
                    openTarStream(archiveFile, comp).use { tar ->
                        var entry = tar.nextEntry
                        var found = false
                        while (entry != null) {
                            coroutineContext.ensureActive()
                            if (entry.name.trimEnd('/') == entryFullPath && !entry.isDirectory) {
                                writeStreamToFile(tar, destinationFile)
                                found = true
                                break
                            }
                            entry = tar.nextEntry
                        }
                        if (!found) return@withContext ArchiveResult.Error("Entry tidak ditemukan di dalam TAR.")
                    }
                }
                lower.endsWith(".rar") -> {
                    Archive(archiveFile).use { rar ->
                        val header = rar.fileHeaders.firstOrNull {
                            it.fileName.replace(92.toChar(), '/').trimEnd('/') == entryFullPath && !it.isDirectory
                        } ?: return@withContext ArchiveResult.Error("Entry tidak ditemukan di dalam RAR.")
                        FileOutputStream(destinationFile).use { out ->
                            rar.extractFile(header, out)
                        }
                    }
                }
                else -> return@withContext ArchiveResult.Error("Format tidak didukung.")
            }
            ArchiveResult.Success("Berhasil mengekstrak '${destinationFile.name}'.")
        } catch (e: ZipException) {
            if (e.type == ZipException.Type.WRONG_PASSWORD) {
                ArchiveResult.PasswordRequired("Password salah.")
            } else {
                ArchiveResult.Error("Gagal mengekstrak entry: ${e.localizedMessage}")
            }
        } catch (e: UnsupportedRarV5Exception) {
            ArchiveResult.Error("Format RAR5 tidak didukung oleh junrar.")
        } catch (e: Exception) {
            ArchiveResult.Error("Gagal mengekstrak entry: ${e.localizedMessage}")
        }
    }

    private suspend fun extractZip(
        archiveFile: File,
        destDir: File,
        password: String?,
        onProgress: (ArchiveProgress) -> Unit
    ): ArchiveResult {
        val zipFile = if (!password.isNullOrEmpty()) {
            ZipFile(archiveFile, password.toCharArray())
        } else {
            ZipFile(archiveFile)
        }
        if (zipFile.isEncrypted && password.isNullOrEmpty()) {
            return ArchiveResult.PasswordRequired("Arsip ZIP ini dilindungi password.")
        }
        val headers = zipFile.fileHeaders
        val totalBytes = headers.sumOf { it.uncompressedSize.coerceAtLeast(0L) }.coerceAtLeast(1L)
        var processed = 0L

        for (header in headers) {
            coroutineContext.ensureActive()
            val outFile = safeDestinationFile(destDir, header.fileName)
            if (header.isDirectory) {
                outFile.mkdirs()
                continue
            }
            outFile.parentFile?.mkdirs()
            zipFile.getInputStream(header).use { input ->
                processed = copyStreamWithProgress(
                    input = input,
                    outFile = outFile,
                    archiveName = archiveFile.name,
                    entryName = header.fileName,
                    totalBytes = totalBytes,
                    startBytes = processed,
                    onProgress = onProgress
                )
            }
        }
        onProgress(ArchiveProgress(archiveFile.name, "Selesai", 100))
        return ArchiveResult.Success("Berhasil mengekstrak '${archiveFile.name}'.")
    }

    private suspend fun extractSevenZ(
        archiveFile: File,
        destDir: File,
        onProgress: (ArchiveProgress) -> Unit
    ): ArchiveResult {
        SevenZFile.Builder().setFile(archiveFile).get().use { sevenZ ->
            val totalBytes = sevenZ.entries.sumOf { it.size.coerceAtLeast(0L) }.coerceAtLeast(1L)
            var processed = 0L
            val buf = ByteArray(BUFFER_SIZE)
            var entry = sevenZ.nextEntry
            while (entry != null) {
                coroutineContext.ensureActive()
                val outFile = safeDestinationFile(destDir, entry.name)
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { out ->
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = sevenZ.read(buf)
                            if (read <= 0) break
                            out.write(buf, 0, read)
                            processed += read
                            val pct = ((processed * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            onProgress(ArchiveProgress(archiveFile.name, entry.name, pct))
                        }
                    }
                }
                entry = sevenZ.nextEntry
            }
        }
        onProgress(ArchiveProgress(archiveFile.name, "Selesai", 100))
        return ArchiveResult.Success("Berhasil mengekstrak '${archiveFile.name}'.")
    }

    private enum class TarCompression { NONE, GZIP, XZ }

    private fun openTarStream(archiveFile: File, comp: TarCompression): TarArchiveInputStream {
        val raw = BufferedInputStream(FileInputStream(archiveFile), BUFFER_SIZE)
        val decompressed: InputStream = when (comp) {
            TarCompression.NONE -> raw
            TarCompression.GZIP -> GzipCompressorInputStream(raw)
            TarCompression.XZ -> XZCompressorInputStream(raw)
        }
        return TarArchiveInputStream(decompressed)
    }

    private suspend fun extractTarStream(
        archiveFile: File,
        destDir: File,
        comp: TarCompression,
        onProgress: (ArchiveProgress) -> Unit
    ): ArchiveResult {
        val fileLen = archiveFile.length().coerceAtLeast(1L)
        var rawRead = 0L
        val rawCallback = object : ByteReadCallback {
            override fun onBytesRead(delta: Int) {
                rawRead += delta.toLong()
            }
        }
        val countingRaw: InputStream = ByteCountingInputStream(
            BufferedInputStream(FileInputStream(archiveFile), BUFFER_SIZE),
            rawCallback
        )
        val decompressed: InputStream = when (comp) {
            TarCompression.NONE -> countingRaw
            TarCompression.GZIP -> GzipCompressorInputStream(countingRaw)
            TarCompression.XZ -> XZCompressorInputStream(countingRaw)
        }
        TarArchiveInputStream(decompressed).use { tar ->
            val buf = ByteArray(BUFFER_SIZE)
            var entry = tar.nextEntry
            while (entry != null) {
                coroutineContext.ensureActive()
                val outFile = safeDestinationFile(destDir, entry.name)
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { out ->
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = tar.read(buf)
                            if (read <= 0) break
                            out.write(buf, 0, read)
                            val pct = ((rawRead * 100L) / fileLen).toInt().coerceIn(0, 100)
                            onProgress(ArchiveProgress(archiveFile.name, entry.name, pct))
                        }
                    }
                }
                entry = tar.nextEntry
            }
        }
        onProgress(ArchiveProgress(archiveFile.name, "Selesai", 100))
        return ArchiveResult.Success("Berhasil mengekstrak '${archiveFile.name}'.")
    }

    private suspend fun extractRar(
        archiveFile: File,
        destDir: File,
        onProgress: (ArchiveProgress) -> Unit
    ): ArchiveResult {
        Archive(archiveFile).use { rar ->
            val headers = rar.fileHeaders
            val totalBytes = headers.sumOf { it.fullUnpackSize.coerceAtLeast(0L) }.coerceAtLeast(1L)
            var processed = 0L
            for (header in headers) {
                coroutineContext.ensureActive()
                val normalized = header.fileName.replace(92.toChar(), '/')
                val outFile = safeDestinationFile(destDir, normalized)
                if (header.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { out ->
                        rar.extractFile(header, out)
                    }
                    processed += header.fullUnpackSize.coerceAtLeast(0L)
                    val pct = ((processed * 100L) / totalBytes).toInt().coerceIn(0, 100)
                    onProgress(ArchiveProgress(archiveFile.name, normalized, pct))
                }
            }
        }
        onProgress(ArchiveProgress(archiveFile.name, "Selesai", 100))
        return ArchiveResult.Success("Berhasil mengekstrak '${archiveFile.name}'.")
    }

    private fun safeDestinationFile(destDir: File, entryName: String): File {
        val destCanonical = destDir.canonicalPath
        val sanitized = entryName.replace(92.toChar(), '/').trimStart('/')
        val outFile = File(destDir, sanitized)
        val outCanonical = outFile.canonicalPath
        if (outCanonical != destCanonical && !outCanonical.startsWith(destCanonical + File.separator)) {
            throw SecurityException("Zip Slip terdeteksi pada entry: $entryName")
        }
        return outFile
    }

    private suspend fun copyStreamWithProgress(
        input: InputStream,
        outFile: File,
        archiveName: String,
        entryName: String,
        totalBytes: Long,
        startBytes: Long,
        onProgress: (ArchiveProgress) -> Unit
    ): Long {
        var processed = startBytes
        val buf = ByteArray(BUFFER_SIZE)
        FileOutputStream(outFile).use { out ->
            while (true) {
                coroutineContext.ensureActive()
                val read = input.read(buf)
                if (read <= 0) break
                out.write(buf, 0, read)
                processed += read
                val pct = ((processed * 100L) / totalBytes).toInt().coerceIn(0, 100)
                onProgress(ArchiveProgress(archiveName, entryName, pct))
            }
        }
        return processed
    }

    private suspend fun writeStreamToFile(input: InputStream, outFile: File) {
        val buf = ByteArray(BUFFER_SIZE)
        FileOutputStream(outFile).use { out ->
            while (true) {
                coroutineContext.ensureActive()
                val read = input.read(buf)
                if (read <= 0) break
                out.write(buf, 0, read)
            }
        }
    }

    private fun collectZipEntries(file: File, basePath: String, out: MutableList<Pair<File, String>>) {
        if (file.isDirectory) {
            val children = file.listFiles()
            if (children.isNullOrEmpty()) {
                out.add(file to "$basePath/")
            } else {
                for (child in children) {
                    collectZipEntries(child, "$basePath/${child.name}", out)
                }
            }
        } else {
            out.add(file to basePath)
        }
    }
}
