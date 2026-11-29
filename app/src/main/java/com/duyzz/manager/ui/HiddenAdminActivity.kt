package com.duyzz.manager.ui

import android.os.Bundle
import android.util.Base64
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.duyzz.manager.R
import com.duyzz.manager.databinding.ActivityHiddenAdminBinding
import com.duyzz.manager.utils.AdminSecurityManager
import com.duyzz.manager.utils.RemoteSnippet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HiddenAdminActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHiddenAdminBinding
    private var currentSha: String? = null
    private val stagedSnippets: MutableList<RemoteSnippet> = mutableListOf()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHiddenAdminBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnAdminBack.setOnClickListener { finish() }

        val savedPat: String = AdminSecurityManager.getGitHubPat(this)
        if (savedPat.isNotEmpty()) {
            binding.etAdminPat.setText(savedPat)
        }
        updateDeviceLockButton()

        binding.btnSavePat.setOnClickListener {
            val pat: String = binding.etAdminPat.text.toString().trim()
            AdminSecurityManager.saveGitHubPat(this, pat)
            Toast.makeText(this, "GitHub PAT disimpan terenkripsi.", Toast.LENGTH_SHORT).show()
            syncFromGitHub()
        }

        binding.btnToggleDeviceLock.setOnClickListener {
            val nowLocked: Boolean = AdminSecurityManager.toggleDeviceLock(this)
            updateDeviceLockButton()
            Toast.makeText(
                this,
                if (nowLocked) "Admin dikunci khusus ke Device ID HP ini." else "Kunci Device ID dinonaktifkan.",
                Toast.LENGTH_SHORT
            ).show()
        }

        binding.btnAdminRefresh.setOnClickListener { syncFromGitHub() }
        binding.btnPublishRemote.setOnClickListener { publishToGitHub() }

        setupPresets()
        setupRemoteSnippetButtons()
        syncFromGitHub()
    }

    private fun updateDeviceLockButton() {
        val locked: Boolean = AdminSecurityManager.isDeviceLockEnabled(this)
        binding.btnToggleDeviceLock.text = if (locked) "Device Lock: AKTIF" else "Kunci ke Device ID HP Ini"
    }

    private fun setupPresets() {
        binding.btnPresetNormal.setOnClickListener {
            binding.swMaintActive.isChecked = false
            binding.swForceUpdate.isChecked = false
            binding.swFlagPreview.isChecked = true
            binding.swFlagZip.isChecked = true
            binding.swFlagSnippets.isChecked = true
            binding.swFlagExternal.isChecked = true
            Toast.makeText(this, "Preset 'Mode Normal' diterapkan ke form.", Toast.LENGTH_SHORT).show()
        }
        binding.btnPresetMaint.setOnClickListener {
            binding.swMaintActive.isChecked = true
            binding.etMaintTitle.setText("Server Sedang Pemeliharaan")
            binding.etMaintMsg.setText("Duyzz Manager sedang dalam peningkatan sistem. Silakan coba beberapa saat lagi.")
            Toast.makeText(this, "Preset 'Maintenance Darurat' diisi.", Toast.LENGTH_SHORT).show()
        }
        binding.btnPresetPromo.setOnClickListener {
            binding.swRunActive.isChecked = true
            binding.etRunText.setText("Promo Script Bot, Panel & Update Duyzz Manager di Telegram @duyzz12!")
            binding.rbRunCyan.isChecked = true
            binding.swPromoActive.isChecked = true
            binding.etPromoTitle.setText("Duyzz Digital Hub")
            binding.etPromoSubtitle.setText("Script Bot, Panel & Layanan Digital")
            binding.etPromoUrl.setText("https://t.me/duyzz12")
            Toast.makeText(this, "Preset 'Promo @duyzz12' diisi.", Toast.LENGTH_SHORT).show()
        }
        binding.btnPresetOffPopups.setOnClickListener {
            binding.swAnnActive.isChecked = false
            binding.swRunActive.isChecked = false
            binding.swPromoActive.isChecked = false
            Toast.makeText(this, "Semua Pop-Up & Banner dimatikan di form.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun setupRemoteSnippetButtons() {
        binding.btnAddRemoteSnippet.setOnClickListener {
            val title: String = binding.etSnipTitle.text.toString().trim()
            val code: String = binding.etSnipCode.text.toString()
            if (title.isEmpty() || code.isEmpty()) {
                Toast.makeText(this, "Isi judul dan kode snippet.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (stagedSnippets.size >= 3) {
                stagedSnippets.removeAt(0)
            }
            stagedSnippets.add(RemoteSnippet(title, code))
            binding.etSnipTitle.setText("")
            binding.etSnipCode.setText("")
            Toast.makeText(this, "Snippet ditambahkan (${stagedSnippets.size}/3). Tekan Simpan & Terapkan.", Toast.LENGTH_SHORT).show()
        }
        binding.btnClearRemoteSnippets.setOnClickListener {
            stagedSnippets.clear()
            Toast.makeText(this, "Daftar remoteSnippets dikosongkan.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun syncFromGitHub() {
        binding.tvAdminSyncStatus.text = "Mengambil remote.json dari GitHub API..."
        val pat: String = AdminSecurityManager.getGitHubPat(this)

        lifecycleScope.launch {
            val result: Pair<Int, String> = withContext(Dispatchers.IO) {
                var conn: HttpURLConnection? = null
                try {
                    conn = (URL(GITHUB_CONTENTS_API).openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 8000
                        readTimeout = 8000
                        setRequestProperty("Accept", "application/vnd.github+json")
                        if (pat.isNotEmpty()) setRequestProperty("Authorization", "Bearer $pat")
                    }
                    val code: Int = conn.responseCode
                    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                    val body: String = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                    code to body
                } catch (e: Exception) {
                    -1 to (e.localizedMessage ?: "Network error")
                } finally {
                    conn?.disconnect()
                }
            }

            val timeStr: String = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
            if (result.first in 200..299) {
                try {
                    val wrapper = JSONObject(result.second)
                    currentSha = wrapper.optString("sha", "")
                    val b64Content: String = wrapper.optString("content", "").replace("\n", "")
                    val decodedJson = String(Base64.decode(b64Content, Base64.DEFAULT), Charsets.UTF_8)
                    val remoteObj = JSONObject(decodedJson)
                    populateForm(remoteObj)
                    binding.tvAdminSyncStatus.text = "Sync OK (HTTP ${result.first}) • $timeStr"
                    binding.tvAdminApiLog.text = "HTTP ${result.first} OK ($timeStr)\nSHA: ${currentSha?.take(12)}\n\n${remoteObj.toString(2)}"
                } catch (e: Exception) {
                    binding.tvAdminSyncStatus.text = "Parse error • $timeStr"
                    binding.tvAdminApiLog.text = "Error parsing JSON: ${e.localizedMessage}"
                }
            } else {
                binding.tvAdminSyncStatus.text = "Sync gagal (HTTP ${result.first}) • $timeStr"
                binding.tvAdminApiLog.text = "HTTP ${result.first}\n${result.second}"
            }
        }
    }

    private fun populateForm(json: JSONObject) {
        binding.etUpdCode.setText(json.optInt("latestVersionCode", 3).toString())
        binding.etUpdName.setText(json.optString("latestVersionName", "1.3.0"))
        binding.etUpdTitle.setText(json.optString("updateTitle", ""))
        binding.etUpdChangelog.setText(json.optString("updateChangelog", ""))
        binding.etUpdUrl.setText(json.optString("downloadUrl", ""))
        binding.swForceUpdate.isChecked = json.optBoolean("forceUpdate", false)

        val blockedArr: JSONArray? = json.optJSONArray("blockedVersionCodes")
        val blockedList = mutableListOf<String>()
        if (blockedArr != null) {
            for (i in 0 until blockedArr.length()) blockedList.add(blockedArr.optInt(i).toString())
        }
        binding.etBlockedCodes.setText(blockedList.joinToString(", "))

        val maint: JSONObject? = json.optJSONObject("maintenance")
        binding.swMaintActive.isChecked = maint?.optBoolean("active", false) ?: false
        binding.etMaintTitle.setText(maint?.optString("title", "") ?: "")
        binding.etMaintMsg.setText(maint?.optString("message", "") ?: "")

        val runTxt: JSONObject? = json.optJSONObject("runningText")
        binding.swRunActive.isChecked = runTxt?.optBoolean("active", false) ?: false
        binding.etRunText.setText(runTxt?.optString("text", "") ?: "")
        when (runTxt?.optString("color", "#00F5D4")) {
            "#F59E0B" -> binding.rbRunYellow.isChecked = true
            "#EF4444" -> binding.rbRunRed.isChecked = true
            else -> binding.rbRunCyan.isChecked = true
        }

        val promo: JSONObject? = json.optJSONObject("promoBanner")
        binding.swPromoActive.isChecked = promo?.optBoolean("active", false) ?: false
        binding.etPromoTitle.setText(promo?.optString("title", "") ?: "")
        binding.etPromoSubtitle.setText(promo?.optString("subtitle", "") ?: "")
        binding.etPromoUrl.setText(promo?.optString("actionUrl", "") ?: "")

        val flags: JSONObject? = json.optJSONObject("featureFlags")
        binding.swFlagPreview.isChecked = flags?.optBoolean("enableLivePreview", true) ?: true
        binding.swFlagZip.isChecked = flags?.optBoolean("enableZipTools", true) ?: true
        binding.swFlagSnippets.isChecked = flags?.optBoolean("enableSnippetVault", true) ?: true
        binding.swFlagExternal.isChecked = flags?.optBoolean("enableExternalOpen", true) ?: true

        val ann: JSONObject? = json.optJSONObject("announcement")
        binding.swAnnActive.isChecked = ann?.optBoolean("active", false) ?: false
        binding.etAnnTitle.setText(ann?.optString("title", "") ?: "")
        binding.etAnnMsg.setText(ann?.optString("message", "") ?: "")
        binding.etAnnBtnText.setText(ann?.optString("buttonText", "") ?: "")
        binding.etAnnUrl.setText(ann?.optString("actionUrl", "") ?: "")

        stagedSnippets.clear()
        val snips: JSONArray? = json.optJSONArray("remoteSnippets")
        if (snips != null) {
            for (i in 0 until snips.length()) {
                val obj: JSONObject? = snips.optJSONObject(i)
                if (obj != null) {
                    stagedSnippets.add(RemoteSnippet(obj.optString("title", ""), obj.optString("code", "")))
                }
            }
        }
    }

    private fun buildJsonFromForm(): JSONObject {
        val blockedArr = JSONArray()
        binding.etBlockedCodes.text.toString().split(",").forEach { token: String ->
            token.trim().toIntOrNull()?.let { blockedArr.put(it) }
        }

        val runColor: String = when {
            binding.rbRunYellow.isChecked -> "#F59E0B"
            binding.rbRunRed.isChecked -> "#EF4444"
            else -> "#00F5D4"
        }

        val snipArr = JSONArray()
        for (s: RemoteSnippet in stagedSnippets) {
            snipArr.put(JSONObject().put("title", s.title).put("code", s.code))
        }

        val annId = "msg_${System.currentTimeMillis()}"

        return JSONObject().apply {
            put("latestVersionCode", binding.etUpdCode.text.toString().trim().toIntOrNull() ?: 3)
            put("latestVersionName", binding.etUpdName.text.toString().trim().ifEmpty { "1.3.0" })
            put("forceUpdate", binding.swForceUpdate.isChecked)
            put("blockedVersionCodes", blockedArr)
            put("updateTitle", binding.etUpdTitle.text.toString().trim())
            put("updateChangelog", binding.etUpdChangelog.text.toString())
            put("downloadUrl", binding.etUpdUrl.text.toString().trim())
            put(
                "maintenance",
                JSONObject()
                    .put("active", binding.swMaintActive.isChecked)
                    .put("title", binding.etMaintTitle.text.toString().trim())
                    .put("message", binding.etMaintMsg.text.toString())
            )
            put(
                "runningText",
                JSONObject()
                    .put("active", binding.swRunActive.isChecked)
                    .put("text", binding.etRunText.text.toString().trim())
                    .put("color", runColor)
            )
            put(
                "promoBanner",
                JSONObject()
                    .put("active", binding.swPromoActive.isChecked)
                    .put("title", binding.etPromoTitle.text.toString().trim())
                    .put("subtitle", binding.etPromoSubtitle.text.toString().trim())
                    .put("actionUrl", binding.etPromoUrl.text.toString().trim())
            )
            put(
                "featureFlags",
                JSONObject()
                    .put("enableLivePreview", binding.swFlagPreview.isChecked)
                    .put("enableZipTools", binding.swFlagZip.isChecked)
                    .put("enableSnippetVault", binding.swFlagSnippets.isChecked)
                    .put("enableExternalOpen", binding.swFlagExternal.isChecked)
            )
            put(
                "announcement",
                JSONObject()
                    .put("id", annId)
                    .put("active", binding.swAnnActive.isChecked)
                    .put("title", binding.etAnnTitle.text.toString().trim())
                    .put("message", binding.etAnnMsg.text.toString())
                    .put("buttonText", binding.etAnnBtnText.text.toString().trim())
                    .put("actionUrl", binding.etAnnUrl.text.toString().trim())
            )
            put("remoteSnippets", snipArr)
        }
    }

    private fun publishToGitHub() {
        val pat: String = AdminSecurityManager.getGitHubPat(this)
        if (pat.isEmpty()) {
            Toast.makeText(this, "Simpan GitHub PAT terlebih dahulu.", Toast.LENGTH_LONG).show()
            return
        }
        val payloadJson: JSONObject = buildJsonFromForm()
        val prettyString: String = payloadJson.toString(2) + "\n"
        binding.tvAdminSyncStatus.text = "Mendorong pembaruan ke GitHub..."

        lifecycleScope.launch {
            val result: Pair<Int, String> = withContext(Dispatchers.IO) {
                try {
                    // Always fetch fresh SHA before PUT
                    var latestSha: String? = currentSha
                    val getConn = (URL(GITHUB_CONTENTS_API).openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 8000
                        readTimeout = 8000
                        setRequestProperty("Accept", "application/vnd.github+json")
                        setRequestProperty("Authorization", "Bearer $pat")
                    }
                    if (getConn.responseCode in 200..299) {
                        val getBody: String = getConn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                        latestSha = JSONObject(getBody).optString("sha", "")
                    }
                    getConn.disconnect()

                    val encodedContent: String = Base64.encodeToString(prettyString.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                    val putBody = JSONObject().apply {
                        put("message", "Update remote.json via Duyzz Manager Admin Panel")
                        put("content", encodedContent)
                        put("branch", "main")
                        if (!latestSha.isNullOrEmpty()) put("sha", latestSha)
                    }

                    val putConn = (URL(GITHUB_CONTENTS_API).openConnection() as HttpURLConnection).apply {
                        requestMethod = "PUT"
                        doOutput = true
                        connectTimeout = 10000
                        readTimeout = 10000
                        setRequestProperty("Accept", "application/vnd.github+json")
                        setRequestProperty("Authorization", "Bearer $pat")
                        setRequestProperty("Content-Type", "application/json")
                    }
                    putConn.outputStream.use { out -> out.write(putBody.toString().toByteArray(Charsets.UTF_8)) }
                    val code: Int = putConn.responseCode
                    val stream = if (code in 200..299) putConn.inputStream else putConn.errorStream
                    val respText: String = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                    putConn.disconnect()
                    code to respText
                } catch (e: Exception) {
                    -1 to (e.localizedMessage ?: "Publish error")
                }
            }

            val timeStr: String = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
            if (result.first in 200..299) {
                try {
                    val contentObj: JSONObject? = JSONObject(result.second).optJSONObject("content")
                    currentSha = contentObj?.optString("sha", currentSha ?: "")
                } catch (_: Exception) {
                }
                binding.tvAdminSyncStatus.text = "Berhasil diterapkan (HTTP ${result.first}) • $timeStr"
                binding.tvAdminApiLog.text = "HTTP ${result.first} OK ($timeStr)\n\n$prettyString"
                Toast.makeText(this@HiddenAdminActivity, "remote.json berhasil diperbarui!", Toast.LENGTH_SHORT).show()
            } else {
                binding.tvAdminSyncStatus.text = "Gagal publish (HTTP ${result.first}) • $timeStr"
                binding.tvAdminApiLog.text = "HTTP ${result.first} ERROR\n${result.second}"
                Toast.makeText(this@HiddenAdminActivity, "Gagal publish: HTTP ${result.first}", Toast.LENGTH_LONG).show()
            }
        }
    }

    companion object {
        private const val GITHUB_CONTENTS_API: String =
            "https://api.github.com/repos/bagasnoorilham-del/DuyzzManager/contents/remote.json"
    }
}
