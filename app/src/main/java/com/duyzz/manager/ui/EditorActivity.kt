package com.duyzz.manager.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.database.Cursor
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.duyzz.manager.R
import com.duyzz.manager.databinding.ActivityEditorBinding
import com.duyzz.manager.engine.DiffUtils
import com.duyzz.manager.engine.LocalHttpServer
import com.duyzz.manager.utils.RemoteConfigManager
import android.widget.Button
import com.duyzz.manager.ui.editor.DuyzzColorScheme
import com.duyzz.manager.ui.editor.DuyzzLanguage
import com.duyzz.manager.utils.FileUtils
import com.duyzz.manager.utils.PrefsManager
import com.duyzz.manager.utils.TermuxHelper
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.rosemoe.sora.event.ContentChangeEvent
import io.github.rosemoe.sora.widget.EditorSearcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

class EditorActivity : AppCompatActivity() {

    private lateinit var binding: ActivityEditorBinding
    private lateinit var prefs: PrefsManager
    private var targetFile: File? = null
    private var contentUri: Uri? = null
    private var displayFileName: String = "untitled.txt"
    private var fileExtension: String = "txt"
    private var isModified: Boolean = false
    private var isLoading: Boolean = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityEditorBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PrefsManager(this)
        if (!resolveTargetFromIntent(intent)) {
            Toast.makeText(this, "File tidak dapat dibuka.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        setupEditor()
        setupToolbar()
        setupFindReplace()
        setupSymbolBar()
        setupBackHandler()
        loadContentAsync()
    }

    private fun resolveTargetFromIntent(launchIntent: Intent): Boolean {
        val extraPath: String? = launchIntent.getStringExtra(EXTRA_FILE_PATH)
        if (!extraPath.isNullOrBlank()) {
            val file = File(extraPath)
            if (file.exists() && file.isFile) {
                targetFile = file
                displayFileName = file.name
                fileExtension = file.extension.lowercase(Locale.ROOT)
                return true
            }
            return false
        }

        val dataUri: Uri? = launchIntent.data
        if (launchIntent.action == Intent.ACTION_VIEW && dataUri != null) {
            if (!RemoteConfigManager.currentFlags.enableExternalOpen) {
                Toast.makeText(this, "Fitur Buka Eksternal sedang dinonaktifkan.", Toast.LENGTH_SHORT).show()
                return false
            }
            if (dataUri.scheme == "file" && !dataUri.path.isNullOrBlank()) {
                val file = File(dataUri.path!!)
                if (file.exists() && file.isFile) {
                    targetFile = file
                    displayFileName = file.name
                    fileExtension = file.extension.lowercase(Locale.ROOT)
                    return true
                }
            }
            contentUri = dataUri
            displayFileName = queryDisplayName(dataUri)
            fileExtension = displayFileName.substringAfterLast('.', "txt").lowercase(Locale.ROOT)
            return true
        }
        return false
    }

    private fun queryDisplayName(uri: Uri): String {
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor: Cursor ->
                if (cursor.moveToFirst()) {
                    val idx: Int = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name: String? = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        } catch (_: Exception) {
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "document.txt" } ?: "document.txt"
    }

    private fun setupEditor() {
        binding.codeEditor.apply {
            colorScheme = DuyzzColorScheme()
            typefaceText = Typeface.MONOSPACE
            setTextSize(prefs.editorFontSize)
            isWordwrap = prefs.editorWordWrap
            isLineNumberEnabled = prefs.editorLineNumbers
            props.symbolPairAutoCompletion = true
            setEditorLanguage(DuyzzLanguage(fileExtension, prefs.editorAutoComplete))
            subscribeEvent(ContentChangeEvent::class.java) { _, _ ->
                if (!isLoading) {
                    isModified = true
                    updateHeader()
                }
            }
        }
        updateHeader()
    }

    private fun setupToolbar() {
        binding.btnEditorBack.setOnClickListener { handleExitAttempt() }
        binding.btnEditorSave.setOnClickListener { saveFileAsync(exitAfterSave = false) }
        binding.btnEditorUndo.setOnClickListener {
            if (binding.codeEditor.canUndo()) binding.codeEditor.undo()
        }
        binding.btnEditorRedo.setOnClickListener {
            if (binding.codeEditor.canRedo()) binding.codeEditor.redo()
        }
        binding.btnEditorFind.setOnClickListener {
            val show: Boolean = binding.findReplaceBar.visibility != View.VISIBLE
            binding.findReplaceBar.visibility = if (show) View.VISIBLE else View.GONE
            if (!show) {
                binding.codeEditor.searcher.stopSearch()
            } else {
                binding.etFindQuery.requestFocus()
            }
        }
        binding.btnEditorOverflow.setOnClickListener { anchor ->
            val popup = PopupMenu(this, anchor)
            popup.menuInflater.inflate(R.menu.menu_editor_overflow, popup.menu)
            popup.menu.findItem(R.id.editor_word_wrap)?.isChecked = prefs.editorWordWrap
            popup.setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    R.id.editor_live_preview -> {
                        showLivePreviewDialog()
                        true
                    }
                    R.id.editor_format_code -> {
                        formatCurrentCode()
                        true
                    }
                    R.id.editor_check_syntax -> {
                        checkSyntaxOnDemand()
                        true
                    }
                    R.id.editor_snippet_vault -> {
                        SnippetVaultDialog.show(this) { snippetCode: String ->
                            binding.codeEditor.insertText(snippetCode, snippetCode.length)
                        }
                        true
                    }
                    R.id.editor_minify_code -> {
                        minifyCurrentCode()
                        true
                    }
                    R.id.editor_color_picker -> {
                        showHexColorPickerDialog()
                        true
                    }
                    R.id.editor_diff_file -> {
                        showDiffPickerDialog()
                        true
                    }
                    R.id.editor_run_termux -> {
                        val file: File? = targetFile
                        if (file != null) {
                            TermuxHelper.runInTermux(this, file)
                        } else {
                            Toast.makeText(
                                this,
                                "Simpan file ke penyimpanan lokal terlebih dahulu untuk Run in Termux.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        true
                    }
                    R.id.editor_goto_line -> {
                        showGoToLineDialog()
                        true
                    }
                    R.id.editor_word_wrap -> {
                        val next: Boolean = !prefs.editorWordWrap
                        prefs.editorWordWrap = next
                        binding.codeEditor.isWordwrap = next
                        true
                    }
                    R.id.editor_font_plus -> {
                        val next: Float = (prefs.editorFontSize + 2f).coerceAtMost(24f)
                        prefs.editorFontSize = next
                        binding.codeEditor.setTextSize(next)
                        true
                    }
                    R.id.editor_font_minus -> {
                        val next: Float = (prefs.editorFontSize - 2f).coerceAtLeast(10f)
                        prefs.editorFontSize = next
                        binding.codeEditor.setTextSize(next)
                        true
                    }
                    else -> false
                }
            }
            popup.show()
        }
    }

    private fun checkSyntaxOnDemand() {
        val code: String = binding.codeEditor.text.toString()
        val msg: String = if (fileExtension == "json") {
            try {
                val trimmed: String = code.trim()
                if (trimmed.startsWith("[")) JSONArray(trimmed) else JSONObject(trimmed)
                "JSON valid — tidak ditemukan error syntax."
            } catch (e: Exception) {
                val rawErr: String = e.message ?: "JSON tidak valid"
                val m = Regex("character (\\d+)").find(rawErr)
                val offset: Int = m?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                var lineNum = 1
                var colNum = 1
                for (i in 0 until offset.coerceIn(0, code.length)) {
                    if (code[i] == '\n') { lineNum++; colNum = 1 } else { colNum++ }
                }
                "JSON Error di Baris $lineNum, Kolom $colNum:\n$rawErr"
            }
        } else {
            val stack = ArrayDeque<Triple<Char, Int, Int>>()
            var lineNum = 1
            var colNum = 1
            var err: String? = null
            for (ch: Char in code) {
                if (ch == '\n') { lineNum++; colNum = 1; continue }
                when (ch) {
                    '{', '[', '(' -> stack.addLast(Triple(ch, lineNum, colNum))
                    '}', ']', ')' -> {
                        if (stack.isEmpty()) {
                            err = "Baris $lineNum, Kolom $colNum: Kurung tutup '$ch' berlebih."
                            break
                        }
                        val top = stack.removeLast()
                        val expected: Char = when (top.first) { '{' -> '}'; '[' -> ']'; else -> ')' }
                        if (ch != expected) {
                            err = "Baris $lineNum, Kolom $colNum: Diharapkan '$expected', ditemukan '$ch'."
                            break
                        }
                    }
                }
                colNum++
            }
            if (err == null && stack.isNotEmpty()) {
                val top = stack.last()
                err = "Baris ${top.second}, Kolom ${top.third}: Kurung '${top.first}' belum ditutup."
            }
            err ?: "Syntax kurung & struktur valid."
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Hasil Cek Syntax")
            .setMessage(msg)
            .setPositiveButton(R.string.action_ok, null)
            .show()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun showLivePreviewDialog() {
        if (!RemoteConfigManager.currentFlags.enableLivePreview) {
            Toast.makeText(this, "Fitur Live Preview sedang dinonaktifkan.", Toast.LENGTH_SHORT).show()
            return
        }
        val rawCode: String = binding.codeEditor.text.toString()
        val htmlContent: String = if (fileExtension == "md") {
            renderMarkdownToHtml(rawCode)
        } else {
            rawCode
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#121212"))
        }
        val consoleView = TextView(this).apply {
            setBackgroundColor(Color.parseColor("#1C1C1E"))
            setTextColor(Color.parseColor("#10B981"))
            typeface = Typeface.MONOSPACE
            textSize = 11f
            setPadding(16, 10, 16, 10)
            text = "Console Log:"
        }
        val baseUrl: String? = targetFile?.parentFile?.absolutePath?.let { "file://$it/" }
        val webView = WebView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (380 * resources.displayMetrics.density).toInt()
            )
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(cm: ConsoleMessage): Boolean {
                    runOnUiThread {
                        consoleView.append("\n[${cm.messageLevel()}] L${cm.lineNumber()}: ${cm.message()}")
                    }
                    return true
                }
            }
            loadDataWithBaseURL(baseUrl, htmlContent, "text/html", "UTF-8", null)
        }
        var isDesktopMode = false
        val btnViewport = Button(this).apply {
            text = "Mode: Mobile (Tap -> Desktop)"
            isAllCaps = false
            textSize = 11f
            setOnClickListener {
                isDesktopMode = !isDesktopMode
                webView.settings.useWideViewPort = isDesktopMode
                webView.settings.loadWithOverviewMode = isDesktopMode
                webView.settings.userAgentString = if (isDesktopMode) {
                    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/120.0 Safari/537.36"
                } else {
                    null
                }
                text = if (isDesktopMode) "Mode: Desktop (Tap -> Mobile)" else "Mode: Mobile (Tap -> Desktop)"
                webView.reload()
            }
        }
        val currentLocalFile: File? = targetFile
        if (fileExtension == "html" && currentLocalFile != null && currentLocalFile.parentFile != null) {
            try {
                LocalHttpServer.start(currentLocalFile.parentFile!!, 8080)
                webView.loadUrl("http://127.0.0.1:8080/${currentLocalFile.name}")
            } catch (_: Exception) {
            }
        }
        container.addView(btnViewport)
        container.addView(webView)
        container.addView(consoleView)

        MaterialAlertDialogBuilder(this)
            .setTitle(if (fileExtension == "md") "Markdown Preview" else "HTML Live Preview")
            .setView(container)
            .setPositiveButton("Tutup", null)
            .show()
    }

