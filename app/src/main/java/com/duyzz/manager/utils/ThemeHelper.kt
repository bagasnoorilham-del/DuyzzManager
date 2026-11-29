package com.duyzz.manager.utils

import android.content.Context
import android.graphics.Color

object ThemeHelper {

    fun getAccentColor(context: Context): Int {
        val prefs = PrefsManager(context)
        return when (prefs.accentTheme) {
            PrefsManager.ACCENT_VIOLET -> Color.parseColor("#7B2CBF")
            PrefsManager.ACCENT_EMERALD -> Color.parseColor("#10B981")
            PrefsManager.ACCENT_PINK -> Color.parseColor("#EC4899")
            else -> Color.parseColor("#00F5D4")
        }
    }
}
