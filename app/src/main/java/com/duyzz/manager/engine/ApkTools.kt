package com.duyzz.manager.engine

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.jar.Attributes
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream
import java.util.jar.Manifest
import java.util.zip.ZipFile

data class ApkInfoReport(
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int,
    val targetSdk: Int,
    val permissions: List<String>,
    val dexFiles: List<String>
)

data class InstalledAppItem(
    val label: String,
    val packageName: String,
    val sourceApkPath: String
)

object ApkTools {

    @Suppress("DEPRECATION")
    suspend fun inspectApk(context: Context, apkFile: File): ApkInfoReport? = withContext(Dispatchers.IO) {
        val pm: PackageManager = context.packageManager
        val flags: Int = PackageManager.GET_PERMISSIONS
        val pkgInfo: PackageInfo = pm.getPackageArchiveInfo(apkFile.absolutePath, flags) ?: return@withContext null
        val appInfo: ApplicationInfo? = pkgInfo.applicationInfo
        appInfo?.sourceDir = apkFile.absolutePath
        appInfo?.publicSourceDir = apkFile.absolutePath

        val appName: String = appInfo?.loadLabel(pm)?.toString() ?: apkFile.nameWithoutExtension
        val verCode: Long = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.longVersionCode
        } else {
            pkgInfo.versionCode.toLong()
        }
        val minSdk: Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            appInfo?.minSdkVersion ?: 0
        } else {
            0
        }
        val targetSdk: Int = appInfo?.targetSdkVersion ?: 0
        val perms: List<String> = pkgInfo.requestedPermissions?.toList() ?: emptyList()

        val dexList = mutableListOf<String>()
        try {
            ZipFile(apkFile).use { zf ->
                val entries = zf.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.name.endsWith(".dex", ignoreCase = true)) {
                        dexList.add("${entry.name} (${entry.size} B)")
                    }
                }
            }
        } catch (_: Exception) {
        }

        ApkInfoReport(
            appName = appName,
            packageName = pkgInfo.packageName ?: "-",
            versionName = pkgInfo.versionName ?: "-",
            versionCode = verCode,
            minSdk = minSdk,
            targetSdk = targetSdk,
            permissions = perms,
            dexFiles = dexList
        )
    }

    suspend fun signApkDebug(sourceApk: File, outputApk: File): OperationResult = withContext(Dispatchers.IO) {
        try {
            val manifest = Manifest()
            manifest.mainAttributes[Attributes.Name.MANIFEST_VERSION] = "1.0"
            manifest.mainAttributes[Attributes.Name("Created-By")] = "Duyzz Manager v1.1.0 Debug Signer"

            val sfBuilder = StringBuilder()
            sfBuilder.append("Signature-Version: 1.0\r\n")
            sfBuilder.append("Created-By: Duyzz Manager v1.1.0\r\n\r\n")

            val buf = ByteArray(32 * 1024)
            ZipFile(sourceApk).use { zf ->
                JarOutputStream(FileOutputStream(outputApk)).use { jos ->
                    val entries = zf.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        val name: String = entry.name
                        if (name.startsWith("META-INF/", ignoreCase = true)) continue
                        if (entry.isDirectory) {
                            jos.putNextEntry(JarEntry(name))
                            jos.closeEntry()
                            continue
                        }
                        val digest = MessageDigest.getInstance("SHA-256")
                        jos.putNextEntry(JarEntry(name))
                        zf.getInputStream(entry).use { input ->
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                digest.update(buf, 0, read)
                                jos.write(buf, 0, read)
                            }
                        }
                        jos.closeEntry()
                        val hashB64: String = Base64.encodeToString(digest.digest(), Base64.NO_WRAP)
                        val attrs = Attributes()
                        attrs.putValue("SHA-256-Digest", hashB64)
                        manifest.entries[name] = attrs
                        sfBuilder.append("Name: ").append(name).append("\r\n")
                        sfBuilder.append("SHA-256-Digest: ").append(hashB64).append("\r\n\r\n")
                    }

                    jos.putNextEntry(JarEntry("META-INF/MANIFEST.MF"))
                    manifest.write(jos)
                    jos.closeEntry()

                    jos.putNextEntry(JarEntry("META-INF/DUYZZDBG.SF"))
                    jos.write(sfBuilder.toString().toByteArray(Charsets.UTF_8))
                    jos.closeEntry()
                }
            }
            OperationResult.Success("APK debug-signed disimpan ke: ${outputApk.name}")
        } catch (e: Exception) {
            if (outputApk.exists()) outputApk.delete()
            OperationResult.Error("Gagal menandatangani APK: ${e.localizedMessage}")
        }
    }

    @Suppress("DEPRECATION")
    suspend fun getInstalledUserApps(context: Context): List<InstalledAppItem> = withContext(Dispatchers.IO) {
        val pm: PackageManager = context.packageManager
        val apps: List<ApplicationInfo> = pm.getInstalledApplications(PackageManager.GET_META_DATA)
        val result = mutableListOf<InstalledAppItem>()
        for (app in apps) {
            val isSystem: Boolean = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            if (!isSystem && !app.sourceDir.isNullOrBlank()) {
                val label: String = app.loadLabel(pm).toString()
                result.add(InstalledAppItem(label, app.packageName, app.sourceDir))
            }
        }
        result.sortedBy { it.label.lowercase() }
    }

    suspend fun backupAppApk(app: InstalledAppItem, destDir: File): OperationResult = withContext(Dispatchers.IO) {
        try {
            if (!destDir.exists()) destDir.mkdirs()
            val safeName: String = app.label.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val outFile = File(destDir, "${safeName}_${app.packageName}.apk")
            FileInputStream(File(app.sourceApkPath)).use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output, 64 * 1024)
                }
            }
            OperationResult.Success("APK di-backup ke ${outFile.absolutePath}")
        } catch (e: Exception) {
            OperationResult.Error("Gagal backup APK: ${e.localizedMessage}")
        }
    }
}
