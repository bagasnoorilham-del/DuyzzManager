package com.duyzz.manager.model

import java.io.File

enum class ClipboardMode {
    COPY,
    CUT
}

data class ClipboardState(
    val files: List<File>,
    val mode: ClipboardMode
) {
    val count: Int get() = files.size
    val isEmpty: Boolean get() = files.isEmpty()
}
