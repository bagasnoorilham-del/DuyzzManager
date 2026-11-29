package com.duyzz.manager.ui

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.duyzz.manager.databinding.ActivityDevToolsBinding
import com.duyzz.manager.engine.CryptoTools
import com.duyzz.manager.engine.LocalHttpServer
import com.google.android.material.tabs.TabLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

class DevToolsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDevToolsBinding
    private var lastQrBitmap: Bitmap? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDevToolsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnDevBack.setOnClickListener { finish() }

        setupTabs()
        setupRestAndTelegram()
        setupNetworkToolkit()
        setupSqliteViewer()
        setupCryptoAndQr()

        val initialDb: String? = intent.getStringExtra(EXTRA_SQLITE_PATH)
        if (!initialDb.isNullOrBlank()) {
            binding.devTabLayout.getTabAt(2)?.select()
            binding.etSqlitePath.setText(initialDb)
            openSqliteDatabase(initialDb)
        }
    }

    private fun setupTabs() {
        val titles: List<String> = listOf("REST & Telegram", "Network", "SQLite", "Crypto & QR")
        for (title: String in titles) {
            binding.devTabLayout.addTab(binding.devTabLayout.newTab().setText(title))
        }
        binding.devTabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                binding.panelRestApi.visibility = if (tab.position == 0) View.VISIBLE else View.GONE
                binding.panelNetwork.visibility = if (tab.position == 1) View.VISIBLE else View.GONE
                binding.panelSqlite.visibility = if (tab.position == 2) View.VISIBLE else View.GONE
                binding.panelCrypto.visibility = if (tab.position == 3) View.VISIBLE else View.GONE
            }
            override fun onTabUnselected(tab: TabLayout.Tab) = Unit
            override fun onTabReselected(tab: TabLayout.Tab) = Unit
        })
    }

    private fun setupRestAndTelegram() {
        val methods: Array<String> = arrayOf("GET", "POST")
        binding.spHttpMethod.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, methods)

        binding.btnSendRest.setOnClickListener {
            val url: String = binding.etApiUrl.text.toString().trim()
            val method: String = binding.spHttpMethod.selectedItem.toString()
            val headersRaw: String = binding.etApiHeaders.text.toString()
            val body: String = binding.etApiBody.text.toString()
            if (url.isEmpty()) {
                Toast.makeText(this, "Masukkan URL endpoint.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            runHttpRequest(method, url, headersRaw, body)
        }

        binding.btnTgGetMe.setOnClickListener {
            val token: String = binding.etTgToken.text.toString().trim()
            if (token.isEmpty()) {
                Toast.makeText(this, "Masukkan Bot Token.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            runHttpRequest("GET", "https://api.telegram.org/bot$token/getMe", "", "")
        }

        binding.btnTgWebhook.setOnClickListener {
            val token: String = binding.etTgToken.text.toString().trim()
            val webhookUrl: String = binding.etTgChatOrWebhook.text.toString().trim()
            if (token.isEmpty() || webhookUrl.isEmpty()) {
                Toast.makeText(this, "Isi Bot Token & Webhook URL.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val payload: String = JSONObject().put("url", webhookUrl).toString()
            runHttpRequest("POST", "https://api.telegram.org/bot$token/setWebhook", "Content-Type: application/json", payload)
        }

        binding.btnTgSend.setOnClickListener {
            val token: String = binding.etTgToken.text.toString().trim()
            val chatId: String = binding.etTgChatOrWebhook.text.toString().trim()
            val text: String = binding.etTgText.text.toString().trim()
            if (token.isEmpty() || chatId.isEmpty() || text.isEmpty()) {
                Toast.makeText(this, "Isi Token, Chat ID, dan Pesan.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val payload: String = JSONObject().put("chat_id", chatId).put("text", text).toString()
            runHttpRequest("POST", "https://api.telegram.org/bot$token/sendMessage", "Content-Type: application/json", payload)
        }
    }

    private fun runHttpRequest(method: String, urlStr: String, headersRaw: String, body: String) {
        binding.tvRestOutput.text = "Mengirim $method $urlStr …"
        lifecycleScope.launch {
            val response: String = withContext(Dispatchers.IO) {
                try {
                    val conn: HttpURLConnection = URL(urlStr).openConnection() as HttpURLConnection
                    conn.requestMethod = method
                    conn.connectTimeout = 10000
                    conn.readTimeout = 10000
                    for (line: String in headersRaw.lines()) {
                        val idx: Int = line.indexOf(':')
                        if (idx > 0) {
                            conn.setRequestProperty(line.substring(0, idx).trim(), line.substring(idx + 1).trim())
                        }
                    }
                    if (method == "POST") {
                        conn.doOutput = true
                        if (conn.getRequestProperty("Content-Type") == null) {
                            conn.setRequestProperty("Content-Type", "application/json")
                        }
                        conn.outputStream.use { out -> out.write(body.toByteArray(Charsets.UTF_8)) }
                    }
                    val code: Int = conn.responseCode
                    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                    val respText: String = stream?.bufferedReader()?.use { reader -> reader.readText() } ?: ""
                    "HTTP $code\n$respText"
                } catch (e: Exception) {
                    "Error: ${e.localizedMessage}"
                }
            }
            binding.tvRestOutput.text = response
        }
    }

    private fun setupNetworkToolkit() {
        binding.btnNetPing.setOnClickListener {
            val host: String = binding.etNetHost.text.toString().trim()
            if (host.isEmpty()) return@setOnClickListener
            binding.tvNetOutput.text = "Ping $host …"
            lifecycleScope.launch {
                val res: String = withContext(Dispatchers.IO) {
                    try {
                        val start: Long = System.currentTimeMillis()
                        val addr: InetAddress = InetAddress.getByName(host)
                        val reachable: Boolean = addr.isReachable(3000)
                        val elapsed: Long = System.currentTimeMillis() - start
                        "Host: ${addr.hostName}\nIP: ${addr.hostAddress}\nReachable: $reachable (${elapsed}ms)"
                    } catch (e: Exception) {
                        "Ping gagal: ${e.localizedMessage}"
                    }
                }
                binding.tvNetOutput.text = res
            }
        }

        binding.btnNetPortScan.setOnClickListener {
            val host: String = binding.etNetHost.text.toString().trim()
            if (host.isEmpty()) return@setOnClickListener
            val ports: List<Int> = listOf(22, 80, 443, 8080, 25565)
            binding.tvNetOutput.text = "Memindai port pada $host …"
            lifecycleScope.launch {
                val res: String = withContext(Dispatchers.IO) {
                    val sb = StringBuilder("Port Scan ($host):\n")
                    for (port: Int in ports) {
                        val isOpen: Boolean = try {
                            Socket().use { s: Socket ->
                                s.connect(InetSocketAddress(host, port), 1500)
                                true
                            }
                        } catch (_: Exception) {
                            false
                        }
                        sb.appendLine("Port $port : ${if (isOpen) "OPEN" else "CLOSED"}")
                    }
                    sb.toString()
                }
                binding.tvNetOutput.text = res
            }
        }

        binding.btnNetIpInfo.setOnClickListener {
            binding.tvNetOutput.text = "Memeriksa IP lokal & publik…"
            lifecycleScope.launch {
                val res: String = withContext(Dispatchers.IO) {
                    val localIp: String = LocalHttpServer.getLocalIpAddress()
                    val publicIp: String = try {
                        URL("https://api.ipify.org").readText().trim()
                    } catch (e: Exception) {
                        "Tidak dapat mengambil IP publik (${e.localizedMessage})"
                    }
                    "IP Lokal (WiFi): $localIp\nIP Publik: $publicIp"
                }
                binding.tvNetOutput.text = res
            }
        }
    }

    private fun setupSqliteViewer() {
        binding.btnOpenSqlite.setOnClickListener {
            val path: String = binding.etSqlitePath.text.toString().trim()
            if (path.isNotEmpty()) openSqliteDatabase(path)
        }
    }

    private fun openSqliteDatabase(path: String) {
        val file = File(path)
        if (!file.exists() || !file.isFile) {
            binding.tvSqliteOutput.text = "File database tidak ditemukan: $path"
            return
        }
        binding.sqliteTablesContainer.removeAllViews()
        lifecycleScope.launch {
            val tables: List<String> = withContext(Dispatchers.IO) {
                val list: MutableList<String> = mutableListOf()
                try {
                    val db: SQLiteDatabase = SQLiteDatabase.openDatabase(
                        file.absolutePath,
                        null,
                        SQLiteDatabase.OPEN_READONLY
                    )
                    db.use { database: SQLiteDatabase ->
                        val sql = "SELECT name FROM sqlite_master WHERE type='table' ORDER BY name"
                        database.rawQuery(sql, null).use { cursor: Cursor ->
                            while (cursor.moveToNext()) {
                                list.add(cursor.getString(0))
                            }
                        }
                    }
                } catch (e: Exception) {
                    list.add("ERROR: ${e.localizedMessage}")
                }
                list
            }
            if (tables.isEmpty()) {
                binding.tvSqliteOutput.text = "Tidak ada tabel di dalam database."
                return@launch
            }
            binding.tvSqliteOutput.text = "Ditemukan ${tables.size} tabel. Ketuk nama tabel untuk melihat data:"
            for (tableName: String in tables) {
                if (tableName.startsWith("ERROR:")) {
                    binding.tvSqliteOutput.text = tableName
                    continue
                }
                val btn = Button(this@DevToolsActivity).apply {
                    text = "Tabel: $tableName"
                    isAllCaps = false
                    setOnClickListener { loadSqliteTableRows(file, tableName) }
                }
                binding.sqliteTablesContainer.addView(btn)
            }
        }
    }

    private fun loadSqliteTableRows(dbFile: File, tableName: String) {
        lifecycleScope.launch {
            val rowsText: String = withContext(Dispatchers.IO) {
                try {
                    val sb = StringBuilder("Tabel: $tableName (maks 50 baris)\n\n")
                    val db: SQLiteDatabase = SQLiteDatabase.openDatabase(
                        dbFile.absolutePath,
                        null,
                        SQLiteDatabase.OPEN_READONLY
                    )
                    db.use { database: SQLiteDatabase ->
                        val safeTable: String = tableName.replace("]", "")
                        val sql = "SELECT * FROM [$safeTable] LIMIT 50"
                        database.rawQuery(sql, null).use { cursor: Cursor ->
                            val cols: Array<String> = cursor.columnNames
                            sb.appendLine(cols.joinToString(" | "))
                            sb.appendLine("-".repeat(40))
                            while (cursor.moveToNext()) {
                                val vals: List<String> = (0 until cols.size).map { idx: Int ->
                                    cursor.getString(idx) ?: "NULL"
                                }
                                sb.appendLine(vals.joinToString(" | "))
                            }
                        }
                    }
                    sb.toString()
                } catch (e: Exception) {
                    "Gagal membaca tabel $tableName: ${e.localizedMessage}"
                }
            }
            binding.tvSqliteOutput.text = rowsText
        }
    }

    private fun setupCryptoAndQr() {
        fun safeRun(action: () -> String) {
            try {
                binding.tvCryptoOutput.text = action()
            } catch (e: Exception) {
                binding.tvCryptoOutput.text = "Error: ${e.localizedMessage}"
            }
        }

        binding.btnB64Enc.setOnClickListener { safeRun { CryptoTools.base64Encode(binding.etCryptoInput.text.toString()) } }
        binding.btnB64Dec.setOnClickListener { safeRun { CryptoTools.base64Decode(binding.etCryptoInput.text.toString()) } }
        binding.btnUrlEnc.setOnClickListener { safeRun { CryptoTools.urlEncode(binding.etCryptoInput.text.toString()) } }
        binding.btnUrlDec.setOnClickListener { safeRun { CryptoTools.urlDecode(binding.etCryptoInput.text.toString()) } }
        binding.btnJwtDec.setOnClickListener { safeRun { CryptoTools.decodeJwt(binding.etCryptoInput.text.toString()) } }
        binding.btnRegexTest.setOnClickListener {
            safeRun { CryptoTools.testRegex(binding.etCryptoInput.text.toString(), binding.etCryptoKeyOrRegex.text.toString()) }
        }
        binding.btnHashes.setOnClickListener { safeRun { CryptoTools.hashAll(binding.etCryptoInput.text.toString()) } }
        binding.btnAesEnc.setOnClickListener {
            val pwd: String = binding.etCryptoKeyOrRegex.text.toString()
            if (pwd.isEmpty()) {
                Toast.makeText(this, "Masukkan password AES-256.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            safeRun { CryptoTools.aesEncrypt(binding.etCryptoInput.text.toString(), pwd) }
        }
        binding.btnAesDec.setOnClickListener {
            val pwd: String = binding.etCryptoKeyOrRegex.text.toString()
            if (pwd.isEmpty()) {
                Toast.makeText(this, "Masukkan password AES-256.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            safeRun { CryptoTools.aesDecrypt(binding.etCryptoInput.text.toString(), pwd) }
        }
        binding.btnQrGen.setOnClickListener {
            val text: String = binding.etCryptoInput.text.toString().trim()
            if (text.isEmpty()) {
                Toast.makeText(this, "Masukkan teks/URL untuk QR Code.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            try {
                val bmp: Bitmap = CryptoTools.generateQrBitmap(text)
                lastQrBitmap = bmp
                binding.ivQrPreview.setImageBitmap(bmp)
                binding.ivQrPreview.visibility = View.VISIBLE
                binding.btnSaveQr.visibility = View.VISIBLE
                binding.tvCryptoOutput.text = "QR Code berhasil dibuat."
            } catch (e: Exception) {
                binding.tvCryptoOutput.text = "Gagal membuat QR: ${e.localizedMessage}"
            }
        }
        binding.btnSaveQr.setOnClickListener {
            val bmp: Bitmap = lastQrBitmap ?: return@setOnClickListener
            try {
                val savedPath: String = CryptoTools.saveBitmapToGallery(this, bmp, "DuyzzQR_${System.currentTimeMillis()}")
                Toast.makeText(this, "QR disimpan ke $savedPath", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(this, "Gagal menyimpan QR: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
            }
        }
    }

    companion object {
        const val EXTRA_SQLITE_PATH = "extra_sqlite_path"
    }
}
