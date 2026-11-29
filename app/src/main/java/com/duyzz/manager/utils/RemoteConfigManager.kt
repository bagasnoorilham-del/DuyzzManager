package com.duyzz.manager.utils

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import com.duyzz.manager.BuildConfig
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class FeatureFlags(
    val enableLivePreview: Boolean = true,
    val enableZipTools: Boolean = true,
    val enableSnippetVault: Boolean = true,
    val enableExternalOpen: Boolean = true
)

data class RunningTextConfig(
    val active: Boolean = false,
    val text: String = "",
    val color: String = "#00F5D4"
)

data class PromoBannerConfig(
    val active: Boolean = false,
    val title: String = "",
    val subtitle: String = "",
    val actionUrl: String = ""
)

data class RemoteSnippet(
    val title: String,
    val code: String
)

data class RemoteConfigUiUpdate(
    val runningText: RunningTextConfig,
    val promoBanner: PromoBannerConfig
)

object RemoteConfigManager {

    private const val RAW_CONFIG_BASE_URL: String =
        "https://raw.githubusercontent.com/bagasnoorilham-del/DuyzzManager/main/remote.json"
    private const val PREFS_NAME: String = "duyzz_remote_config_prefs"
    private const val KEY_DISMISSED_ANNOUNCEMENT_IDS: String = "dismissed_announcement_ids"

    @Volatile
    var currentFlags: FeatureFlags = FeatureFlags()
        private set

    @Volatile
    var remoteSnippets: List<RemoteSnippet> = emptyList()
        private set

    fun check(
        activity: Activity,
        scope: CoroutineScope,
        onUiUpdate: (RemoteConfigUiUpdate) -> Unit
    ) {
        scope.launch {
            val json: JSONObject = withContext(Dispatchers.IO) {
                fetchRemoteJson()
            } ?: return@launch

            if (activity.isFinishing || activity.isDestroyed) return@launch

            // Parse feature flags
            val flagsObj: JSONObject? = json.optJSONObject("featureFlags")
            if (flagsObj != null) {
                currentFlags = FeatureFlags(
                    enableLivePreview = flagsObj.optBoolean("enableLivePreview", true),
                    enableZipTools = flagsObj.optBoolean("enableZipTools", true),
                    enableSnippetVault = flagsObj.optBoolean("enableSnippetVault", true),
                    enableExternalOpen = flagsObj.optBoolean("enableExternalOpen", true)
                )
            }

            // Parse remote snippets
            val snipArray: JSONArray? = json.optJSONArray("remoteSnippets")
            if (snipArray != null) {
                val parsed = mutableListOf<RemoteSnippet>()
                for (i in 0 until snipArray.length()) {
                    val item: JSONObject? = snipArray.optJSONObject(i)
                    if (item != null) {
                        val title: String = item.optString("title", "").trim()
                        val code: String = item.optString("code", "")
                        if (title.isNotEmpty() && code.isNotEmpty()) {
                            parsed.add(RemoteSnippet(title, code))
                        }
                    }
                }
                remoteSnippets = parsed
            }

            // Parse Running Text & Promo Banner for MainActivity UI
            val rtObj: JSONObject? = json.optJSONObject("runningText")
            val runningText = RunningTextConfig(
                active = rtObj?.optBoolean("active", false) ?: false,
                text = rtObj?.optString("text", "") ?: "",
                color = rtObj?.optString("color", "#00F5D4") ?: "#00F5D4"
            )

            val promoObj: JSONObject? = json.optJSONObject("promoBanner")
            val promoBanner = PromoBannerConfig(
                active = promoObj?.optBoolean("active", false) ?: false,
                title = promoObj?.optString("title", "") ?: "",
                subtitle = promoObj?.optString("subtitle", "") ?: "",
                actionUrl = promoObj?.optString("actionUrl", "") ?: ""
            )

            onUiUpdate(RemoteConfigUiUpdate(runningText, promoBanner))

            val isAdminDevice: Boolean = AdminSecurityManager.isOwnerAdminDevice(activity)

            // 1. Maintenance Mode (Owner Admin Device bypasses lock)
            val maintObj: JSONObject? = json.optJSONObject("maintenance")
            if (!isAdminDevice && maintObj != null && maintObj.optBoolean("active", false)) {
                showMaintenanceDialog(
                    activity = activity,
                    title = maintObj.optString("title", "Server Sedang Pemeliharaan"),
                    message = maintObj.optString("message", "Duyzz Manager sedang dalam pemeliharaan.")
                )
                return@launch
            }

            // 2. Blocked old version codes
            val blockedArr: JSONArray? = json.optJSONArray("blockedVersionCodes")
            var isBlockedVersion = false
            if (blockedArr != null) {
                for (i in 0 until blockedArr.length()) {
                    if (blockedArr.optInt(i, -1) == BuildConfig.VERSION_CODE) {
                        isBlockedVersion = true
                        break
                    }
                }
            }
            if (!isAdminDevice && isBlockedVersion) {
                showUpdateDialog(activity, json, forceOverride = true)
                return@launch
            }

            // 3. Push Update APK
            val latestVersionCode: Int = json.optInt("latestVersionCode", 0)
            if (latestVersionCode > BuildConfig.VERSION_CODE) {
                showUpdateDialog(activity, json, forceOverride = false)
                return@launch
            }

            // 4. Broadcast Pop-Up Announcement
            val announcement: JSONObject? = json.optJSONObject("announcement")
            if (announcement != null && announcement.optBoolean("active", false)) {
                val announcementId: String = announcement.optString("id", "").trim()
                if (announcementId.isNotEmpty() && !isAnnouncementDismissed(activity, announcementId)) {
                    showAnnouncementDialog(activity, announcement, announcementId)
                }
            }
        }
    }

