package com.duyzz.manager.ui

import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.SeekBar
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.duyzz.manager.R
import com.duyzz.manager.databinding.ActivitySettingsBinding
import com.duyzz.manager.utils.PrefsManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var prefs: PrefsManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PrefsManager(this)
        binding.btnSettingsBack.setOnClickListener { finish() }

        loadCurrentValues()
        bindListeners()
    }

    private fun loadCurrentValues() {
        val checkedAccent: Int = when (prefs.accentTheme) {
            PrefsManager.ACCENT_CYAN -> R.id.rbAccentCyan
            PrefsManager.ACCENT_EMERALD -> R.id.rbAccentEmerald
            PrefsManager.ACCENT_PINK -> R.id.rbAccentPink
            else -> R.id.rbAccentViolet
        }
        binding.rgAccentTheme.check(checkedAccent)
        binding.swGridMode.isChecked = prefs.isGridMode
        binding.swShowHidden.isChecked = prefs.showHiddenFiles
        binding.swConfirmDelete.isChecked = prefs.confirmDelete
        binding.swFoldersFirst.isChecked = prefs.foldersFirst
        binding.swAppLock.isChecked = prefs.appLockEnabled

        val fontInt: Int = prefs.editorFontSize.toInt().coerceIn(10, 24)
        binding.sbFontSize.progress = fontInt - 10
        binding.tvFontSizeLabel.text = "Ukuran Font Editor: ${fontInt}sp"

        binding.swWordWrap.isChecked = prefs.editorWordWrap
        binding.swLineNumbers.isChecked = prefs.editorLineNumbers
        binding.swAutoComplete.isChecked = prefs.editorAutoComplete
        binding.rgTabSize.check(if (prefs.editorTabSize == 2) R.id.rbTab2 else R.id.rbTab4)
    }

    private fun bindListeners() {
        binding.rgAccentTheme.setOnCheckedChangeListener { _, checkedId ->
            prefs.accentTheme = when (checkedId) {
                R.id.rbAccentCyan -> PrefsManager.ACCENT_CYAN
                R.id.rbAccentEmerald -> PrefsManager.ACCENT_EMERALD
                R.id.rbAccentPink -> PrefsManager.ACCENT_PINK
                else -> PrefsManager.ACCENT_VIOLET
            }
        }
        binding.swGridMode.setOnCheckedChangeListener { _, checked -> prefs.isGridMode = checked }
        binding.swShowHidden.setOnCheckedChangeListener { _, checked -> prefs.showHiddenFiles = checked }
        binding.swConfirmDelete.setOnCheckedChangeListener { _, checked -> prefs.confirmDelete = checked }
        binding.swFoldersFirst.setOnCheckedChangeListener { _, checked -> prefs.foldersFirst = checked }
        binding.swAppLock.setOnCheckedChangeListener { _, checked -> prefs.appLockEnabled = checked }

        binding.btnSetPin.setOnClickListener {
            val input = EditText(this).apply {
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
                hint = "Masukkan PIN baru (4-8 digit)"
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                setHintTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            }
            MaterialAlertDialogBuilder(this)
                .setTitle("Atur PIN Keamanan")
                .setView(input)
                .setPositiveButton("Simpan") { _, _ ->
                    val pin: String = input.text.toString().trim()
                    if (pin.length in 4..8) {
                        prefs.appLockPin = pin
                        Toast.makeText(this, "PIN keamanan disimpan.", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this, "PIN harus 4 hingga 8 digit.", Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton(R.string.action_cancel, null)
                .show()
        }

        binding.sbFontSize.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val sp: Int = progress + 10
                binding.tvFontSizeLabel.text = "Ukuran Font Editor: ${sp}sp"
                prefs.editorFontSize = sp.toFloat()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        binding.swWordWrap.setOnCheckedChangeListener { _, checked -> prefs.editorWordWrap = checked }
        binding.swLineNumbers.setOnCheckedChangeListener { _, checked -> prefs.editorLineNumbers = checked }
        binding.swAutoComplete.setOnCheckedChangeListener { _, checked -> prefs.editorAutoComplete = checked }
        binding.rgTabSize.setOnCheckedChangeListener { _, checkedId ->
            prefs.editorTabSize = if (checkedId == R.id.rbTab2) 2 else 4
        }
    }
}
