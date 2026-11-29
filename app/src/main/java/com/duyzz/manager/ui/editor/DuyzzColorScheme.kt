package com.duyzz.manager.ui.editor

import android.graphics.Color
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme

class DuyzzColorScheme : EditorColorScheme(true) {

    override fun applyDefault() {
        super.applyDefault()
        setColor(WHOLE_BACKGROUND, Color.parseColor("#0B0F19"))
        setColor(LINE_NUMBER_BACKGROUND, Color.parseColor("#101624"))
        setColor(LINE_NUMBER_PANEL, Color.parseColor("#101624"))
        setColor(LINE_NUMBER_PANEL_TEXT, Color.parseColor("#F2F5FA"))
        setColor(CURRENT_LINE, Color.parseColor("#182136"))
        setColor(LINE_NUMBER, Color.parseColor("#64748B"))
        setColor(LINE_NUMBER_CURRENT, Color.parseColor("#00F5D4"))
        setColor(LINE_DIVIDER, Color.parseColor("#24304A"))

        setColor(TEXT_NORMAL, Color.parseColor("#E2E8F0"))
        setColor(KEYWORD, Color.parseColor("#C084FC"))
        setColor(LITERAL, Color.parseColor("#34D399"))
        setColor(COMMENT, Color.parseColor("#64748B"))
        setColor(OPERATOR, Color.parseColor("#00F5D4"))
        setColor(ANNOTATION, Color.parseColor("#FBBF24"))
        setColor(IDENTIFIER_NAME, Color.parseColor("#38BDF8"))
        setColor(FUNCTION_NAME, Color.parseColor("#00F5D4"))
        setColor(ATTRIBUTE_NAME, Color.parseColor("#38BDF8"))
        setColor(ATTRIBUTE_VALUE, Color.parseColor("#34D399"))
        setColor(HTML_TAG, Color.parseColor("#C084FC"))

        setColor(SELECTION_INSERT, Color.parseColor("#00F5D4"))
        setColor(SELECTION_HANDLE, Color.parseColor("#00F5D4"))
        setColor(SELECTED_TEXT_BACKGROUND, Color.parseColor("#2A3B5C"))
        setColor(MATCHED_TEXT_BACKGROUND, Color.parseColor("#3B2D5C"))
        setColor(BLOCK_LINE, Color.parseColor("#24304A"))
        setColor(BLOCK_LINE_CURRENT, Color.parseColor("#00F5D4"))
        setColor(SCROLL_BAR_THUMB, Color.parseColor("#334155"))
        setColor(SCROLL_BAR_THUMB_PRESSED, Color.parseColor("#00F5D4"))
        setColor(SCROLL_BAR_TRACK, Color.parseColor("#0B0F19"))
    }
}
