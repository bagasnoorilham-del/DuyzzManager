package com.duyzz.manager.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.io.File
import java.io.FileOutputStream
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

object CryptoTools {

    fun base64Encode(input: String): String =
        Base64.encodeToString(input.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

    fun base64Decode(input: String): String =
        String(Base64.decode(input.trim(), Base64.DEFAULT), Charsets.UTF_8)

    fun urlEncode(input: String): String = URLEncoder.encode(input, "UTF-8")

    fun urlDecode(input: String): String = URLDecoder.decode(input, "UTF-8")

    fun decodeJwt(token: String): String {
        val parts: List<String> = token.trim().split(".")
        if (parts.size < 2) return "Format JWT tidak valid (harus minimal header.payload)."
        val header = String(Base64.decode(parts[0], Base64.URL_SAFE or Base64.NO_WRAP), Charsets.UTF_8)
        val payload = String(Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_WRAP), Charsets.UTF_8)
        return "HEADER:\n$header\n\nPAYLOAD:\n$payload"
    }

    fun testRegex(text: String, pattern: String): String {
        if (pattern.isEmpty()) return "Masukkan pola Regex terlebih dahulu."
        val regex = Regex(pattern)
        val matches: List<MatchResult> = regex.findAll(text).toList()
        if (matches.isEmpty()) return "Tidak ada kecocokan ditemukan."
        return buildString {
            appendLine("Ditemukan ${matches.size} kecocokan:")
            matches.forEachIndexed { idx, m ->
                appendLine("#${idx + 1} [${m.range.first}..${m.range.last}]: ${m.value}")
            }
        }
    }

    fun hashAll(input: String): String {
        val bytes: ByteArray = input.toByteArray(Charsets.UTF_8)
        fun digest(alg: String): String =
            MessageDigest.getInstance(alg).digest(bytes).joinToString("") { "%02x".format(it) }
        return "MD5:     ${digest("MD5")}\nSHA-1:   ${digest("SHA-1")}\nSHA-256: ${digest("SHA-256")}"
    }

    fun aesEncrypt(plainText: String, password: String): String {
        val keyBytes: ByteArray = MessageDigest.getInstance("SHA-256").digest(password.toByteArray(Charsets.UTF_8))
        val keySpec = SecretKeySpec(keyBytes, "AES")
        val iv = ByteArray(16)
        SecureRandom().nextBytes(iv)
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, IvParameterSpec(iv))
        val encrypted: ByteArray = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + encrypted.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    fun aesDecrypt(cipherTextBase64: String, password: String): String {
        val combined: ByteArray = Base64.decode(cipherTextBase64.trim(), Base64.DEFAULT)
        if (combined.size <= 16) throw IllegalArgumentException("Data terenkripsi tidak valid.")
        val iv = combined.copyOfRange(0, 16)
        val encrypted = combined.copyOfRange(16, combined.size)
        val keyBytes: ByteArray = MessageDigest.getInstance("SHA-256").digest(password.toByteArray(Charsets.UTF_8))
        val keySpec = SecretKeySpec(keyBytes, "AES")
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, keySpec, IvParameterSpec(iv))
        return String(cipher.doFinal(encrypted), Charsets.UTF_8)
    }

    fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap {
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.RGB_565)
        for (x in 0 until sizePx) {
            for (y in 0 until sizePx) {
                bmp.setPixel(x, y, if (matrix.get(x, y)) Color.BLACK else Color.WHITE)
            }
        }
        return bmp
    }

    fun saveBitmapToGallery(context: Context, bitmap: Bitmap, fileName: String): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "$fileName.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/DuyzzManager")
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Gagal membuat entri MediaStore.")
            context.contentResolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            "Pictures/DuyzzManager/$fileName.png"
        } else {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "DuyzzManager")
            if (!dir.exists()) dir.mkdirs()
            val outFile = File(dir, "$fileName.png")
            FileOutputStream(outFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            outFile.absolutePath
        }
    }
}
