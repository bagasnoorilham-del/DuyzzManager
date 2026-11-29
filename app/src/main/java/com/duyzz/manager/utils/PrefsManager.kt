package com.duyzz.manager.utils

import android.content.Context
import android.content.SharedPreferences
import com.duyzz.manager.model.SortOption
import org.json.JSONArray

class PrefsManager(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var showHiddenFiles: Boolean
        get() = prefs.getBoolean(KEY_SHOW_HIDDEN, false)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_HIDDEN, value).apply()

    var sortOption: SortOption
        get() = SortOption.fromKey(prefs.getString(KEY_SORT_OPTION, SortOption.NAME_ASC.key))
        set(value) = prefs.edit().putString(KEY_SORT_OPTION, value.key).apply()

    var foldersFirst: Boolean
        get() = prefs.getBoolean(KEY_FOLDERS_FIRST, true)
        set(value) = prefs.edit().putBoolean(KEY_FOLDERS_FIRST, value).apply()

    var confirmDelete: Boolean
        get() = prefs.getBoolean(KEY_CONFIRM_DELETE, true)
        set(value) = prefs.edit().putBoolean(KEY_CONFIRM_DELETE, value).apply()

    var isGridMode: Boolean
        get() = prefs.getBoolean(KEY_GRID_MODE, false)
        set(value) = prefs.edit().putBoolean(KEY_GRID_MODE, value).apply()

    var accentTheme: String
        get() = prefs.getString(KEY_ACCENT_THEME, ACCENT_VIOLET) ?: ACCENT_VIOLET
        set(value) = prefs.edit().putString(KEY_ACCENT_THEME, value).apply()

    var appLockEnabled: Boolean
        get() = prefs.getBoolean(KEY_APP_LOCK_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_APP_LOCK_ENABLED, value).apply()

    var appLockPin: String
        get() = prefs.getString(KEY_APP_LOCK_PIN, "1234") ?: "1234"
        set(value) = prefs.edit().putString(KEY_APP_LOCK_PIN, value).apply()

    var editorWordWrap: Boolean
        get() = prefs.getBoolean(KEY_EDITOR_WORD_WRAP, false)
        set(value) = prefs.edit().putBoolean(KEY_EDITOR_WORD_WRAP, value).apply()

    var editorFontSize: Float
        get() = prefs.getFloat(KEY_EDITOR_FONT_SIZE, 14f)
        set(value) = prefs.edit().putFloat(KEY_EDITOR_FONT_SIZE, value.coerceIn(10f, 24f)).apply()

    var editorLineNumbers: Boolean
        get() = prefs.getBoolean(KEY_EDITOR_LINE_NUMBERS, true)
        set(value) = prefs.edit().putBoolean(KEY_EDITOR_LINE_NUMBERS, value).apply()

    var editorAutoComplete: Boolean
        get() = prefs.getBoolean(KEY_EDITOR_AUTO_COMPLETE, true)
        set(value) = prefs.edit().putBoolean(KEY_EDITOR_AUTO_COMPLETE, value).apply()

    var editorTabSize: Int
        get() = prefs.getInt(KEY_EDITOR_TAB_SIZE, 4)
        set(value) = prefs.edit().putInt(KEY_EDITOR_TAB_SIZE, if (value == 2) 2 else 4).apply()

    var scratchpadText: String
        get() = prefs.getString(KEY_SCRATCHPAD, "") ?: ""
        set(value) = prefs.edit().putString(KEY_SCRATCHPAD, value).apply()

    fun getBookmarks(): MutableList<String> {
        val raw: String = prefs.getString(KEY_BOOKMARKS, "[]") ?: "[]"
        val result = mutableListOf<String>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val item: String = arr.optString(i, "")
                if (item.isNotBlank()) result.add(item)
            }
        } catch (_: Exception) {
        }
        return result
    }

    fun addBookmark(path: String) {
        val list: MutableList<String> = getBookmarks()
        if (path !in list) {
            list.add(path)
            saveStringList(KEY_BOOKMARKS, list)
        }
    }

    fun removeBookmark(path: String) {
        val list: MutableList<String> = getBookmarks()
        list.remove(path)
        saveStringList(KEY_BOOKMARKS, list)
    }

    fun getLockedFolders(): MutableSet<String> {
        val set: Set<String> = prefs.getStringSet(KEY_LOCKED_FOLDERS, emptySet()) ?: emptySet()
        return LinkedHashSet(set)
    }

    fun isFolderLocked(path: String): Boolean {
        return path in getLockedFolders()
    }

    fun toggleFolderLock(path: String): Boolean {
        val set: MutableSet<String> = getLockedFolders()
        val nowLocked: Boolean = if (path in set) {
            set.remove(path)
            false
        } else {
            set.add(path)
            true
        }
        prefs.edit().putStringSet(KEY_LOCKED_FOLDERS, set).apply()
        return nowLocked
    }

    fun getClipboardHistory(): MutableList<String> {
        val raw: String = prefs.getString(KEY_CLIPBOARD_HISTORY, "[]") ?: "[]"
        val result = mutableListOf<String>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val item: String = arr.optString(i, "")
                if (item.isNotEmpty()) result.add(item)
            }
        } catch (_: Exception) {
        }
        return result
    }

    fun addClipboardHistory(text: String) {
        val clean: String = text.trim()
        if (clean.isEmpty()) return
        val list: MutableList<String> = getClipboardHistory()
        list.remove(clean)
        list.add(0, clean)
        val trimmed: List<String> = if (list.size > 20) list.subList(0, 20) else list
        saveStringList(KEY_CLIPBOARD_HISTORY, trimmed)
    }

    private fun saveStringList(key: String, items: List<String>) {
        val arr = JSONArray()
        for (item in items) arr.put(item)
        prefs.edit().putString(key, arr.toString()).apply()
    }

    companion object {
        const val ACCENT_VIOLET = "violet"
        const val ACCENT_CYAN = "cyan"
        const val ACCENT_EMERALD = "emerald"
        const val ACCENT_PINK = "pink"

        private const val PREFS_NAME = "duyzz_manager_prefs"
        private const val KEY_SHOW_HIDDEN = "show_hidden_files"
        private const val KEY_SORT_OPTION = "sort_option"
        private const val KEY_FOLDERS_FIRST = "folders_first"
        private const val KEY_CONFIRM_DELETE = "confirm_delete"
        private const val KEY_GRID_MODE = "grid_mode"
        private const val KEY_ACCENT_THEME = "accent_theme"
        private const val KEY_APP_LOCK_ENABLED = "app_lock_enabled"
        private const val KEY_APP_LOCK_PIN = "app_lock_pin"
        private const val KEY_EDITOR_WORD_WRAP = "editor_word_wrap"
        private const val KEY_EDITOR_FONT_SIZE = "editor_font_size"
        private const val KEY_EDITOR_LINE_NUMBERS = "editor_line_numbers"
        private const val KEY_EDITOR_AUTO_COMPLETE = "editor_auto_complete"
        private const val KEY_EDITOR_TAB_SIZE = "editor_tab_size"
        private const val KEY_BOOKMARKS = "bookmarks_json"
        private const val KEY_LOCKED_FOLDERS = "locked_folders"
        private const val KEY_CLIPBOARD_HISTORY = "clipboard_history_json"
        private const val KEY_SCRATCHPAD = "scratchpad_text"
    }
}
