package com.duyzz.manager.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.duyzz.manager.databinding.ActivityArchiveViewerBinding
import com.duyzz.manager.engine.ArchiveManager
import com.duyzz.manager.engine.ArchiveResult
import com.duyzz.manager.model.ArchiveEntryItem
import com.duyzz.manager.ui.adapter.ArchiveEntryAdapter
import com.duyzz.manager.utils.FileUtils
import kotlinx.coroutines.launch
import java.io.File

class ArchiveViewerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityArchiveViewerBinding
    private lateinit var archiveFile: File
    private var archivePassword: String? = null
    private var allEntries: List<ArchiveEntryItem> = emptyList()
    private var currentInternalDir: String = ""
    private lateinit var adapter: ArchiveEntryAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityArchiveViewerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val path = intent.getStringExtra(EXTRA_ARCHIVE_PATH)
        archivePassword = intent.getStringExtra(EXTRA_ARCHIVE_PASSWORD)
        if (path.isNullOrBlank()) {
            finish()
            return
        }
        archiveFile = File(path)
        binding.tvArchiveTitle.text = archiveFile.name

        adapter = ArchiveEntryAdapter(
            onEntryClick = { entry -> handleEntryClick(entry) },
            onExtractSingleClick = { entry -> extractSingleEntry(entry) }
        )
        binding.rvArchiveEntries.layoutManager = LinearLayoutManager(this)
        binding.rvArchiveEntries.adapter = adapter

        binding.btnArchiveBack.setOnClickListener { navigateUpOrFinish() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = navigateUpOrFinish()
        })

        loadEntries()
    }

    private fun loadEntries() {
        binding.pbArchiveLoading.visibility = View.VISIBLE
        binding.tvArchiveEmpty.visibility = View.GONE
        lifecycleScope.launch {
            try {
                allEntries = ArchiveManager.listEntries(archiveFile, archivePassword)
                binding.pbArchiveLoading.visibility = View.GONE
                renderCurrentFolder()
            } catch (e: Exception) {
                binding.pbArchiveLoading.visibility = View.GONE
                Toast.makeText(
                    this@ArchiveViewerActivity,
                    "Gagal membaca isi arsip: ${e.localizedMessage}",
                    Toast.LENGTH_LONG
                ).show()
                finish()
            }
        }
    }

    private fun renderCurrentFolder() {
        binding.tvArchivePath.text = if (currentInternalDir.isEmpty()) "/" else "/$currentInternalDir"
        val prefix = if (currentInternalDir.isEmpty()) "" else "$currentInternalDir/"
        val dirMap = LinkedHashMap<String, ArchiveEntryItem>()
        val files = mutableListOf<ArchiveEntryItem>()

        for (entry in allEntries) {
            if (!entry.fullPath.startsWith(prefix)) continue
            val remainder = entry.fullPath.removePrefix(prefix)
            if (remainder.isEmpty()) continue
            val slashIdx = remainder.indexOf('/')
            if (slashIdx == -1) {
                if (entry.isDirectory) {
                    dirMap[remainder] = entry
                } else {
                    files.add(entry)
                }
            } else {
                val subDirName = remainder.substring(0, slashIdx)
                val subDirFull = "$prefix$subDirName"
                if (subDirName !in dirMap) {
                    dirMap[subDirName] = ArchiveEntryItem(
                        fullPath = subDirFull,
                        displayName = subDirName,
                        isDirectory = true,
                        size = 0L
                    )
                }
            }
        }

        val sorted = dirMap.values.sortedBy { it.displayName.lowercase() } +
            files.sortedBy { it.displayName.lowercase() }
        adapter.submitList(sorted)
        binding.tvArchiveEmpty.visibility = if (sorted.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun handleEntryClick(entry: ArchiveEntryItem) {
        if (entry.isDirectory) {
            currentInternalDir = entry.fullPath
            renderCurrentFolder()
            return
        }
        if (FileUtils.isCodeFileName(entry.displayName)) {
            val previewFile = File(File(cacheDir, "archive_preview"), entry.displayName)
            lifecycleScope.launch {
                when (val res = ArchiveManager.extractSingleEntry(archiveFile, entry.fullPath, previewFile, archivePassword)) {
                    is ArchiveResult.Success -> {
                        startActivity(Intent(this@ArchiveViewerActivity, EditorActivity::class.java).apply {
                            putExtra(EditorActivity.EXTRA_FILE_PATH, previewFile.absolutePath)
                        })
                    }
                    is ArchiveResult.Error -> Toast.makeText(this@ArchiveViewerActivity, res.message, Toast.LENGTH_SHORT).show()
                    is ArchiveResult.PasswordRequired -> Toast.makeText(this@ArchiveViewerActivity, res.message, Toast.LENGTH_SHORT).show()
                    ArchiveResult.Cancelled -> Unit
                }
            }
        } else {
            extractSingleEntry(entry)
        }
    }

    private fun extractSingleEntry(entry: ArchiveEntryItem) {
        val parentDir = archiveFile.parentFile ?: filesDir
        val outFile = File(parentDir, entry.displayName)
        lifecycleScope.launch {
            when (val res = ArchiveManager.extractSingleEntry(archiveFile, entry.fullPath, outFile, archivePassword)) {
                is ArchiveResult.Success -> Toast.makeText(
                    this@ArchiveViewerActivity,
                    "Diekstrak ke: ${outFile.absolutePath}",
                    Toast.LENGTH_SHORT
                ).show()
                is ArchiveResult.Error -> Toast.makeText(this@ArchiveViewerActivity, res.message, Toast.LENGTH_LONG).show()
                is ArchiveResult.PasswordRequired -> Toast.makeText(this@ArchiveViewerActivity, res.message, Toast.LENGTH_SHORT).show()
                ArchiveResult.Cancelled -> Unit
            }
        }
    }

    private fun navigateUpOrFinish() {
        if (currentInternalDir.isEmpty()) {
            finish()
        } else {
            val idx = currentInternalDir.lastIndexOf('/')
            currentInternalDir = if (idx == -1) "" else currentInternalDir.substring(0, idx)
            renderCurrentFolder()
        }
    }

    companion object {
        const val EXTRA_ARCHIVE_PATH = "extra_archive_path"
        const val EXTRA_ARCHIVE_PASSWORD = "extra_archive_password"
    }
}
