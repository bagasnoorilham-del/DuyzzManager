package com.duyzz.manager.ui

import android.text.InputType
import android.widget.EditText
import android.widget.Toast
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.duyzz.manager.R
import com.duyzz.manager.utils.PrefsManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder

object AppLockDialog {

    fun authenticate(
        activity: FragmentActivity,
        title: String,
        onSuccess: () -> Unit,
        onCancel: () -> Unit = {}
    ) {
        val biometricManager: BiometricManager = BiometricManager.from(activity)
        val canBiometric: Boolean = biometricManager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_WEAK
        ) == BiometricManager.BIOMETRIC_SUCCESS

        if (canBiometric) {
            val executor = ContextCompat.getMainExecutor(activity)
            val prompt = BiometricPrompt(activity, executor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    showPinDialog(activity, title, onSuccess, onCancel)
                }
            })
            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle("Gunakan sidik jari atau pilih PIN")
                .setNegativeButtonText("Gunakan PIN")
                .build()
            prompt.authenticate(info)
        } else {
            showPinDialog(activity, title, onSuccess, onCancel)
        }
    }

    private fun showPinDialog(
        activity: FragmentActivity,
        title: String,
        onSuccess: () -> Unit,
        onCancel: () -> Unit
    ) {
        val prefs = PrefsManager(activity)
        val input = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            hint = "Masukkan PIN"
            setTextColor(ContextCompat.getColor(activity, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(activity, R.color.text_secondary))
        }
        MaterialAlertDialogBuilder(activity)
            .setTitle(title)
            .setView(input)
            .setCancelable(false)
            .setPositiveButton("Buka") { _, _ ->
                if (input.text.toString().trim() == prefs.appLockPin) {
                    onSuccess()
                } else {
                    Toast.makeText(activity, "PIN salah.", Toast.LENGTH_SHORT).show()
                    onCancel()
                }
            }
            .setNegativeButton(R.string.action_cancel) { _, _ -> onCancel() }
            .show()
    }
}
