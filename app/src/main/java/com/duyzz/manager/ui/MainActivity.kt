package com.duyzz.manager.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.GravityCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.duyzz.manager.R
import com.duyzz.manager.databinding.ActivityMainBinding
import com.duyzz.manager.databinding.BottomSheetArchiveBinding
import com.duyzz.manager.databinding.BottomSheetNewBinding
import com.duyzz.manager.databinding.DialogCompressBinding
import com.duyzz.manager.databinding.DialogConflictBinding
import com.duyzz.manager.databinding.DialogNewItemBinding
import com.duyzz.manager.databinding.DialogProgressBinding
import com.duyzz.manager.databinding.DialogSortBinding
import com.duyzz.manager.databinding.PaneFileManagerBinding
import com.duyzz.manager.engine.ApkInfoReport
import com.duyzz.manager.engine.ApkTools
import com.duyzz.manager.engine.ArchiveManager
import com.duyzz.manager.engine.ArchiveResult
import com.duyzz.manager.engine.ConflictAction
import com.duyzz.manager.engine.ConflictDecision
import com.duyzz.manager.engine.DiffUtils
import com.duyzz.manager.engine.FileOperations
import com.duyzz.manager.engine.InstalledAppItem
import com.duyzz.manager.engine.LocalHttpServer
import com.duyzz.manager.engine.OperationResult
import com.duyzz.manager.engine.ProjectScaffolder
import com.duyzz.manager.engine.ProjectTemplate
import com.duyzz.manager.engine.ZipCompressionMode
import com.duyzz.manager.model.ClipboardMode
import com.duyzz.manager.model.ClipboardState
import com.duyzz.manager.model.FileItem
import com.duyzz.manager.model.SortOption
import com.duyzz.manager.ui.adapter.BreadcrumbAdapter
import com.duyzz.manager.ui.adapter.FileAdapter
import com.duyzz.manager.utils.ChecksumUtils
import com.duyzz.manager.utils.FileUtils
import com.duyzz.manager.utils.PrefsManager
import com.duyzz.manager.utils.AdminSecurityManager
import com.duyzz.manager.utils.RemoteConfigManager
import com.duyzz.manager.utils.RemoteConfigUiUpdate
import android.graphics.Color
import com.duyzz.manager.utils.StoragePermissionHelper
import com.duyzz.manager.utils.TermuxHelper
import com.duyzz.manager.utils.ThemeHelper
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: PrefsManager
    private val storageRoot: File by lazy { FileUtils.getDefaultStorageRoot() }

    private val dirCache: HashMap<String, List<FileItem>> = HashMap()
    private val scrollStates: HashMap<String, Parcelable> = HashMap()
    private var appUnlocked: Boolean = false
    private var secretTapCount: Int = 0
    private var lastSecretTapMs: Long = 0L

    private inner class PaneController(
        val id: Int,
        val viewBinding: PaneFileManagerBinding,
        var currentDir: File
    ) {
        val fileAdapter: FileAdapter = FileAdapter(
            onItemClick = { item: FileItem -> onFileItemClick(this, item) },
            onItemLongClick = { item: FileItem ->
                setActivePane(this)
                fileAdapter.toggleSelection(item)
                updateSelectionUi()
            },
            onIconClick = { item: FileItem ->
                setActivePane(this)
                fileAdapter.toggleSelection(item)
                updateSelectionUi()
            }
        )

        val breadcrumbAdapter: BreadcrumbAdapter = BreadcrumbAdapter(
            onSegmentClick = { dir: File ->
                setActivePane(this)
                navigateTo(this, dir)
            },
            onSegmentLongClick = { dir: File ->
                FileUtils.copyTextToClipboard(this@MainActivity, "Path", dir.absolutePath)
                Toast.makeText(this@MainActivity, "Path disalin: ${dir.absolutePath}", Toast.LENGTH_SHORT).show()
            }
        )

        var allLoadedItems: List<FileItem> = emptyList()
        var folderCount: Int = 0
        var fileCount: Int = 0
        var loadJob: Job? = null
    }

    private lateinit var primaryPane: PaneController
    private lateinit var secondaryPane: PaneController
    private lateinit var activePane: PaneController

    private var isDualPane: Boolean = false
    private var clipboardState: ClipboardState? = null
    private var searchJob: Job? = null

    private val manageStorageLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        checkPermissionAndInit()
    }

    private val legacyPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        checkPermissionAndInit()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PrefsManager(this)
        primaryPane = PaneController(0, binding.panePrimary, storageRoot)
        secondaryPane = PaneController(1, binding.paneSecondary, storageRoot)
        activePane = primaryPane

        setupPaneViews(primaryPane)
        setupPaneViews(secondaryPane)
        setupDrawer()
        setupTopBar()
        setupGitQuickBar()
        setupSearchBar()
        setupSelectionBar()
        setupBottomActions()
        setupFabs()
        setupBackNavigation()
        setupSecretAdminGesture()
        RemoteConfigManager.check(this, lifecycleScope) { ui: RemoteConfigUiUpdate ->
            applyRemoteConfigUi(ui)
        }

        binding.btnGrantPermission.setOnClickListener {
            StoragePermissionHelper.requestPermission(
                this,
                manageStorageLauncher,
                legacyPermissionLauncher
            )
        }

        if (prefs.appLockEnabled && !appUnlocked) {
            AppLockDialog.authenticate(
                activity = this,
                title = "Buka Kunci Duyzz Manager",
                onSuccess = {
                    appUnlocked = true
                    checkPermissionAndInit()
                },
                onCancel = { finish() }
            )
        } else {
            appUnlocked = true
            checkPermissionAndInit()
        }
    }

    override fun onResume() {
        super.onResume()
        applyAccentAndLayoutPrefs()
        refreshBookmarksDrawer()
        if (appUnlocked && StoragePermissionHelper.hasStoragePermission(this)) {
            if (binding.layoutPermission.visibility == View.VISIBLE) {
                checkPermissionAndInit()
            } else {
                refreshAllVisiblePanes(forceRefresh = false)
            }
        }
    }

    private fun applyAccentAndLayoutPrefs() {
        val accent: Int = ThemeHelper.getAccentColor(this)
        binding.fabAdd.backgroundTintList = ColorStateList.valueOf(accent)
        binding.fabPaste.backgroundTintList = ColorStateList.valueOf(accent)
        binding.tvDrawerVersion.setTextColor(accent)
        primaryPane.viewBinding.paneActiveIndicator.setBackgroundColor(accent)
        secondaryPane.viewBinding.paneActiveIndicator.setBackgroundColor(accent)

        val grid: Boolean = prefs.isGridMode
        listOf(primaryPane, secondaryPane).forEach { pane ->
            if (pane.fileAdapter.isGridMode != grid) {
                pane.fileAdapter.isGridMode = grid
                pane.viewBinding.rvFiles.layoutManager = if (grid) {
                    GridLayoutManager(this, 3)
                } else {
                    LinearLayoutManager(this)
                }
                pane.viewBinding.rvFiles.adapter = pane.fileAdapter
            }
        }
    }

    private fun checkPermissionAndInit() {
        if (StoragePermissionHelper.hasStoragePermission(this)) {
            binding.layoutPermission.visibility = View.GONE
            binding.panesContainer.visibility = View.VISIBLE
            updateFabVisibility()
            loadPaneDirectory(primaryPane, forceRefresh = false)
            if (isDualPane) loadPaneDirectory(secondaryPane, forceRefresh = false)
            updatePaneHighlights()
        } else {
            binding.layoutPermission.visibility = View.VISIBLE
            binding.panesContainer.visibility = View.GONE
            binding.fabAdd.visibility = View.GONE
            binding.clipboardFabContainer.visibility = View.GONE
            binding.tvSubtitle.text = "Izin penyimpanan belum aktif"
        }
    }

    private fun setupPaneViews(pane: PaneController) {
        val grid: Boolean = prefs.isGridMode
        pane.fileAdapter.isGridMode = grid
        pane.viewBinding.rvFiles.layoutManager = if (grid) {
            GridLayoutManager(this, 3)
        } else {
            LinearLayoutManager(this)
        }
        pane.viewBinding.rvFiles.adapter = pane.fileAdapter

        pane.viewBinding.rvBreadcrumb.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        pane.viewBinding.rvBreadcrumb.adapter = pane.breadcrumbAdapter

        // Refresh spinner ONLY runs when user manually pulls to refresh
        pane.viewBinding.swipeRefresh.setOnRefreshListener {
            dirCache.remove(pane.currentDir.absolutePath)
            loadPaneDirectory(pane, forceRefresh = true)
        }

        pane.viewBinding.paneRoot.setOnClickListener { setActivePane(pane) }
        pane.viewBinding.rvFiles.setOnTouchListener { _, _ ->
            if (activePane !== pane) setActivePane(pane)
            false
        }
    }

    private fun setupDrawer() {
        binding.btnDrawerMenu.setOnClickListener {
            binding.drawerLayout.openDrawer(GravityCompat.START)
        }
        binding.navSnippetVault.setOnClickListener {
            binding.drawerLayout.closeDrawer(GravityCompat.START)
            SnippetVaultDialog.show(this)
        }
        binding.navDevTools.setOnClickListener {
            binding.drawerLayout.closeDrawer(GravityCompat.START)
            startActivity(Intent(this, DevToolsActivity::class.java))
        }
        binding.navTerminal.setOnClickListener {
            binding.drawerLayout.closeDrawer(GravityCompat.START)
            startActivity(Intent(this, TerminalActivity::class.java).apply {
                putExtra(TerminalActivity.EXTRA_START_DIR, activePane.currentDir.absolutePath)
            })
        }
        binding.navWifiServer.setOnClickListener {
            binding.drawerLayout.closeDrawer(GravityCompat.START)
            showWifiServerDialog()
        }
        binding.navStorageAnalyzer.setOnClickListener {
            binding.drawerLayout.closeDrawer(GravityCompat.START)
            startActivity(Intent(this, StorageAnalyzerActivity::class.java))
        }
        binding.navAppBackup.setOnClickListener {
            binding.drawerLayout.closeDrawer(GravityCompat.START)
            showAppBackupDialog()
        }
        binding.navClipboardHistory.setOnClickListener {
            binding.drawerLayout.closeDrawer(GravityCompat.START)
            showClipboardHistoryDialog()
        }
        binding.navSettings.setOnClickListener {
            binding.drawerLayout.closeDrawer(GravityCompat.START)
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        binding.navAbout.setOnClickListener {
            binding.drawerLayout.closeDrawer(GravityCompat.START)
            startActivity(Intent(this, AboutActivity::class.java))
        }
        refreshBookmarksDrawer()
    }

    private fun refreshBookmarksDrawer() {
        binding.bookmarksContainer.removeAllViews()
        val bookmarks: List<String> = prefs.getBookmarks()
        if (bookmarks.isEmpty()) {
            val emptyTv = TextView(this).apply {
                text = "Belum ada bookmark"
                textSize = 12f
                setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                setPadding(8, 8, 8, 8)
            }
            binding.bookmarksContainer.addView(emptyTv)
            return
        }
        for (path in bookmarks) {
            val f = File(path)
            val tv = TextView(this).apply {
                text = "★ ${f.name.ifEmpty { path }}"
                textSize = 13f
                setTextColor(ContextCompat.getColor(context, R.color.folder_tint))
                setPadding(8, 14, 8, 14)
                setOnClickListener {
                    binding.drawerLayout.closeDrawer(GravityCompat.START)
                    navigateTo(activePane, f)
                }
                setOnLongClickListener {
                    prefs.removeBookmark(path)
                    refreshBookmarksDrawer()
                    Toast.makeText(this@MainActivity, "Bookmark dihapus.", Toast.LENGTH_SHORT).show()
                    true
                }
            }
            binding.bookmarksContainer.addView(tv)
        }
    }

    private fun setupGitQuickBar() {
        fun runGit(cmd: String) {
            startActivity(Intent(this, TerminalActivity::class.java).apply {
                putExtra(TerminalActivity.EXTRA_START_DIR, activePane.currentDir.absolutePath)
                putExtra(TerminalActivity.EXTRA_AUTO_CMD, cmd)
            })
        }
        binding.btnGitStatus.setOnClickListener { runGit("git status") }
        binding.btnGitAdd.setOnClickListener { runGit("git add .") }
        binding.btnGitPull.setOnClickListener { runGit("git pull") }
        binding.btnGitPush.setOnClickListener { runGit("git push") }
        binding.btnGitCommit.setOnClickListener {
            val input = EditText(this).apply {
                hint = "Pesan commit…"
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                setHintTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            }
            MaterialAlertDialogBuilder(this)
                .setTitle("Git Commit")
                .setView(input)
                .setPositiveButton("Commit") { _, _ ->
                    val msg: String = input.text.toString().trim().replace(34.toChar(), 39.toChar())
                    if (msg.isNotEmpty()) runGit("git commit -m '$msg'")
                }
                .setNegativeButton(R.string.action_cancel, null)
                .show()
        }
    }

    private fun updateGitBarVisibility() {
        val hasGit: Boolean = File(activePane.currentDir, ".git").exists()
        binding.gitQuickBar.visibility = if (hasGit) View.VISIBLE else View.GONE
    }

    private fun setActivePane(pane: PaneController) {
        if (activePane !== pane) {
            activePane.fileAdapter.clearSelection()
            activePane = pane
            updatePaneHighlights()
            updateHeaderSubtitle()
            updateGitBarVisibility()
            updateSelectionUi()
        }
    }

    private fun updatePaneHighlights() {
        if (!isDualPane) {
            primaryPane.viewBinding.paneActiveIndicator.visibility = View.INVISIBLE
            primaryPane.viewBinding.paneRoot.setBackgroundColor(ContextCompat.getColor(this, R.color.bg_primary))
            return
        }
        listOf(primaryPane, secondaryPane).forEach { pane ->
            val isActive: Boolean = pane === activePane
            pane.viewBinding.paneActiveIndicator.visibility = if (isActive) View.VISIBLE else View.INVISIBLE
            pane.viewBinding.paneRoot.setBackgroundResource(
                if (isActive) R.drawable.bg_pane_active else R.drawable.bg_pane_inactive
            )
        }
    }

    private fun setupTopBar() {
        binding.btnSearch.setOnClickListener {
            binding.topAppBar.visibility = View.GONE
            binding.searchBar.visibility = View.VISIBLE
            binding.etSearch.requestFocus()
        }

        binding.btnSort.setOnClickListener { showSortDialog() }

        binding.btnDualPane.setOnClickListener {
            isDualPane = !isDualPane
            binding.dualPaneDivider.visibility = if (isDualPane) View.VISIBLE else View.GONE
            binding.paneSecondary.paneRoot.visibility = if (isDualPane) View.VISIBLE else View.GONE
            if (isDualPane) {
                loadPaneDirectory(secondaryPane, forceRefresh = false)
            } else {
                activePane = primaryPane
                secondaryPane.fileAdapter.clearSelection()
            }
            updatePaneHighlights()
            updateHeaderSubtitle()
            updateGitBarVisibility()
            updateSelectionUi()
        }

        binding.btnOverflow.setOnClickListener { anchor ->
            val popup = PopupMenu(this, anchor)
            popup.menuInflater.inflate(R.menu.menu_main_overflow, popup.menu)
            popup.menu.findItem(R.id.action_hidden_files)?.isChecked = prefs.showHiddenFiles
            popup.setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    R.id.action_hidden_files -> {
                        prefs.showHiddenFiles = !prefs.showHiddenFiles
                        dirCache.clear()
                        refreshAllVisiblePanes(forceRefresh = true)
                        true
                    }
                    R.id.action_jump_path -> {
                        showJumpToPathDialog()
                        true
                    }
                    R.id.action_add_bookmark -> {
                        prefs.addBookmark(activePane.currentDir.absolutePath)
                        refreshBookmarksDrawer()
                        Toast.makeText(this, "Ditambahkan ke Bookmarks.", Toast.LENGTH_SHORT).show()
                        true
                    }
                    R.id.action_system_info -> {
                        showSystemInfoDialog()
                        true
                    }
                    R.id.action_settings -> {
                        startActivity(Intent(this, SettingsActivity::class.java))
                        true
                    }
                    R.id.action_about -> {
                        startActivity(Intent(this, AboutActivity::class.java))
                        true
                    }
                    else -> false
                }
            }
            popup.show()
        }
    }

    private fun setupSearchBar() {
        binding.btnCloseSearch.setOnClickListener { closeSearch() }
        binding.btnClearSearch.setOnClickListener { binding.etSearch.setText("") }
        binding.cbRecursive.setOnCheckedChangeListener { _, _ -> runSearch() }
        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = runSearch()
            override fun afterTextChanged(s: Editable?) = Unit
        })
    }

    private fun closeSearch() {
        searchJob?.cancel()
        binding.etSearch.setText("")
        binding.searchBar.visibility = View.GONE
        binding.topAppBar.visibility = View.VISIBLE
        activePane.fileAdapter.submitList(activePane.allLoadedItems)
        activePane.viewBinding.tvEmpty.visibility =
            if (activePane.allLoadedItems.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun runSearch() {
        val query: String = binding.etSearch.text.toString().trim()
        searchJob?.cancel()
        if (query.isEmpty()) {
            activePane.fileAdapter.submitList(activePane.allLoadedItems)
            activePane.viewBinding.tvEmpty.text = getString(R.string.empty_folder)
            activePane.viewBinding.tvEmpty.visibility =
                if (activePane.allLoadedItems.isEmpty()) View.VISIBLE else View.GONE
            return
        }
        val recursive: Boolean = binding.cbRecursive.isChecked
        val baseDir: File = activePane.currentDir
        val showHidden: Boolean = prefs.showHiddenFiles

        searchJob = lifecycleScope.launch {
            val results: List<FileItem> = withContext(Dispatchers.IO) {
                if (!recursive) {
                    activePane.allLoadedItems.filter { it.name.contains(query, ignoreCase = true) }
                } else {
                    val found = mutableListOf<FileItem>()
                    val stack = ArrayDeque<File>()
                    stack.add(baseDir)
                    while (stack.isNotEmpty() && found.size < 500) {
                        val dir: File = stack.removeLast()
                        val children: Array<File> = dir.listFiles() ?: continue
                        for (child in children) {
                            if (!showHidden && child.name.startsWith(".")) continue
                            if (child.name.contains(query, ignoreCase = true)) {
                                found.add(toFileItem(child, showHidden))
                            }
                            if (child.isDirectory) stack.add(child)
                        }
                    }
                    sortItems(found)
                }
            }
            activePane.fileAdapter.submitList(results)
            activePane.viewBinding.tvEmpty.text = getString(R.string.no_search_results)
            activePane.viewBinding.tvEmpty.visibility = if (results.isEmpty()) View.VISIBLE else View.GONE
        }
    }

    private fun setupSelectionBar() {
        binding.btnCloseSelection.setOnClickListener {
            activePane.fileAdapter.clearSelection()
            updateSelectionUi()
        }
        binding.btnSelectAll.setOnClickListener {
            activePane.fileAdapter.selectAll()
            updateSelectionUi()
        }
        binding.btnInvertSelection.setOnClickListener {
            activePane.fileAdapter.invertSelection()
            updateSelectionUi()
        }
    }

    private fun setupBottomActions() {
        binding.btnActionCopy.setOnClickListener {
            val selected: List<File> = activePane.fileAdapter.getSelectedItems().map { it.file }
            if (selected.isNotEmpty()) {
                clipboardState = ClipboardState(selected, ClipboardMode.COPY)
                activePane.fileAdapter.clearSelection()
                updateSelectionUi()
                updateFabVisibility()
                Toast.makeText(this, "${selected.size} item siap disalin.", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnActionCut.setOnClickListener {
            val selected: List<File> = activePane.fileAdapter.getSelectedItems().map { it.file }
            if (selected.isNotEmpty()) {
                clipboardState = ClipboardState(selected, ClipboardMode.CUT)
                activePane.fileAdapter.clearSelection()
                updateSelectionUi()
                updateFabVisibility()
                Toast.makeText(this, "${selected.size} item siap dipindahkan.", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnActionCompress.setOnClickListener {
            if (!RemoteConfigManager.currentFlags.enableZipTools) {
                Toast.makeText(this, "Fitur ZIP Tools sedang dinonaktifkan.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val selected: List<File> = activePane.fileAdapter.getSelectedItems().map { it.file }
            if (selected.isNotEmpty()) showCompressDialog(selected)
        }

        binding.btnActionRename.setOnClickListener {
            val selected: List<FileItem> = activePane.fileAdapter.getSelectedItems()
            if (selected.size == 1) {
                showRenameDialog(selected.first().file)
            } else if (selected.size > 1) {
                showBatchRenameDialog(selected.map { it.file })
            }
        }

        binding.btnActionDelete.setOnClickListener {
            val selected: List<File> = activePane.fileAdapter.getSelectedItems().map { it.file }
            if (selected.isNotEmpty()) {
                if (prefs.confirmDelete) confirmDelete(selected) else executeDeleteNow(selected)
            }
        }

        binding.btnActionMore.setOnClickListener { anchor ->
            val selected: List<File> = activePane.fileAdapter.getSelectedItems().map { it.file }
            if (selected.isEmpty()) return@setOnClickListener
            val popup = PopupMenu(this, anchor)
            popup.menuInflater.inflate(R.menu.menu_selection_more, popup.menu)
            popup.setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    R.id.action_properties -> {
                        PropertiesDialog.show(this, lifecycleScope, selected.first())
                        true
                    }
                    R.id.action_share -> {
                        FileUtils.shareFiles(this, selected)
                        true
                    }
                    R.id.action_batch_rename -> {
                        showBatchRenameDialog(selected)
                        true
                    }
                    R.id.action_diff_compare -> {
                        if (selected.size == 2 && selected[0].isFile && selected[1].isFile) {
                            lifecycleScope.launch {
                                val diff: String = DiffUtils.compareFiles(selected[0], selected[1])
                                MaterialAlertDialogBuilder(this@MainActivity)
                                    .setTitle("Diff: ${selected[0].name} vs ${selected[1].name}")
                                    .setMessage(diff)
                                    .setPositiveButton(R.string.action_ok, null)
                                    .show()
                            }
                        } else {
                            Toast.makeText(this, "Pilih tepat 2 file untuk dibandingkan.", Toast.LENGTH_SHORT).show()
                        }
                        true
                    }
                    R.id.action_run_termux -> {
                        val first: File = selected.first()
                        if (TermuxHelper.isRunnableScript(first)) {
                            TermuxHelper.runInTermux(this, first)
                        } else {
                            Toast.makeText(this, "Run in Termux mendukung file .js, .py, atau .sh.", Toast.LENGTH_SHORT).show()
                        }
                        true
                    }
                    R.id.action_lock_folder -> {
                        val first: File = selected.first()
                        if (first.isDirectory) {
                            val locked: Boolean = prefs.toggleFolderLock(first.absolutePath)
                            Toast.makeText(
                                this,
                                if (locked) "Folder '${first.name}' dikunci." else "Kunci folder '${first.name}' dibuka.",
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            Toast.makeText(this, "Pilih folder untuk mengunci.", Toast.LENGTH_SHORT).show()
                        }
                        true
                    }
                    R.id.action_md5 -> {
                        showQuickChecksum(selected.first(), "MD5")
                        true
                    }
                    R.id.action_sha256 -> {
                        showQuickChecksum(selected.first(), "SHA-256")
                        true
                    }
                    else -> false
                }
            }
            popup.show()
        }
    }

    private fun setupFabs() {
        binding.fabAdd.setOnClickListener { showNewItemBottomSheet() }
        binding.fabPaste.setOnClickListener { executePaste() }
        binding.fabCancelClipboard.setOnClickListener {
            clipboardState = null
            updateFabVisibility()
        }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    binding.drawerLayout.isDrawerOpen(GravityCompat.START) ->
                        binding.drawerLayout.closeDrawer(GravityCompat.START)
                    binding.searchBar.visibility == View.VISIBLE -> closeSearch()
                    activePane.fileAdapter.isSelectionMode() -> {
                        activePane.fileAdapter.clearSelection()
                        updateSelectionUi()
                    }
                    activePane.currentDir.absolutePath != storageRoot.absolutePath &&
                        activePane.currentDir.parentFile != null -> {
                        navigateTo(activePane, activePane.currentDir.parentFile!!)
                    }
                    else -> finish()
                }
            }
        })
    }

    private fun updateSelectionUi() {
        val count: Int = activePane.fileAdapter.getSelectedCount()
        val selecting: Boolean = count > 0
        binding.selectionBar.visibility = if (selecting) View.VISIBLE else View.GONE
        binding.bottomActionBar.visibility = if (selecting) View.VISIBLE else View.GONE
        if (selecting) {
            binding.topAppBar.visibility = View.GONE
            binding.searchBar.visibility = View.GONE
            binding.tvSelectionCount.text = "$count dipilih"
        } else {
            if (binding.searchBar.visibility != View.VISIBLE) {
                binding.topAppBar.visibility = View.VISIBLE
            }
        }
        updateFabVisibility()
    }

    private fun updateFabVisibility() {
        if (!StoragePermissionHelper.hasStoragePermission(this)) {
            binding.fabAdd.visibility = View.GONE
            binding.clipboardFabContainer.visibility = View.GONE
            return
        }
        val selecting: Boolean = activePane.fileAdapter.isSelectionMode()
        val clip: ClipboardState? = clipboardState
        if (selecting) {
            binding.fabAdd.visibility = View.GONE
            binding.clipboardFabContainer.visibility = View.GONE
        } else if (clip != null && !clip.isEmpty) {
            binding.fabAdd.visibility = View.GONE
            binding.clipboardFabContainer.visibility = View.VISIBLE
            binding.fabPaste.text = "Paste (${clip.count})"
        } else {
            binding.fabAdd.visibility = View.VISIBLE
            binding.clipboardFabContainer.visibility = View.GONE
        }
    }

    private fun navigateTo(pane: PaneController, dir: File) {
        if (!dir.exists() || !dir.isDirectory) {
            Toast.makeText(this, "Direktori tidak valid atau tidak dapat diakses.", Toast.LENGTH_SHORT).show()
            return
        }
        if (prefs.isFolderLocked(dir.absolutePath)) {
            AppLockDialog.authenticate(this, "Buka Folder Terkunci: ${dir.name}", onSuccess = {
                performNavigate(pane, dir)
            })
            return
        }
        performNavigate(pane, dir)
    }

    private fun performNavigate(pane: PaneController, dir: File) {
        val state: Parcelable? = pane.viewBinding.rvFiles.layoutManager?.onSaveInstanceState()
        if (state != null) {
            scrollStates[pane.currentDir.absolutePath] = state
        }
        pane.currentDir = dir
        pane.fileAdapter.clearSelection()
        if (binding.searchBar.visibility == View.VISIBLE) closeSearch()
        loadPaneDirectory(pane, forceRefresh = false)
        updateSelectionUi()
        updateGitBarVisibility()
    }

    private fun refreshAllVisiblePanes(forceRefresh: Boolean = true) {
        if (forceRefresh) {
            dirCache.remove(primaryPane.currentDir.absolutePath)
            dirCache.remove(secondaryPane.currentDir.absolutePath)
        }
        loadPaneDirectory(primaryPane, forceRefresh = forceRefresh)
        if (isDualPane) loadPaneDirectory(secondaryPane, forceRefresh = forceRefresh)
    }

    private fun loadPaneDirectory(pane: PaneController, forceRefresh: Boolean) {
        if (!StoragePermissionHelper.hasStoragePermission(this)) return
        pane.loadJob?.cancel()
        val dir: File = pane.currentDir
        val pathKey: String = dir.absolutePath
        val showHidden: Boolean = prefs.showHiddenFiles

        pane.breadcrumbAdapter.submitDirectory(dir, storageRoot)
        pane.viewBinding.breadcrumbScroll.post {
            pane.viewBinding.breadcrumbScroll.fullScroll(View.FOCUS_RIGHT)
        }

        // Instant render from memory cache + restore scroll position
        val cached: List<FileItem>? = if (!forceRefresh) dirCache[pathKey] else null
        if (cached != null) {
            applyPaneItems(pane, cached, restoreScrollKey = pathKey)
            return
        }

        pane.loadJob = lifecycleScope.launch {
            val items: List<FileItem> = withContext(Dispatchers.IO) {
                val raw: Array<File> = dir.listFiles() ?: emptyArray()
                val mapped: List<FileItem> = raw.asSequence()
                    .filter { showHidden || !it.name.startsWith(".") }
                    .map { toFileItem(it, showHidden) }
                    .toList()
                sortItems(mapped)
            }
            dirCache[pathKey] = items
            applyPaneItems(pane, items, restoreScrollKey = pathKey)
            pane.viewBinding.swipeRefresh.isRefreshing = false
        }
    }

    private fun applyPaneItems(pane: PaneController, items: List<FileItem>, restoreScrollKey: String) {
        pane.allLoadedItems = items
        pane.folderCount = items.count { it.isDirectory }
        pane.fileCount = items.count { !it.isDirectory }
        pane.fileAdapter.submitList(items) {
            val savedState: Parcelable? = scrollStates[restoreScrollKey]
            if (savedState != null) {
                pane.viewBinding.rvFiles.layoutManager?.onRestoreInstanceState(savedState)
            }
        }
        pane.viewBinding.tvEmpty.text = getString(R.string.empty_folder)
        pane.viewBinding.tvEmpty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        if (pane === activePane) {
            updateHeaderSubtitle()
            updateGitBarVisibility()
        }
    }

    private fun toFileItem(file: File, showHidden: Boolean): FileItem {
        val count: Int = if (file.isDirectory) {
            file.listFiles()?.count { showHidden || !it.name.startsWith(".") } ?: 0
        } else {
            0
        }
        return FileItem(file = file, childCount = count)
    }

    private fun sortItems(items: List<FileItem>): List<FileItem> {
        val option: SortOption = prefs.sortOption
        val foldersFirst: Boolean = prefs.foldersFirst
        val comparator = Comparator<FileItem> { a, b ->
            if (foldersFirst && a.isDirectory != b.isDirectory) {
                return@Comparator if (a.isDirectory) -1 else 1
            }
            when (option) {
                SortOption.NAME_ASC -> a.name.compareTo(b.name, ignoreCase = true)
                SortOption.NAME_DESC -> b.name.compareTo(a.name, ignoreCase = true)
                SortOption.SIZE_ASC -> a.size.compareTo(b.size)
                SortOption.SIZE_DESC -> b.size.compareTo(a.size)
                SortOption.DATE_DESC -> b.lastModified.compareTo(a.lastModified)
                SortOption.DATE_ASC -> a.lastModified.compareTo(b.lastModified)
                SortOption.EXTENSION -> {
                    val extCmp: Int = a.extension.compareTo(b.extension, ignoreCase = true)
                    if (extCmp != 0) extCmp else a.name.compareTo(b.name, ignoreCase = true)
                }
            }
        }
        return items.sortedWith(comparator)
    }

    private fun updateHeaderSubtitle() {
        val pane: PaneController = activePane
        val shortPath: String = pane.currentDir.absolutePath.replace(storageRoot.absolutePath, "Internal")
        binding.tvSubtitle.text = "${pane.folderCount} folder, ${pane.fileCount} file • $shortPath"
    }

    private fun onFileItemClick(pane: PaneController, item: FileItem) {
        setActivePane(pane)
        if (pane.fileAdapter.isSelectionMode()) {
            pane.fileAdapter.toggleSelection(item)
            updateSelectionUi()
            return
        }
        when {
            item.isDirectory -> navigateTo(pane, item.file)
            FileUtils.isApkFile(item.file) -> showApkInspectorDialog(item.file)
            FileUtils.isDatabaseFile(item.file) -> {
                startActivity(Intent(this, DevToolsActivity::class.java).apply {
                    putExtra(DevToolsActivity.EXTRA_SQLITE_PATH, item.path)
                })
            }
            FileUtils.isArchiveFile(item.file) -> showArchiveBottomSheet(item.file)
            FileUtils.isCodeFile(item.file) -> {
                startActivity(Intent(this, EditorActivity::class.java).apply {
                    putExtra(EditorActivity.EXTRA_FILE_PATH, item.path)
                })
            }
            else -> FileUtils.openFileWithExternalApp(this, item.file)
        }
    }

    private fun showApkInspectorDialog(apkFile: File) {
        lifecycleScope.launch {
            val report: ApkInfoReport? = ApkTools.inspectApk(this@MainActivity, apkFile)
            if (report == null) {
                FileUtils.openFileWithExternalApp(this@MainActivity, apkFile)
                return@launch
            }
            val msg: String = buildString {
                appendLine("App Name: ${report.appName}")
                appendLine("Package: ${report.packageName}")
                appendLine("Version: ${report.versionName} (${report.versionCode})")
                appendLine("Min SDK: ${report.minSdk}  |  Target SDK: ${report.targetSdk}")
                appendLine()
                appendLine("DEX Files (${report.dexFiles.size}):")
                report.dexFiles.take(6).forEach { appendLine("• $it") }
                appendLine()
                appendLine("Permissions (${report.permissions.size}):")
                report.permissions.take(10).forEach { appendLine("• ${it.substringAfterLast('.')}") }
            }
            MaterialAlertDialogBuilder(this@MainActivity)
                .setTitle("APK Inspector — ${apkFile.name}")
                .setMessage(msg)
                .setPositiveButton("Install / Buka") { _, _ ->
                    FileUtils.openFileWithExternalApp(this@MainActivity, apkFile)
                }
                .setNeutralButton("Sign APK (Debug)") { _, _ ->
                    val signedFile = File(apkFile.parentFile ?: activePane.currentDir, "${apkFile.nameWithoutExtension}-signed.apk")
                    lifecycleScope.launch {
                        when (val res = ApkTools.signApkDebug(apkFile, signedFile)) {
                            is OperationResult.Success -> {
                                refreshAllVisiblePanes(forceRefresh = true)
                                Toast.makeText(this@MainActivity, res.message, Toast.LENGTH_LONG).show()
                            }
                            is OperationResult.Error -> Toast.makeText(this@MainActivity, res.message, Toast.LENGTH_LONG).show()
                            OperationResult.Cancelled -> Unit
                        }
                    }
                }
                .setNegativeButton("Tutup", null)
                .show()
        }
    }

    private fun showWifiServerDialog() {
        if (LocalHttpServer.isRunning()) {
            val url = "http://${LocalHttpServer.getLocalIpAddress()}:8080"
            MaterialAlertDialogBuilder(this)
                .setTitle("WiFi HTTP File Server Aktif")
                .setMessage("Buka alamat ini dari browser HP/PC di WiFi yang sama:\n\n$url")
                .setPositiveButton("Salin URL") { _, _ ->
                    FileUtils.copyTextToClipboard(this, "WiFi Server", url)
                    Toast.makeText(this, "URL disalin.", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Stop Server") { _, _ ->
                    LocalHttpServer.stop()
                    Toast.makeText(this, "WiFi Server dihentikan.", Toast.LENGTH_SHORT).show()
                }
                .show()
        } else {
            try {
                val url: String = LocalHttpServer.start(activePane.currentDir, 8080)
                MaterialAlertDialogBuilder(this)
                    .setTitle("WiFi HTTP File Server Dimulai")
                    .setMessage("Folder aktif dibagikan di:\n\n$url")
                    .setPositiveButton("Salin URL") { _, _ ->
                        FileUtils.copyTextToClipboard(this, "WiFi Server", url)
                        Toast.makeText(this, "URL disalin.", Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton("Tutup", null)
                    .show()
            } catch (e: Exception) {
                Toast.makeText(this, "Gagal memulai server: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showAppBackupDialog() {
        lifecycleScope.launch {
            Toast.makeText(this@MainActivity, "Memuat daftar aplikasi terinstal…", Toast.LENGTH_SHORT).show()
            val apps: List<InstalledAppItem> = ApkTools.getInstalledUserApps(this@MainActivity)
            if (apps.isEmpty()) {
                Toast.makeText(this@MainActivity, "Tidak ada aplikasi user ditemukan.", Toast.LENGTH_SHORT).show()
                return@launch
            }
            val labels: Array<String> = apps.map { "${it.label} (${it.packageName})" }.toTypedArray()
            MaterialAlertDialogBuilder(this@MainActivity)
                .setTitle("App Backup (Extract APK)")
                .setItems(labels) { _, which ->
                    val chosen: InstalledAppItem = apps[which]
                    val backupDir = File(storageRoot, "DuyzzBackups")
                    lifecycleScope.launch {
                        when (val res = ApkTools.backupAppApk(chosen, backupDir)) {
                            is OperationResult.Success -> Toast.makeText(this@MainActivity, res.message, Toast.LENGTH_LONG).show()
                            is OperationResult.Error -> Toast.makeText(this@MainActivity, res.message, Toast.LENGTH_LONG).show()
                            OperationResult.Cancelled -> Unit
                        }
                    }
                }
                .setNegativeButton(R.string.action_cancel, null)
                .show()
        }
    }

    private fun showClipboardHistoryDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 20, 36, 16)
        }
        val etScratch = EditText(this).apply {
            setText(prefs.scratchpadText)
            hint = "Scratchpad / catatan kode sementara…"
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            minLines = 3
        }
        container.addView(TextView(this).apply {
            text = "Scratchpad:"
            setTextColor(ContextCompat.getColor(context, R.color.accent_violet))
            textSize = 12f
        })
        container.addView(etScratch)

        val history: List<String> = prefs.getClipboardHistory()
        container.addView(TextView(this).apply {
            text = "\nRiwayat Clipboard (${history.size}/20):"
            setTextColor(ContextCompat.getColor(context, R.color.accent_cyan))
            textSize = 12f
        })
        for (item in history.take(10)) {
            val tv = TextView(this).apply {
                text = "• ${item.take(80)}"
                textSize = 12f
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                setPadding(4, 10, 4, 10)
                setOnClickListener {
                    FileUtils.copyTextToClipboard(this@MainActivity, "History", item)
                    Toast.makeText(this@MainActivity, "Disalin ulang ke clipboard.", Toast.LENGTH_SHORT).show()
                }
            }
            container.addView(tv)
        }

        MaterialAlertDialogBuilder(this)
            .setTitle("Clipboard History & Scratchpad")
            .setView(container)
            .setPositiveButton("Simpan Scratchpad") { _, _ ->
                prefs.scratchpadText = etScratch.text.toString()
                Toast.makeText(this, "Scratchpad disimpan.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun showNewItemBottomSheet() {
        val sheet = BottomSheetDialog(this)
        val sheetBinding = BottomSheetNewBinding.inflate(layoutInflater)
        sheetBinding.btnCreateFolder.setOnClickListener {
            sheet.dismiss()
            showCreateDialog(isFolder = true)
        }
        sheetBinding.btnCreateFile.setOnClickListener {
            sheet.dismiss()
            showCreateDialog(isFolder = false)
        }
        sheetBinding.btnCreateProject.setOnClickListener {
            sheet.dismiss()
            showProjectScaffolderDialog()
        }
        sheet.setContentView(sheetBinding.root)
        sheet.show()
    }

    private fun showProjectScaffolderDialog() {
        val templates: Array<ProjectTemplate> = ProjectTemplate.entries.toTypedArray()
        val titles: Array<String> = templates.map { it.title }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("New Project Scaffolder")
            .setItems(titles) { _, which ->
                val chosen: ProjectTemplate = templates[which]
                val input = EditText(this).apply {
                    setText(chosen.defaultFolder)
                    setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                }
                MaterialAlertDialogBuilder(this)
                    .setTitle("Nama Folder Project")
                    .setView(input)
                    .setPositiveButton("Buat") { _, _ ->
                        val name: String = input.text.toString().trim().ifEmpty { chosen.defaultFolder }
                        lifecycleScope.launch {
                            when (val res = ProjectScaffolder.createProject(activePane.currentDir, chosen, name)) {
                                is OperationResult.Success -> {
                                    refreshAllVisiblePanes(forceRefresh = true)
                                    Toast.makeText(this@MainActivity, res.message, Toast.LENGTH_LONG).show()
                                }
                                is OperationResult.Error -> Toast.makeText(this@MainActivity, res.message, Toast.LENGTH_LONG).show()
                                OperationResult.Cancelled -> Unit
                            }
                        }
                    }
                    .setNegativeButton(R.string.action_cancel, null)
                    .show()
            }
            .show()
    }

    private fun showCreateDialog(isFolder: Boolean) {
        val dialogBinding = DialogNewItemBinding.inflate(layoutInflater)
        dialogBinding.etNewItemName.hint = if (isFolder) "Nama folder baru" else "Nama file (contoh: main.js)"

        if (!isFolder) {
            dialogBinding.templateContainer.visibility = View.VISIBLE
            val templates: List<String> = listOf(".js", ".lua", ".luau", ".html", ".json", ".py", ".txt")
            val density: Float = resources.displayMetrics.density
            for (ext in templates) {
                val btn = Button(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
                    text = ext
                    isAllCaps = false
                    textSize = 12f
                    setTextColor(ContextCompat.getColor(context, R.color.code_tint))
                    setBackgroundResource(R.drawable.bg_ext_badge)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        (34 * density).toInt()
                    ).apply { marginEnd = (6 * density).toInt() }
                    setOnClickListener {
                        val current: String = dialogBinding.etNewItemName.text.toString().substringBeforeLast('.')
                        val base: String = current.ifBlank { "untitled" }
                        dialogBinding.etNewItemName.setText("$base$ext")
                        dialogBinding.etNewItemName.setSelection(dialogBinding.etNewItemName.text.length)
                    }
                }
                dialogBinding.templateButtonsRow.addView(btn)
            }
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(if (isFolder) R.string.new_folder else R.string.new_file)
            .setView(dialogBinding.root)
            .setPositiveButton("Buat") { _, _ ->
                val name: String = dialogBinding.etNewItemName.text.toString().trim()
                lifecycleScope.launch {
                    val result: OperationResult = if (isFolder) {
                        FileOperations.createFolder(activePane.currentDir, name)
                    } else {
                        val ext: String = name.substringAfterLast('.', "")
                        FileOperations.createFile(activePane.currentDir, name, FileUtils.getTemplateContent(ext))
                    }
                    when (result) {
                        is OperationResult.Success -> {
                            Toast.makeText(this@MainActivity, result.message, Toast.LENGTH_SHORT).show()
                            refreshAllVisiblePanes(forceRefresh = true)
                        }
                        is OperationResult.Error -> Toast.makeText(this@MainActivity, result.message, Toast.LENGTH_LONG).show()
                        OperationResult.Cancelled -> Unit
                    }
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun showRenameDialog(file: File) {
        val input = EditText(this).apply {
            setText(file.name)
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setSelection(file.name.length)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Rename")
            .setView(input)
            .setPositiveButton("Simpan") { _, _ ->
                val newName: String = input.text.toString().trim()
                lifecycleScope.launch {
                    when (val res = FileOperations.rename(file, newName)) {
                        is OperationResult.Success -> {
                            activePane.fileAdapter.clearSelection()
                            updateSelectionUi()
                            refreshAllVisiblePanes(forceRefresh = true)
                            Toast.makeText(this@MainActivity, res.message, Toast.LENGTH_SHORT).show()
                        }
                        is OperationResult.Error -> Toast.makeText(this@MainActivity, res.message, Toast.LENGTH_LONG).show()
                        OperationResult.Cancelled -> Unit
                    }
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun showBatchRenameDialog(files: List<File>) {
        val input = EditText(this).apply {
            hint = "Prefix baru (misal: photo_)"
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(context, R.color.text_secondary))
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Batch Rename (${files.size} item)")
            .setMessage("Setiap item akan dinamai ulang menjadi <prefix>1.ext, <prefix>2.ext, dst.")
            .setView(input)
            .setPositiveButton("Terapkan") { _, _ ->
                val prefix: String = input.text.toString().trim()
                if (prefix.isEmpty()) return@setPositiveButton
                lifecycleScope.launch {
                    var renamedCount = 0
                    withContext(Dispatchers.IO) {
                        files.forEachIndexed { idx, f ->
                            val ext: String = if (f.isDirectory || f.extension.isEmpty()) "" else ".${f.extension}"
                            val newName = "${prefix}${idx + 1}$ext"
                            val res: OperationResult = FileOperations.rename(f, newName)
                            if (res is OperationResult.Success) renamedCount++
                        }
                    }
                    activePane.fileAdapter.clearSelection()
                    updateSelectionUi()
                    refreshAllVisiblePanes(forceRefresh = true)
                    Toast.makeText(this@MainActivity, "$renamedCount item berhasil diubah namanya.", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun confirmDelete(files: List<File>) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Hapus ${files.size} item?")
            .setMessage("Tindakan ini akan menghapus file secara permanen dari penyimpanan.")
            .setPositiveButton("Hapus") { _, _ -> executeDeleteNow(files) }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun executeDeleteNow(files: List<File>) {
        runProgressOperation("Menghapus") { updateUi ->
            val res: OperationResult = FileOperations.deleteFiles(files) { p ->
                updateUi(p.operationName, p.currentFile, p.percent)
            }
            handleOperationResult(res)
        }
    }

    private fun executePaste() {
        val clip: ClipboardState = clipboardState ?: return
        val destDir: File = activePane.currentDir
        val isMove: Boolean = clip.mode == ClipboardMode.CUT
        val title: String = if (isMove) "Memindahkan" else "Menyalin"

        runProgressOperation(title) { updateUi ->
            val res: OperationResult = FileOperations.copyOrMoveFiles(
                sources = clip.files,
                destinationDir = destDir,
                isMove = isMove,
                onConflict = { source, target -> askConflictDecision(source, target) },
                onProgress = { p -> updateUi(p.operationName, p.currentFile, p.percent) }
            )
            if (res is OperationResult.Success && isMove) {
                clipboardState = null
            }
            handleOperationResult(res)
            withContext(Dispatchers.Main) { updateFabVisibility() }
        }
    }

    private suspend fun askConflictDecision(source: File, target: File): ConflictDecision =
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                val dlgBinding = DialogConflictBinding.inflate(layoutInflater)
                dlgBinding.tvConflictMessage.text =
                    "File '${target.name}' sudah ada di tujuan. Pilih tindakan untuk '${source.name}':"
                val dialog = MaterialAlertDialogBuilder(this@MainActivity)
                    .setTitle("Konflik Nama File")
                    .setView(dlgBinding.root)
                    .setCancelable(false)
                    .setPositiveButton("Overwrite") { _, _ ->
                        if (cont.isActive) cont.resume(
                            ConflictDecision(ConflictAction.OVERWRITE, dlgBinding.cbApplyAllConflicts.isChecked)
                        )
                    }
                    .setNegativeButton("Skip") { _, _ ->
                        if (cont.isActive) cont.resume(
                            ConflictDecision(ConflictAction.SKIP, dlgBinding.cbApplyAllConflicts.isChecked)
                        )
                    }
                    .setNeutralButton("Auto Rename (Keep Both)") { _, _ ->
                        if (cont.isActive) cont.resume(
                            ConflictDecision(ConflictAction.AUTO_RENAME, dlgBinding.cbApplyAllConflicts.isChecked)
                        )
                    }
                    .create()
                cont.invokeOnCancellation { dialog.dismiss() }
                dialog.show()
            }
        }

    private fun showCompressDialog(files: List<File>) {
        val dlgBinding = DialogCompressBinding.inflate(layoutInflater)
        val defaultName: String = if (files.size == 1) "${files.first().nameWithoutExtension}.zip" else "archive.zip"
        dlgBinding.etArchiveName.setText(defaultName)

        MaterialAlertDialogBuilder(this)
            .setTitle("Kompres ke ZIP")
            .setView(dlgBinding.root)
            .setPositiveButton("Kompres") { _, _ ->
                var name: String = dlgBinding.etArchiveName.text.toString().trim()
                if (name.isEmpty()) name = defaultName
                if (!name.endsWith(".zip", true)) name += ".zip"
                val mode: ZipCompressionMode = when (dlgBinding.rgCompressionLevel.checkedRadioButtonId) {
                    R.id.rbStore -> ZipCompressionMode.STORE
                    R.id.rbMaximum -> ZipCompressionMode.MAXIMUM
                    else -> ZipCompressionMode.NORMAL
                }
                val pwd: String? = dlgBinding.etArchivePassword.text.toString().ifEmpty { null }
                val outZip = File(activePane.currentDir, name)

                activePane.fileAdapter.clearSelection()
                updateSelectionUi()

                runProgressOperation("Mengompres ZIP") { updateUi ->
                    val res: ArchiveResult = ArchiveManager.createZipArchive(files, outZip, mode, pwd) { p ->
                        updateUi("Mengompres ${p.archiveName}", p.currentEntry, p.percent)
                    }
                    handleArchiveResult(res, outZip, activePane.currentDir)
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun showArchiveBottomSheet(archiveFile: File) {
        val sheet = BottomSheetDialog(this)
        val sheetBinding = BottomSheetArchiveBinding.inflate(layoutInflater)
        val folderName: String = archiveFile.name
            .removeSuffix(".tar.gz")
            .removeSuffix(".tar.xz")
            .substringBeforeLast('.')
        sheetBinding.tvArchiveSheetTitle.text = archiveFile.name
        sheetBinding.btnExtractToFolder.text = "Extract to $folderName/"

        sheetBinding.btnExtractHere.setOnClickListener {
            sheet.dismiss()
            startExtractFlow(archiveFile, archiveFile.parentFile ?: activePane.currentDir)
        }
        sheetBinding.btnExtractToFolder.setOnClickListener {
            sheet.dismiss()
            val dest = File(archiveFile.parentFile ?: activePane.currentDir, folderName)
            startExtractFlow(archiveFile, dest)
        }
        sheetBinding.btnViewArchive.setOnClickListener {
            sheet.dismiss()
            if (ArchiveManager.isZipEncrypted(archiveFile)) {
                promptArchivePassword(archiveFile, "Masukkan password untuk melihat isi arsip:") { pwd ->
                    openArchiveViewer(archiveFile, pwd)
                }
            } else {
                openArchiveViewer(archiveFile, null)
            }
        }
        sheet.setContentView(sheetBinding.root)
        sheet.show()
    }

    private fun openArchiveViewer(archiveFile: File, password: String?) {
        startActivity(Intent(this, ArchiveViewerActivity::class.java).apply {
            putExtra(ArchiveViewerActivity.EXTRA_ARCHIVE_PATH, archiveFile.absolutePath)
            putExtra(ArchiveViewerActivity.EXTRA_ARCHIVE_PASSWORD, password)
        })
    }

    private fun startExtractFlow(archiveFile: File, destDir: File, password: String? = null) {
        if (password == null && ArchiveManager.isZipEncrypted(archiveFile)) {
            promptArchivePassword(archiveFile, "Arsip ZIP ini dilindungi password:") { enteredPwd ->
                startExtractFlow(archiveFile, destDir, enteredPwd)
            }
            return
        }
        runProgressOperation("Mengekstrak ${archiveFile.name}") { updateUi ->
            val res: ArchiveResult = ArchiveManager.extractArchive(archiveFile, destDir, password) { p ->
                updateUi("Mengekstrak ${p.archiveName}", p.currentEntry, p.percent)
            }
            handleArchiveResult(res, archiveFile, destDir)
        }
    }

    private fun promptArchivePassword(archiveFile: File, message: String, onEntered: (String) -> Unit) {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            hint = "Password"
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(context, R.color.text_secondary))
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(archiveFile.name)
            .setMessage(message)
            .setView(input)
            .setPositiveButton("Lanjut") { _, _ -> onEntered(input.text.toString()) }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun runProgressOperation(
        initialTitle: String,
        block: suspend (updateUi: (title: String, file: String, percent: Int) -> Unit) -> Unit
    ) {
        val dlgBinding = DialogProgressBinding.inflate(layoutInflater)
        dlgBinding.tvProgressTitle.text = initialTitle
        dlgBinding.tvProgressFile.text = "Menyiapkan…"
        dlgBinding.progressBar.progress = 0
        dlgBinding.tvProgressPercent.text = "0%"

        val dialog: AlertDialog = MaterialAlertDialogBuilder(this)
            .setView(dlgBinding.root)
            .setCancelable(false)
            .create()

        val job: Job = lifecycleScope.launch {
            try {
                block { title, file, percent ->
                    runOnUiThread {
                        dlgBinding.tvProgressTitle.text = title
                        dlgBinding.tvProgressFile.text = file
                        dlgBinding.progressBar.progress = percent
                        dlgBinding.tvProgressPercent.text = "$percent%"
                    }
                }
            } finally {
                if (dialog.isShowing) dialog.dismiss()
            }
        }

        dlgBinding.btnCancelProgress.setOnClickListener {
            job.cancel()
            dialog.dismiss()
        }
        dialog.show()
    }

    private suspend fun handleOperationResult(result: OperationResult) = withContext(Dispatchers.Main) {
        when (result) {
            is OperationResult.Success -> {
                activePane.fileAdapter.clearSelection()
                updateSelectionUi()
                dirCache.clear()
                refreshAllVisiblePanes(forceRefresh = true)
                Toast.makeText(this@MainActivity, result.message, Toast.LENGTH_SHORT).show()
            }
            is OperationResult.Error -> Toast.makeText(this@MainActivity, result.message, Toast.LENGTH_LONG).show()
            OperationResult.Cancelled -> {
                dirCache.clear()
                refreshAllVisiblePanes(forceRefresh = true)
                Toast.makeText(this@MainActivity, "Operasi dibatalkan.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private suspend fun handleArchiveResult(
        result: ArchiveResult,
        archiveFile: File,
        destDir: File
    ) = withContext(Dispatchers.Main) {
        when (result) {
            is ArchiveResult.Success -> {
                dirCache.clear()
                refreshAllVisiblePanes(forceRefresh = true)
                Toast.makeText(this@MainActivity, result.message, Toast.LENGTH_SHORT).show()
            }
            is ArchiveResult.PasswordRequired -> {
                promptArchivePassword(archiveFile, result.message) { pwd ->
                    startExtractFlow(archiveFile, destDir, pwd)
                }
            }
            is ArchiveResult.Error -> Toast.makeText(this@MainActivity, result.message, Toast.LENGTH_LONG).show()
            ArchiveResult.Cancelled -> {
                dirCache.clear()
                refreshAllVisiblePanes(forceRefresh = true)
                Toast.makeText(this@MainActivity, "Proses arsip dibatalkan.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showQuickChecksum(file: File, algorithm: String) {
        if (file.isDirectory) {
            Toast.makeText(this, "Checksum hanya tersedia untuk file.", Toast.LENGTH_SHORT).show()
            return
        }
        lifecycleScope.launch {
            Toast.makeText(this@MainActivity, "Menghitung $algorithm…", Toast.LENGTH_SHORT).show()
            try {
                val hash: String = ChecksumUtils.calculateHash(file, algorithm)
                MaterialAlertDialogBuilder(this@MainActivity)
                    .setTitle("$algorithm — ${file.name}")
                    .setMessage(hash)
                    .setPositiveButton("Copy") { _, _ ->
                        FileUtils.copyTextToClipboard(this@MainActivity, algorithm, hash)
                        Toast.makeText(this@MainActivity, "$algorithm disalin.", Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton("Tutup", null)
                    .show()
            } catch (e: Exception) {
                Toast.makeText(this@MainActivity, "Gagal menghitung $algorithm: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showSortDialog() {
        val dlgBinding = DialogSortBinding.inflate(layoutInflater)
        val checkedId: Int = when (prefs.sortOption) {
            SortOption.NAME_ASC -> R.id.rbNameAsc
            SortOption.NAME_DESC -> R.id.rbNameDesc
            SortOption.SIZE_ASC -> R.id.rbSizeAsc
            SortOption.SIZE_DESC -> R.id.rbSizeDesc
            SortOption.DATE_DESC -> R.id.rbDateDesc
            SortOption.DATE_ASC -> R.id.rbDateAsc
            SortOption.EXTENSION -> R.id.rbExtension
        }
        dlgBinding.rgSortOptions.check(checkedId)
        dlgBinding.cbFoldersFirst.isChecked = prefs.foldersFirst

        MaterialAlertDialogBuilder(this)
            .setTitle("Urutkan")
            .setView(dlgBinding.root)
            .setPositiveButton("Terapkan") { _, _ ->
                prefs.sortOption = when (dlgBinding.rgSortOptions.checkedRadioButtonId) {
                    R.id.rbNameDesc -> SortOption.NAME_DESC
                    R.id.rbSizeAsc -> SortOption.SIZE_ASC
                    R.id.rbSizeDesc -> SortOption.SIZE_DESC
                    R.id.rbDateDesc -> SortOption.DATE_DESC
                    R.id.rbDateAsc -> SortOption.DATE_ASC
                    R.id.rbExtension -> SortOption.EXTENSION
                    else -> SortOption.NAME_ASC
                }
                prefs.foldersFirst = dlgBinding.cbFoldersFirst.isChecked
                dirCache.clear()
                refreshAllVisiblePanes(forceRefresh = true)
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun showJumpToPathDialog() {
        val input = EditText(this).apply {
            setText(activePane.currentDir.absolutePath)
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setSelection(text.length)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.menu_jump_path)
            .setView(input)
            .setPositiveButton("Buka") { _, _ ->
                val target = File(input.text.toString().trim())
                if (target.exists() && target.isDirectory && target.canRead()) {
                    navigateTo(activePane, target)
                } else {
                    Toast.makeText(this, "Path tidak ditemukan atau tidak dapat diakses.", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun showSystemInfoDialog() {
        val stats = FileUtils.getStorageInfo()
        val msg: String = buildString {
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Root Path: ${storageRoot.absolutePath}")
            appendLine()
            appendLine("Total Storage: ${FileUtils.formatSize(stats.totalBytes)}")
            appendLine("Used Storage:  ${FileUtils.formatSize(stats.usedBytes)}")
            append("Free Storage:  ${FileUtils.formatSize(stats.freeBytes)}")
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.menu_system_info)
            .setMessage(msg)
            .setPositiveButton("Buka Terminal") { _, _ ->
                startActivity(Intent(this, TerminalActivity::class.java).apply {
                    putExtra(TerminalActivity.EXTRA_START_DIR, activePane.currentDir.absolutePath)
                })
            }
            .setNegativeButton(R.string.action_ok, null)
            .show()
    }

    private fun setupSecretAdminGesture() {
        binding.tvTitle.setOnClickListener {
            if (!AdminSecurityManager.isDeviceAllowed(this) || AdminSecurityManager.isLockedOut(this)) {
                secretTapCount = 0
                return@setOnClickListener
            }
            val now: Long = System.currentTimeMillis()
            if (now - lastSecretTapMs <= 600L) {
                secretTapCount++
            } else {
                secretTapCount = 1
            }
            lastSecretTapMs = now
            if (secretTapCount >= 7) {
                secretTapCount = 0
                showSecretAccessDialog()
            }
        }
    }

    private fun showSecretAccessDialog() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
        }
        MaterialAlertDialogBuilder(this)
            .setView(input)
            .setPositiveButton(R.string.action_ok) { _, _ ->
                val code: String = input.text.toString()
                if (AdminSecurityManager.verifyAccessCode(this, code)) {
                    startActivity(Intent(this, HiddenAdminActivity::class.java))
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun applyRemoteConfigUi(ui: RemoteConfigUiUpdate) {
        if (ui.runningText.active && ui.runningText.text.isNotBlank()) {
            binding.tvRunningText.text = ui.runningText.text
            try {
                binding.tvRunningText.setTextColor(Color.parseColor(ui.runningText.color))
            } catch (_: Exception) {
            }
            binding.tvRunningText.visibility = View.VISIBLE
            binding.tvRunningText.isSelected = true
        } else {
            binding.tvRunningText.visibility = View.GONE
        }

        if (ui.promoBanner.active && ui.promoBanner.title.isNotBlank()) {
            binding.tvPromoTitle.text = ui.promoBanner.title
            binding.tvPromoSubtitle.text = ui.promoBanner.subtitle
            binding.promoBannerCard.visibility = View.VISIBLE
            binding.promoBannerCard.setOnClickListener {
                RemoteConfigManager.openInBrowser(this, ui.promoBanner.actionUrl)
            }
        } else {
            binding.promoBannerCard.visibility = View.GONE
        }
    }

    override fun onDestroy() {
        LocalHttpServer.stop()
        super.onDestroy()
    }
}
