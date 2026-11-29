package com.duyzz.manager.model

enum class SortOption(val key: String) {
    NAME_ASC("name_asc"),
    NAME_DESC("name_desc"),
    SIZE_ASC("size_asc"),
    SIZE_DESC("size_desc"),
    DATE_DESC("date_desc"),
    DATE_ASC("date_asc"),
    EXTENSION("extension");

    companion object {
        fun fromKey(key: String?): SortOption {
            return entries.firstOrNull { it.key == key } ?: NAME_ASC
        }
    }
}
