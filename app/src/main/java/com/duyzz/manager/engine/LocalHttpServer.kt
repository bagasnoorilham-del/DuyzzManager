package com.duyzz.manager.engine

import com.duyzz.manager.utils.FileUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder

object LocalHttpServer {

    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null
    private var servedRoot: File? = null

    fun isRunning(): Boolean = serverSocket != null && !(serverSocket?.isClosed ?: true)

    fun getLocalIpAddress(): String {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        return addr.hostAddress ?: "127.0.0.1"
                    }
                }
            }
        } catch (_: Exception) {
        }
        return "127.0.0.1"
    }

    fun start(rootDir: File, port: Int = 8080): String {
        stop()
        servedRoot = rootDir
        val socket = ServerSocket(port)
        serverSocket = socket
        serverJob = CoroutineScope(Dispatchers.IO).launch {
            while (isActive && !socket.isClosed) {
                try {
                    val client: Socket = socket.accept()
                    launch { handleClient(client, rootDir) }
                } catch (_: Exception) {
                    break
                }
            }
        }
        return "http://${getLocalIpAddress()}:$port"
    }

    fun stop() {
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        serverJob?.cancel()
        serverJob = null
    }

    private fun handleClient(client: Socket, rootDir: File) {
        client.use { sock ->
            val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
            val requestLine: String = reader.readLine() ?: return
            val parts: List<String> = requestLine.split(" ")
            if (parts.size < 2) return
            val rawPath: String = URLDecoder.decode(parts[1].substringBefore("?"), "UTF-8")
            val relative: String = rawPath.trimStart('/')
            val target = File(rootDir, relative)
            val rootCanonical: String = rootDir.canonicalPath
            val targetCanonical: String = target.canonicalPath
            val out: OutputStream = sock.getOutputStream()

            if (targetCanonical != rootCanonical && !targetCanonical.startsWith(rootCanonical + File.separator)) {
                sendText(out, 403, "403 Forbidden")
                return
            }
            if (!target.exists()) {
                sendText(out, 404, "404 Not Found")
                return
            }
            if (target.isDirectory) {
                val html = buildString {
                    append("<!DOCTYPE html><html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'>")
                    append("<title>Duyzz WiFi Server</title><style>body{background:#121212;color:#F2F2F7;font-family:sans-serif;padding:16px}a{color:#A855F7;text-decoration:none}li{padding:6px 0;border-bottom:1px solid #2E2E32}</style></head><body>")
                    append("<h3>Duyzz Manager WiFi Server — /").append(relative).append("</h3><ul>")
                    if (relative.isNotEmpty()) {
                        val parentRel = relative.substringBeforeLast('/', "")
                        append("<li><a href='/").append(parentRel).append("'>.. (Kembali)</a></li>")
                    }
                    val children = target.listFiles()?.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() }) ?: emptyList()
                    for (child in children) {
                        val link = if (relative.isEmpty()) child.name else "$relative/${child.name}"
                        val suffix = if (child.isDirectory) "/" else " (${FileUtils.formatSize(child.length())})"
                        append("<li><a href='/").append(link).append("'>").append(child.name).append(suffix).append("</a></li>")
                    }
                    append("</ul></body></html>")
                }
                val bytes = html.toByteArray(Charsets.UTF_8)
                out.write("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\n\r\n".toByteArray())
                out.write(bytes)
                out.flush()
            } else {
                val mime: String = FileUtils.getMimeType(target)
                val header = "HTTP/1.1 200 OK\r\nContent-Type: $mime\r\nContent-Length: ${target.length()}\r\nContent-Disposition: inline; filename=\"${target.name}\"\r\n\r\n"
                out.write(header.toByteArray())
                FileInputStream(target).use { fis ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val read = fis.read(buf)
                        if (read <= 0) break
                        out.write(buf, 0, read)
                    }
                }
                out.flush()
            }
        }
    }

    private fun sendText(out: OutputStream, code: Int, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        out.write("HTTP/1.1 $code\r\nContent-Type: text/plain\r\nContent-Length: ${bytes.size}\r\n\r\n".toByteArray())
        out.write(bytes)
        out.flush()
    }
}