    private fun renderMarkdownToHtml(md: String): String {
        val sb = StringBuilder()
        sb.append("<html><body style='background:#121212;color:#F2F2F7;font-family:sans-serif;padding:14px;line-height:1.5'>")
        for (line: String in md.lines()) {
            val escaped: String = line.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            when {
                escaped.startsWith("### ") -> sb.append("<h3>").append(escaped.removePrefix("### ")).append("</h3>")
                escaped.startsWith("## ") -> sb.append("<h2>").append(escaped.removePrefix("## ")).append("</h2>")
                escaped.startsWith("# ") -> sb.append("<h1>").append(escaped.removePrefix("# ")).append("</h1>")
                escaped.startsWith("- ") || escaped.startsWith("* ") ->
                    sb.append("<li>").append(escaped.substring(2)).append("</li>")
                escaped.isBlank() -> sb.append("<br/>")
                else -> {
                    val formatted: String = escaped
                        .replace(Regex("\\*\\*(.+?)\\*\\*"), "<b>$1</b>")
                        .replace(Regex("`(.+?)`"), "<code style='background:#262629;padding:2px 4px;border-radius:4px'>$1</code>")
                    sb.append("<p>").append(formatted).append("</p>")
                }
            }
        }
        sb.append("</body></html>")
        return sb.toString()
    }

