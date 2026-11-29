# Duyzz Manager v1.1.0

**All-in-One File Manager, Archive Extractor, Smart Code Editor & Dev Toolkit** untuk Android Native (Kotlin 2.2.21).

- **Package Name:** `com.duyzz.manager`
- **Version:** `1.1.0` (versionCode `2`)
- **Min SDK:** 24 | **Target / Compile SDK:** 34 | **Gradle:** 8.7 | **Kotlin:** 2.2.21
- **Developer:** Duyzz Developer (`@duyzz12` / `@duyzzxedit`) — [GitHub](https://github.com/bagasnoorilham-del) • [Telegram](https://t.me/duyzz12)

## Fitur Baru v1.1.0
1. **Navigasi Instan & Memory Cache:** Hapus auto-spinner `SwipeRefreshLayout` saat navigasi normal, tambah `HashMap<String, List<FileItem>>` cache per direktori + restore posisi scroll `RecyclerView` (`Parcelable`) secara instan.
2. **Smart Code Editor Pro:** Sora Editor autocomplete (JavaScript/Node.js, Luau Roblox, Python, HTML, CSS), realtime JSON/bracket/quote/WebView JS linter dengan jump-to-line, HTML & Markdown Live Preview + Console Log, Project Scaffolder (Telegraf, grammY, Baileys, Tailwind Web App, config.js, Luau), Formatter/Minifier, Hex Color Picker, dan File Diff.
3. **Mini Terminal, Git Quick Manager, Termux & WiFi Server:** Shell `ProcessBuilder` di direktori aktif + accessory bar, Run in Termux (`com.termux.RUN_COMMAND`), Git Quick Bar (`.git`), dan Local HTTP WiFi File Server (`:8080`).
4. **Dev Tools, Network Toolkit, SQLite & APK Tools:** REST API Client + Telegram Bot Control Center (`getMe`, `setWebhook`, `sendMessage`), Ping/Port Scanner/IP Checker, SQLite Viewer (`.db`/`.sqlite`), Crypto/Base64/URL/JWT/Regex/AES-256/QR Code Generator, APK Inspector + Debug Signer + App Backup.
5. **Power Utilities, Settings & About:** Storage Analyzer (`>50MB`), Batch Rename, Bookmarks, Clipboard History & Scratchpad, PIN/Biometric App Lock, 4 tema aksen Neon (Violet, Cyan, Emerald, Pink), mode List/Grid, dan halaman About resmi.

## Build Otomatis via GitHub Actions
Push isi folder `DuyzzManager/` ke branch `main` atau `master`, lalu unduh **`Duyzz-Manager-v1.1.0.apk`** di tab **Actions → Artifacts → Duyzz-Manager-v1.1.0-APK**.
