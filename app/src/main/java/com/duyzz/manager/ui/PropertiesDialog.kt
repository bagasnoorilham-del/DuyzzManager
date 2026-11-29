package com.duyzz.manager.ui

import android.content.Context
import android.view.LayoutInflater
import android.widget.Toast
import com.duyzz.manager.databinding.DialogPropertiesBinding
import com.duyzz.manager.engine.FileOperations
import com.duyzz.manager.utils.ChecksumUtils
import com.duyzz.manager.utils.FileUtils
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

object PropertiesDialog {

    fun show(context: Context, scope: CoroutineScope, file: File) {
        val binding = DialogPropertiesBinding.inflate(LayoutInflater.from(context))
        binding.tvPropName.text = file.name

        fun updateDetails(sizeBytes: Long) {
            val sb = StringBuilder()
            sb.appendLine("Path: ${file.absolutePath}")
            sb.appendLine("MIME: ${FileUtils.getMimeType(file)}")
            sb.appendLine("Ukuran (bytes): $sizeBytes bytes")
            sb.appendLine("Ukuran: ${FileUtils.formatSize(sizeBytes)}")
            sb.appendLine("Modifikasi: ${FileUtils.formatDate(file.lastModified())}")
            sb.append("Permission: ${FileUtils.getPermissionsRwx(file)}")
            binding.tvPropDetails.text = sb.toString()
        }

        val jobs = mutableListOf<Job>()

        if (file.isDirectory) {
            updateDetails(0L)
            binding.btnCalcMd5.isEnabled = false
            binding.btnCalcSha256.isEnabled = false
            binding.tvPropMd5.text = "MD5: (tidak tersedia untuk folder)"
            binding.tvPropSha256.text = "SHA-256: (tidak tersedia untuk folder)"
            jobs += scope.launch {
                val folderSize = FileOperations.calculateFolderSize(file)
                withContext(Dispatchers.Main) {
                    updateDetails(folderSize)
                }
            }
        } else {
            updateDetails(file.length())
        }

        binding.btnCopyPath.setOnClickListener {
            FileUtils.copyTextToClipboard(context, "File Path", file.absolutePath)
            Toast.makeText(context, "Path disalin ke clipboard.", Toast.LENGTH_SHORT).show()
        }

        binding.btnCalcMd5.setOnClickListener {
            binding.tvPropMd5.text = "MD5: Menghitung…"
            binding.btnCalcMd5.isEnabled = false
            jobs += scope.launch {
                try {
                    val hash = ChecksumUtils.md5(file)
                    withContext(Dispatchers.Main) {
                        binding.tvPropMd5.text = "MD5: $hash"
                        binding.btnCalcMd5.isEnabled = true
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        binding.tvPropMd5.text = "MD5: Gagal (${e.localizedMessage})"
                        binding.btnCalcMd5.isEnabled = true
                    }
                }
            }
        }

        binding.btnCalcSha256.setOnClickListener {
            binding.tvPropSha256.text = "SHA-256: Menghitung…"
            binding.btnCalcSha256.isEnabled = false
            jobs += scope.launch {
                try {
                    val hash = ChecksumUtils.sha256(file)
                    withContext(Dispatchers.Main) {
                        binding.tvPropSha256.text = "SHA-256: $hash"
                        binding.btnCalcSha256.isEnabled = true
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        binding.tvPropSha256.text = "SHA-256: Gagal (${e.localizedMessage})"
                        binding.btnCalcSha256.isEnabled = true
                    }
                }
            }
        }

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle("Properties")
            .setView(binding.root)
            .setPositiveButton("Tutup", null)
            .create()

        dialog.setOnDismissListener {
            jobs.forEach { it.cancel() }
        }
        dialog.show()
    }
}