    private fun formatCurrentCode() {
        try {
            val code: String = binding.codeEditor.text.toString()
            val tabSize: Int = prefs.editorTabSize
            val formatted: String = if (fileExtension == "json") {
                val trimmed: String = code.trim()
                if (trimmed.startsWith("[")) JSONArray(trimmed).toString(tabSize) else JSONObject(trimmed).toString(tabSize)
            } else {
                val indentUnit: String = " ".repeat(tabSize)
                val out = StringBuilder()
                var depth = 0
                for (rawLine: String in code.split('\n')) {
                    val trimmed: String = rawLine.trim()
                    if (trimmed.startsWith("}") || trimmed.startsWith("]") || trimmed.startsWith(")")) {
                        depth = (depth - 1).coerceAtLeast(0)
                    }
                    if (trimmed.isNotEmpty()) {
                        out.append(indentUnit.repeat(depth)).append(trimmed)
                    }
                    out.append('\n')
                    if (trimmed.endsWith("{") || trimmed.endsWith("[") || trimmed.endsWith("(")) {
                        depth++
                    }
                }
                out.toString().trimEnd('\n') + "\n"
            }
            binding.codeEditor.setText(formatted)
            isModified = true
            updateHeader()
            Toast.makeText(this, "Kode berhasil diformat.", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Gagal format kode: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
        }
    }

    private fun minifyCurrentCode() {
        try {
            val code: String = binding.codeEditor.text.toString()
            val minified: String = if (fileExtension == "json") {
                val trimmed: String = code.trim()
                if (trimmed.startsWith("[")) JSONArray(trimmed).toString() else JSONObject(trimmed).toString()
            } else {
                code.lines()
                    .map { line: String -> line.trim() }
                    .filter { line: String -> line.isNotEmpty() && !line.startsWith("//") }
                    .joinToString(" ")
            }
            binding.codeEditor.setText(minified)
            isModified = true
            updateHeader()
            Toast.makeText(this, "Kode berhasil di-minify.", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Gagal minify kode: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
        }
    }

    private fun showHexColorPickerDialog() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 24, 40, 16)
        }
        val preview = TextView(this).apply {
            gravity = Gravity.CENTER
            text = "#A855F7"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#A855F7"))
            setPadding(16, 24, 16, 24)
            textSize = 16f
        }
        val sbR = SeekBar(this).apply { max = 255; progress = 168 }
        val sbG = SeekBar(this).apply { max = 255; progress = 85 }
        val sbB = SeekBar(this).apply { max = 255; progress = 247 }