    private fun fetchRemoteJson(): JSONObject? {
        var connection: HttpURLConnection? = null
        return try {
            val freshUrl = "$RAW_CONFIG_BASE_URL?t=${System.currentTimeMillis()}"
            connection = (URL(freshUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 6000
                useCaches = false
                setRequestProperty("Cache-Control", "no-cache")
            }
            if (connection.responseCode == HttpURLConnection.HTTP_OK) {
                val body: String = connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                    reader.readText()
                }
                JSONObject(body)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            try {
                connection?.disconnect()
            } catch (_: Exception) {
            }
        }
    }

    private fun showMaintenanceDialog(activity: Activity, title: String, message: String) {
        MaterialAlertDialogBuilder(activity)
            .setTitle(title)
            .setMessage(message)
            .setCancelable(false)
            .setPositiveButton("Keluar") { _, _ -> activity.finishAffinity() }
            .show()
    }

    private fun showUpdateDialog(activity: Activity, json: JSONObject, forceOverride: Boolean) {
        val title: String = json.optString("updateTitle", "Pembaruan Tersedia")
        val changelog: String = json.optString("updateChangelog", "Versi terbaru Duyzz Manager telah tersedia.")
        val downloadUrl: String = json.optString("downloadUrl", "")
        val forceUpdate: Boolean = forceOverride || json.optBoolean("forceUpdate", false)

        val builder = MaterialAlertDialogBuilder(activity)
            .setTitle(title)
            .setMessage(changelog)
            .setCancelable(!forceUpdate)
            .setPositiveButton("Download") { _, _ ->
                openInBrowser(activity, downloadUrl)
                if (forceUpdate) activity.finish()
            }

        if (!forceUpdate) {
            builder.setNegativeButton("Nanti", null)
        }
        builder.show()
    }

    private fun showAnnouncementDialog(activity: Activity, announcement: JSONObject, id: String) {
        val title: String = announcement.optString("title", "Pengumuman")
        val message: String = announcement.optString("message", "")
        val buttonText: String = announcement.optString("buttonText", "").trim()
        val actionUrl: String = announcement.optString("actionUrl", "").trim()

        val builder = MaterialAlertDialogBuilder(activity)
            .setTitle(title)
            .setMessage(message)
            .setNegativeButton("Tutup") { _, _ ->
                markAnnouncementDismissed(activity, id)
            }

        if (buttonText.isNotEmpty() && actionUrl.isNotEmpty()) {
            builder.setPositiveButton(buttonText) { _, _ ->
                markAnnouncementDismissed(activity, id)
                openInBrowser(activity, actionUrl)
            }
        }
        builder.show()
    }

    fun openInBrowser(context: Context, url: String) {
        if (url.isBlank()) return
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }

    private fun isAnnouncementDismissed(context: Context, id: String): Boolean {
        val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val dismissed: Set<String> = prefs.getStringSet(KEY_DISMISSED_ANNOUNCEMENT_IDS, emptySet()) ?: emptySet()
        return id in dismissed
    }

    private fun markAnnouncementDismissed(context: Context, id: String) {
        val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing: Set<String> = prefs.getStringSet(KEY_DISMISSED_ANNOUNCEMENT_IDS, emptySet()) ?: emptySet()
        val updated: MutableSet<String> = LinkedHashSet(existing)
        updated.add(id)
        prefs.edit().putStringSet(KEY_DISMISSED_ANNOUNCEMENT_IDS, updated).apply()
    }
}
