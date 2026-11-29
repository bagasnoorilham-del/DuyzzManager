package com.duyzz.manager.utils

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

object ChecksumUtils {

    suspend fun calculateHash(file: File, algorithm: String): String = withContext(Dispatchers.IO) {
        if (!file.exists() || !file.isFile) {
            throw IllegalArgumentException("Checksum hanya dapat dihitung untuk file.")
        }
        val digest = MessageDigest.getInstance(algorithm)
        val buffer = ByteArray(64 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                coroutineContext.ensureActive()
                val bytesRead = input.read(buffer)
                if (bytesRead <= 0) break
                digest.update(buffer, 0, bytesRead)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }

    suspend fun md5(file: File): String = calculateHash(file, "MD5")

    suspend fun sha256(file: File): String = calculateHash(file, "SHA-256")
}
