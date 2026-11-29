package com.duyzz.manager.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.duyzz.manager.R
import com.duyzz.manager.databinding.ActivityAboutBinding

class AboutActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAboutBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAboutBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnAboutBack.setOnClickListener { finish() }

        binding.btnAboutGithub.setOnClickListener {
            openUrl(getString(R.string.github_url))
        }
        binding.btnAboutTelegram.setOnClickListener {
            openUrl(getString(R.string.telegram_url))
        }

        binding.tvOssCredits.text = buildString {
            appendLine("• Rosemoe Sora Editor (io.github.rosemoe:editor 0.24.4) — LGPL-2.1")
            appendLine("• Zip4j (net.lingala.zip4j:zip4j 2.11.6) — Apache 2.0")
            appendLine("• Apache Commons Compress (1.27.1) — Apache 2.0")
            appendLine("• XZ for Java (org.tukaani:xz 1.12) — 0BSD")
            appendLine("• Junrar (com.github.junrar:junrar 7.5.10) — UnRAR License")
            appendLine("• ZXing Core (com.google.zxing:core 3.5.3) — Apache 2.0")
            append("• AndroidX Biometric, Material Components & Kotlin Coroutines — Apache 2.0")
        }
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            Toast.makeText(this, "Tidak dapat membuka tautan: $url", Toast.LENGTH_SHORT).show()
        }
    }
}
