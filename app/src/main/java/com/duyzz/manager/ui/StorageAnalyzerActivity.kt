package com.duyzz.manager.ui

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.duyzz.manager.R
import com.duyzz.manager.databinding.ActivityStorageAnalyzerBinding
import com.duyzz.manager.utils.FileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class StorageAnalyzerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityStorageAnalyzerBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityStorageAnalyzerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnAnalyzerBack.setOnClickListener { finish() }

        val stats = FileUtils.getStorageInfo()
        binding.tvStorageSummary.text =
            "Total: ${FileUtils.formatSize(stats.totalBytes)}  •  Terpakai: ${FileUtils.formatSize(stats.usedBytes)}  •  Kosong: ${FileUtils.formatSize(stats.freeBytes)}"

        scanStorageAsync()
    }

    private fun scanStorageAsync() {
        binding.pbAnalyzer.visibility = View.VISIBLE
        lifecycleScope.launch {
            val result: Pair<List<Pair<File, Long>>, List<File>> = withContext(Dispatchers.IO) {
                val root: File = FileUtils.getDefaultStorageRoot()
                val folderSizes = mutableListOf<Pair<File, Long>>()
                val largeFiles = mutableListOf<File>()
                val thresholdBytes: Long = 50L * 1024L * 1024L

                val topChildren: Array<File> = root.listFiles() ?: emptyArray()
                for (child in topChildren) {
                    if (child.isDirectory) {
                        var dirTotal = 0L
                        val stack = ArrayDeque<File>()
                        stack.add(child)
                        while (stack.isNotEmpty()) {
                            val cur: File = stack.removeLast()
                            val entries: Array<File> = cur.listFiles() ?: continue
                            for (e in entries) {
                                if (e.isDirectory) {
                                    stack.add(e)
                                } else {
                                    val sz: Long = e.length()
                                    dirTotal += sz
                                    if (sz >= thresholdBytes) largeFiles.add(e)
                                }
                            }
                        }
                        folderSizes.add(child to dirTotal)
                    } else if (child.length() >= thresholdBytes) {
                        largeFiles.add(child)
                    }
                }
                folderSizes.sortedByDescending { it.second }.take(12) to
                    largeFiles.sortedByDescending { it.length() }.take(30)
            }

            binding.pbAnalyzer.visibility = View.GONE
            binding.largestFoldersContainer.removeAllViews()
            binding.largeFilesContainer.removeAllViews()

            for ((folder, size) in result.first) {
                binding.largestFoldersContainer.addView(buildRowView(folder.name, FileUtils.formatSize(size)))
            }
            if (result.second.isEmpty()) {
                binding.largeFilesContainer.addView(buildRowView("Tidak ada file > 50 MB ditemukan", ""))
            } else {
                for (file in result.second) {
                    binding.largeFilesContainer.addView(buildRowView(file.name, "${FileUtils.formatSize(file.length())} • ${file.parentFile?.name ?: ""}"))
                }
            }
        }
    }

    private fun buildRowView(title: String, subtitle: String): TextView {
        return TextView(this).apply {
            text = if (subtitle.isEmpty()) title else "$title\n$subtitle"
            textSize = 12f
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setBackgroundResource(R.drawable.bg_input_field)
            setPadding(24, 18, 24, 18)
        }
    }
}
