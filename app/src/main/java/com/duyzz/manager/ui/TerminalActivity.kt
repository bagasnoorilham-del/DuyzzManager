package com.duyzz.manager.ui

import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.duyzz.manager.R
import com.duyzz.manager.databinding.ActivityTerminalBinding
import com.duyzz.manager.utils.FileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class TerminalActivity : AppCompatActivity() {

    private lateinit var binding: ActivityTerminalBinding
    private lateinit var currentDir: File
    private val history: MutableList<String> = mutableListOf()
    private var historyIndex: Int = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityTerminalBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val startPath: String = intent.getStringExtra(EXTRA_START_DIR) ?: FileUtils.getDefaultStorageRoot().absolutePath
        currentDir = File(startPath).takeIf { it.exists() && it.isDirectory } ?: FileUtils.getDefaultStorageRoot()
        binding.tvTermCwd.text = currentDir.absolutePath
        binding.tvTermOutput.text = "Duyzz Mini Terminal v1.1.0\nWorkdir: ${currentDir.absolutePath}\n"

        binding.btnTermBack.setOnClickListener { finish() }
        binding.btnTermClear.setOnClickListener { binding.tvTermOutput.text = "" }
        binding.btnTermRun.setOnClickListener { submitCommand() }
        binding.etTermCommand.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND || actionId == EditorInfo.IME_ACTION_DONE) {
                submitCommand()
                true
            } else {
                false
            }
        }

        setupAccessoryBar()

        val autoCmd: String? = intent.getStringExtra(EXTRA_AUTO_CMD)
        if (!autoCmd.isNullOrBlank()) {
            executeShellCommand(autoCmd)
        }
    }

    private fun setupAccessoryBar() {
        val keys: List<String> = listOf("ESC", "CTRL", "ALT", "TAB", "|", "/", "-", "↑", "↓")
        val density: Float = resources.displayMetrics.density
        for (key in keys) {
            val tv = TextView(this).apply {
                text = key
                textSize = 12f
                typeface = Typeface.MONOSPACE
                gravity = Gravity.CENTER
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                setBackgroundResource(R.drawable.bg_ext_badge)
                setPadding((10 * density).toInt(), (4 * density).toInt(), (10 * density).toInt(), (4 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    (30 * density).toInt()
                ).apply { marginEnd = (6 * density).toInt() }
                setOnClickListener {
                    when (key) {
                        "ESC" -> binding.etTermCommand.setText("")
                        "CTRL" -> binding.etTermCommand.append(" ")
                        "ALT" -> binding.etTermCommand.append(" --")
                        "TAB" -> binding.etTermCommand.append("  ")
                        "↑" -> {
                            if (history.isNotEmpty()) {
                                historyIndex = (historyIndex - 1).coerceAtLeast(0)
                                binding.etTermCommand.setText(history[historyIndex])
                                binding.etTermCommand.setSelection(binding.etTermCommand.text.length)
                            }
                        }
                        "↓" -> {
                            if (history.isNotEmpty()) {
                                historyIndex = (historyIndex + 1).coerceAtMost(history.lastIndex)
                                binding.etTermCommand.setText(history[historyIndex])
                                binding.etTermCommand.setSelection(binding.etTermCommand.text.length)
                            }
                        }
                        else -> binding.etTermCommand.append(key)
                    }
                }
            }
            binding.termAccessoryBar.addView(tv)
        }
    }

    private fun submitCommand() {
        val cmd: String = binding.etTermCommand.text.toString().trim()
        if (cmd.isEmpty()) return
        history.add(cmd)
        historyIndex = history.size
        binding.etTermCommand.setText("")
        executeShellCommand(cmd)
    }

    private fun executeShellCommand(cmd: String) {
        appendOutput("\n$ $cmd\n")
        if (cmd == "clear") {
            binding.tvTermOutput.text = ""
            return
        }
        if (cmd.startsWith("cd ")) {
            val targetPath: String = cmd.removePrefix("cd ").trim()
            val candidate: File = if (targetPath.startsWith("/")) File(targetPath) else File(currentDir, targetPath)
            val resolved: File = candidate.canonicalFile
            if (resolved.exists() && resolved.isDirectory) {
                currentDir = resolved
                binding.tvTermCwd.text = currentDir.absolutePath
                appendOutput("-> ${currentDir.absolutePath}\n")
            } else {
                appendOutput("cd: direktori tidak ditemukan: $targetPath\n")
            }
            return
        }

        lifecycleScope.launch {
            val resultText: String = withContext(Dispatchers.IO) {
                try {
                    val process: Process = ProcessBuilder("sh", "-c", cmd)
                        .directory(currentDir)
                        .redirectErrorStream(true)
                        .start()
                    val output: String = process.inputStream.bufferedReader().use { it.readText() }
                    val exitCode: Int = process.waitFor()
                    if (output.isBlank()) "[exit $exitCode]" else "$output\n[exit $exitCode]"
                } catch (e: Exception) {
                    "Error: ${e.localizedMessage}"
                }
            }
            appendOutput("$resultText\n")
        }
    }

    private fun appendOutput(text: String) {
        binding.tvTermOutput.append(text)
        binding.termScrollView.post {
            binding.termScrollView.fullScroll(View.FOCUS_DOWN)
        }
    }

    companion object {
        const val EXTRA_START_DIR = "extra_start_dir"
        const val EXTRA_AUTO_CMD = "extra_auto_cmd"
    }
}