        fun updateColor() {
            val hex: String = String.format("#%02X%02X%02X", sbR.progress, sbG.progress, sbB.progress)
            preview.text = hex
            preview.setBackgroundColor(Color.rgb(sbR.progress, sbG.progress, sbB.progress))
        }

        val listener = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) = updateColor()
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        }
        sbR.setOnSeekBarChangeListener(listener)
        sbG.setOnSeekBarChangeListener(listener)
        sbB.setOnSeekBarChangeListener(listener)

        layout.addView(preview)
        layout.addView(TextView(this).apply { text = "Red"; setTextColor(Color.LTGRAY) })
        layout.addView(sbR)
        layout.addView(TextView(this).apply { text = "Green"; setTextColor(Color.LTGRAY) })
        layout.addView(sbG)
        layout.addView(TextView(this).apply { text = "Blue"; setTextColor(Color.LTGRAY) })
        layout.addView(sbB)

        MaterialAlertDialogBuilder(this)
            .setTitle("Inline Hex Color Picker")
            .setView(layout)
            .setPositiveButton("Sisipkan") { _, _ ->
                val hex: String = preview.text.toString()
                binding.codeEditor.insertText(hex, hex.length)
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun showDiffPickerDialog() {
        val currentFile: File = targetFile ?: run {
            Toast.makeText(this, "Diff hanya tersedia untuk file lokal.", Toast.LENGTH_SHORT).show()
            return
        }
        val siblings: List<File> = currentFile.parentFile
            ?.listFiles()
            ?.filter { it.isFile && it.absolutePath != currentFile.absolutePath }
            ?.sortedBy { it.name.lowercase() }
            ?: emptyList()
        if (siblings.isEmpty()) {
            Toast.makeText(this, "Tidak ada file lain di folder ini untuk dibandingkan.", Toast.LENGTH_SHORT).show()
            return
        }
        val names: Array<String> = siblings.map { it.name }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("Bandingkan '${currentFile.name}' dengan:")
            .setItems(names) { _, which ->
                val other: File = siblings[which]
                lifecycleScope.launch {
                    val diffText: String = DiffUtils.compareFiles(currentFile, other)
                    MaterialAlertDialogBuilder(this@EditorActivity)
                        .setTitle("Diff: ${currentFile.name} vs ${other.name}")
                        .setMessage(diffText)
                        .setPositiveButton(R.string.action_ok, null)
                        .show()
                }
            }
            .show()
    }

    private fun setupFindReplace() {
        fun triggerSearch() {
            val query: String = binding.etFindQuery.text.toString()
            if (query.isEmpty()) {
                binding.codeEditor.searcher.stopSearch()
                return
            }
            val ignoreCase: Boolean = !binding.cbCaseSensitive.isChecked
            binding.codeEditor.searcher.search(
                query,
                EditorSearcher.SearchOptions(ignoreCase, false)
            )
        }

        binding.etFindQuery.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = triggerSearch()
            override fun afterTextChanged(s: Editable?) = Unit
        })

        binding.cbCaseSensitive.setOnCheckedChangeListener { _, _ -> triggerSearch() }

        binding.btnFindPrev.setOnClickListener {
            if (binding.codeEditor.searcher.hasQuery()) binding.codeEditor.searcher.gotoPrevious()
        }
        binding.btnFindNext.setOnClickListener {
            if (binding.codeEditor.searcher.hasQuery()) binding.codeEditor.searcher.gotoNext()
        }
        binding.btnReplaceOne.setOnClickListener {
            if (binding.codeEditor.searcher.hasQuery()) {
                binding.codeEditor.searcher.replaceCurrentMatch(binding.etReplaceText.text.toString())
            }
        }
        binding.btnReplaceAll.setOnClickListener {
            if (binding.codeEditor.searcher.hasQuery()) {
                binding.codeEditor.searcher.replaceAll(binding.etReplaceText.text.toString())
            }
        }
        binding.btnCloseFind.setOnClickListener {
            binding.findReplaceBar.visibility = View.GONE
            binding.codeEditor.searcher.stopSearch()
        }
    }

    private fun setupSymbolBar() {
        val tabSpaces: String = " ".repeat(prefs.editorTabSize)
        val dq: String = 34.toChar().toString()
        val bs: String = 92.toChar().toString()
        val symbols: List<Pair<String, String>> = listOf(
            "Tab" to tabSpaces,
            "{" to "{}",
            "}" to "}",
            "(" to "()",
            ")" to ")",
            "[" to "[]",
            "]" to "]",
            ";" to ";",
            ":" to ":",
            "=" to "=",
            dq to "$dq$dq",
            "'" to "''",
            "/" to "/",
            bs to bs,
            "<" to "<",
            ">" to ">",
            "$" to "$",
            "_" to "_",
            "&" to "&",
            "|" to "|",
            "!" to "!"
        )
        val density: Float = resources.displayMetrics.density
        for ((label, value) in symbols) {
            val tv = TextView(this).apply {
                text = label
                textSize = 13f
                typeface = Typeface.MONOSPACE
                gravity = Gravity.CENTER
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                setBackgroundResource(R.drawable.bg_ext_badge)
                val hPad: Int = (10 * density).toInt()
                val vPad: Int = (4 * density).toInt()
                setPadding(hPad, vPad, hPad, vPad)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    (30 * density).toInt()
                ).apply {
                    marginEnd = (6 * density).toInt()
                }
                setOnClickListener {
                    val isPair: Boolean =
                        value == "{}" || value == "()" || value == "[]" || value == "$dq$dq" || value == "''"
                    val cursorOffset: Int = if (isPair) 1 else value.length
                    binding.codeEditor.insertText(value, cursorOffset)
                }
            }
            binding.symbolBarContainer.addView(tv)
        }
    }

    private fun setupBackHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleExitAttempt()
            }
        })
    }

    private fun handleExitAttempt() {
        if (!isModified) {
            finish()
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.unsaved_changes_title)
            .setMessage("File '$displayFileName' memiliki perubahan yang belum disimpan.")
            .setPositiveButton(R.string.save_and_exit) { _, _ -> saveFileAsync(exitAfterSave = true) }
            .setNegativeButton(R.string.discard_changes) { _, _ -> finish() }
            .setNeutralButton(R.string.action_cancel, null)
            .show()
    }

    private fun loadContentAsync() {
        lifecycleScope.launch {
            try {
                val content: String = withContext(Dispatchers.IO) {
                    val file: File? = targetFile
                    val uri: Uri? = contentUri
                    when {
                        file != null -> {
                            if (file.length() > MAX_EDITOR_FILE_BYTES) {
                                throw IllegalStateException("File terlalu besar untuk editor (> 5 MB).")
                            }
                            file.readText(Charsets.UTF_8)
                        }
                        uri != null -> {
                            contentResolver.openInputStream(uri)?.use { stream ->
                                val bytes: ByteArray = stream.readBytes()
                                if (bytes.size.toLong() > MAX_EDITOR_FILE_BYTES) {
                                    throw IllegalStateException("File terlalu besar untuk editor (> 5 MB).")
                                }
                                String(bytes, Charsets.UTF_8)
                            } ?: throw IllegalStateException("Stream file tidak dapat dibaca.")
                        }
                        else -> ""
                    }
                }
                isLoading = true
                binding.codeEditor.setText(content)
                isModified = false
                isLoading = false
                updateHeader()
            } catch (e: OutOfMemoryError) {
                Toast.makeText(this@EditorActivity, "Memori tidak cukup untuk membuka file.", Toast.LENGTH_LONG).show()
                finish()
            } catch (e: Exception) {
                Toast.makeText(this@EditorActivity, "Gagal membaca file: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                finish()
            }
        }
    }

    private fun saveFileAsync(exitAfterSave: Boolean) {
        val text: String = binding.codeEditor.text.toString()
        lifecycleScope.launch {
            try {
                val savedNote: String = withContext(Dispatchers.IO) {
                    val file: File? = targetFile
                    val uri: Uri? = contentUri
                    when {
                        file != null -> {
                            file.writeText(text, Charsets.UTF_8)
                            "File disimpan."
                        }
                        uri != null -> {
                            try {
                                contentResolver.openOutputStream(uri, "wt")?.use { out ->
                                    out.write(text.toByteArray(Charsets.UTF_8))
                                    out.flush()
                                } ?: throw IllegalStateException("URI read-only")
                                "File disimpan."
                            } catch (_: Exception) {
                                val outDir = File(FileUtils.getDefaultStorageRoot(), "DuyzzManager")
                                if (!outDir.exists()) outDir.mkdirs()
                                val localCopy = File(outDir, displayFileName)
                                localCopy.writeText(text, Charsets.UTF_8)
                                targetFile = localCopy
                                "Sumber read-only; disimpan ke ${localCopy.absolutePath}"
                            }
                        }
                        else -> "Tidak ada target file."
                    }
                }
                isModified = false
                updateHeader()
                Toast.makeText(this@EditorActivity, savedNote, Toast.LENGTH_SHORT).show()
                if (exitAfterSave) finish()
            } catch (e: Exception) {
                Toast.makeText(this@EditorActivity, "Gagal menyimpan: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showGoToLineDialog() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = "Nomor baris (1 - ${binding.codeEditor.lineCount})"
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(context, R.color.text_secondary))
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.editor_goto_line)
            .setView(input)
            .setPositiveButton("Lompat") { _, _ ->
                val line: Int? = input.text.toString().toIntOrNull()
                if (line != null && line in 1..binding.codeEditor.lineCount) {
                    binding.codeEditor.jumpToLine(line - 1)
                } else {
                    Toast.makeText(this, "Nomor baris tidak valid.", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun updateHeader() {
        val star: String = if (isModified) " *" else ""
        binding.tvEditorFileName.text = "$displayFileName$star"
        binding.tvEditorMeta.text = "UTF-8 • ${binding.codeEditor.lineCount} lines"
    }

    override fun onDestroy() {
        binding.codeEditor.release()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_FILE_PATH = "extra_file_path"
        private const val MAX_EDITOR_FILE_BYTES = 5L * 1024L * 1024L
    }
}
