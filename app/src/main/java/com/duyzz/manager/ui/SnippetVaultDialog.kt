package com.duyzz.manager.ui

import android.content.Context
import android.content.SharedPreferences
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.duyzz.manager.R
import com.duyzz.manager.utils.FileUtils
import com.duyzz.manager.utils.RemoteConfigManager
import com.duyzz.manager.utils.RemoteSnippet
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.json.JSONArray
import org.json.JSONObject

object SnippetVaultDialog {

    private const val PREFS_NAME: String = "duyzz_snippet_vault"
    private const val KEY_LOCAL_SNIPPETS: String = "local_snippets_json"

    private fun builtInSnippets(): List<RemoteSnippet> = listOf(
        RemoteSnippet(
            title = "[Built-in] config.js (Bot Node.js)",
            code = """module.exports = {
  BOT_TOKEN: process.env.BOT_TOKEN || 'ISI_TOKEN_BOT',
  OWNER_ID: 123456789,
  PREFIX: '/',
  DEBUG: true
};
"""
        ),
        RemoteSnippet(
            title = "[Built-in] package.json (Node.js)",
            code = """{
  "name": "duyzz-bot",
  "version": "1.0.0",
  "main": "index.js",
  "scripts": {
    "start": "node index.js"
  },
  "dependencies": {
    "telegraf": "^4.16.3"
  }
}
"""
        ),
        RemoteSnippet(
            title = "[Built-in] remote.json (Duyzz Config)",
            code = """{
  "latestVersionCode": 3,
  "latestVersionName": "1.3.0",
  "forceUpdate": false,
  "blockedVersionCodes": [],
  "maintenance": { "active": false, "title": "Maintenance", "message": "Sedang pemeliharaan." }
}
"""
        ),
        RemoteSnippet(
            title = "[Built-in] HTML Dark-Mode Cyber Starter",
            code = """<!DOCTYPE html>
<html lang="id">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>Duyzz Cyber App</title>
  <style>
    body { background: #0B0F19; color: #F2F5FA; font-family: sans-serif; padding: 20px; }
    .card { background: #121826; border: 1px solid #00F5D4; border-radius: 12px; padding: 16px; }
  </style>
</head>
<body>
  <div class="card">
    <h2 style="color:#00F5D4">Duyzz Manager v1.3.0</h2>
    <p>Dark-Mode Cyber Aesthetic Starter</p>
  </div>
</body>
</html>
"""
        ),
        RemoteSnippet(
            title = "[Built-in] .github/workflows/build-apk.yml",
            code = """name: Build Android APK
on: [push, workflow_dispatch]
jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '17'
      - uses: gradle/actions/setup-gradle@v4
      - run: ./gradlew assembleDebug
"""
        )
    )

    fun show(context: Context, onInsertCode: ((String) -> Unit)? = null) {
        if (!RemoteConfigManager.currentFlags.enableSnippetVault) {
            Toast.makeText(context, "Fitur Snippet Vault sedang dinonaktifkan.", Toast.LENGTH_SHORT).show()
            return
        }

        val allSnippets = mutableListOf<RemoteSnippet>()
        for (rs: RemoteSnippet in RemoteConfigManager.remoteSnippets) {
            allSnippets.add(RemoteSnippet("[Admin] ${rs.title}", rs.code))
        }
        allSnippets.addAll(loadLocalSnippets(context))
        allSnippets.addAll(builtInSnippets())

        val titles: Array<String> = allSnippets.map { it.title }.toTypedArray()

        MaterialAlertDialogBuilder(context)
            .setTitle("Snippet & Template Vault (${allSnippets.size})")
            .setItems(titles) { _, which ->
                val chosen: RemoteSnippet = allSnippets[which]
                if (onInsertCode != null) {
                    onInsertCode(chosen.code)
                    Toast.makeText(context, "Snippet disisipkan ke editor.", Toast.LENGTH_SHORT).show()
                } else {
                    FileUtils.copyTextToClipboard(context, chosen.title, chosen.code)
                    Toast.makeText(context, "Snippet '${chosen.title}' disalin ke clipboard.", Toast.LENGTH_SHORT).show()
                }
            }
            .setPositiveButton("+ Simpan Snippet Lokal") { _, _ ->
                showAddLocalSnippetDialog(context, onInsertCode)
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun showAddLocalSnippetDialog(context: Context, onInsertCode: ((String) -> Unit)?) {
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 20, 40, 10)
        }
        val etTitle = EditText(context).apply {
            hint = "Judul snippet"
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(context, R.color.text_secondary))
        }
        val etCode = EditText(context).apply {
            hint = "Isi kode snippet..."
            minLines = 4
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(context, R.color.text_secondary))
        }
        layout.addView(etTitle)
        layout.addView(etCode)

        MaterialAlertDialogBuilder(context)
            .setTitle("Simpan Snippet Lokal")
            .setView(layout)
            .setPositiveButton("Simpan") { _, _ ->
                val title: String = etTitle.text.toString().trim()
                val code: String = etCode.text.toString()
                if (title.isNotEmpty() && code.isNotEmpty()) {
                    saveLocalSnippet(context, RemoteSnippet("[Lokal] $title", code))
                    Toast.makeText(context, "Snippet lokal disimpan.", Toast.LENGTH_SHORT).show()
                    show(context, onInsertCode)
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun loadLocalSnippets(context: Context): List<RemoteSnippet> {
        val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw: String = prefs.getString(KEY_LOCAL_SNIPPETS, "[]") ?: "[]"
        val out = mutableListOf<RemoteSnippet>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj: JSONObject? = arr.optJSONObject(i)
                if (obj != null) {
                    out.add(RemoteSnippet(obj.optString("title", ""), obj.optString("code", "")))
                }
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun saveLocalSnippet(context: Context, snippet: RemoteSnippet) {
        val list: MutableList<RemoteSnippet> = loadLocalSnippets(context).toMutableList()
        list.add(0, snippet)
        val arr = JSONArray()
        for (item: RemoteSnippet in list) {
            arr.put(JSONObject().put("title", item.title).put("code", item.code))
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LOCAL_SNIPPETS, arr.toString())
            .apply()
    }
}
