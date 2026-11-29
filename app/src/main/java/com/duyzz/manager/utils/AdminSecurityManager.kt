package com.duyzz.manager.utils

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.MessageDigest

object AdminSecurityManager {

    private const val EXPECTED_ROOT_HASH: String =
        "525c31633c1f30b536327b47b0acdd56d72e8139d8ab063d997b25dbe920121a"

    private const val SECURE_PREFS_NAME: String = "duyzz_admin_vault_enc"
    private const val META_PREFS_NAME: String = "duyzz_admin_gate_meta"
    private const val KEY_PAT: String = "gh_pat_token"
    private const val KEY_LOCKED_DEVICE_ID: String = "locked_device_id"
    private const val KEY_FAILED_COUNT: String = "failed_attempts"
    private const val KEY_LOCKOUT_UNTIL: String = "lockout_until_ms"
    private const val LOCKOUT_DURATION_MS: Long = 5L * 60L * 1000L

    private fun metaPrefs(context: Context): SharedPreferences =
        context.getSharedPreferences(META_PREFS_NAME, Context.MODE_PRIVATE)

    private fun encryptedPrefs(context: Context): SharedPreferences {
        return try {
            val masterKey: MasterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                SECURE_PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Exception) {
            metaPrefs(context)
        }
    }

    @SuppressLint("HardwareIds")
    fun getDeviceId(context: Context): String {
        return Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown"
    }

    fun isDeviceLockEnabled(context: Context): Boolean {
        val lockedId: String = metaPrefs(context).getString(KEY_LOCKED_DEVICE_ID, "") ?: ""
        return lockedId.isNotEmpty()
    }

    fun isDeviceAllowed(context: Context): Boolean {
        val lockedId: String = metaPrefs(context).getString(KEY_LOCKED_DEVICE_ID, "") ?: ""
        if (lockedId.isEmpty()) return true
        return lockedId == getDeviceId(context)
    }

    fun isOwnerAdminDevice(context: Context): Boolean {
        val lockedId: String = metaPrefs(context).getString(KEY_LOCKED_DEVICE_ID, "") ?: ""
        val hasPat: Boolean = getGitHubPat(context).isNotEmpty()
        return (lockedId.isNotEmpty() && lockedId == getDeviceId(context)) || hasPat
    }

    fun toggleDeviceLock(context: Context): Boolean {
        val prefs: SharedPreferences = metaPrefs(context)
        val currentlyLocked: Boolean = isDeviceLockEnabled(context)
        if (currentlyLocked) {
            prefs.edit().remove(KEY_LOCKED_DEVICE_ID).apply()
            return false
        } else {
            prefs.edit().putString(KEY_LOCKED_DEVICE_ID, getDeviceId(context)).apply()
            return true
        }
    }

    fun isLockedOut(context: Context): Boolean {
        val until: Long = metaPrefs(context).getLong(KEY_LOCKOUT_UNTIL, 0L)
        return System.currentTimeMillis() < until
    }

    fun verifyAccessCode(context: Context, input: String): Boolean {
        if (isLockedOut(context)) return false
        val hashed: String = sha256(input.trim())
        val prefs: SharedPreferences = metaPrefs(context)
        if (hashed.equals(EXPECTED_ROOT_HASH, ignoreCase = true)) {
            prefs.edit().putInt(KEY_FAILED_COUNT, 0).putLong(KEY_LOCKOUT_UNTIL, 0L).apply()
            return true
        }
        val fails: Int = prefs.getInt(KEY_FAILED_COUNT, 0) + 1
        if (fails >= 3) {
            prefs.edit()
                .putInt(KEY_FAILED_COUNT, 0)
                .putLong(KEY_LOCKOUT_UNTIL, System.currentTimeMillis() + LOCKOUT_DURATION_MS)
                .apply()
        } else {
            prefs.edit().putInt(KEY_FAILED_COUNT, fails).apply()
        }
        return false
    }

    fun saveGitHubPat(context: Context, token: String) {
        encryptedPrefs(context).edit().putString(KEY_PAT, token.trim()).apply()
    }

    fun getGitHubPat(context: Context): String {
        return encryptedPrefs(context).getString(KEY_PAT, "") ?: ""
    }

    private fun sha256(raw: String): String {
        val bytes: ByteArray = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { b: Byte -> "%02x".format(b) }
    }
}
