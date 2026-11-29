package com.duyzz.manager.model

data class ArchiveEntryItem(
    val fullPath: String,
    val displayName: String,
    val isDirectory: Boolean,
    val size: Long
)
