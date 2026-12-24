package com.ryhandd.searchscreenshot.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Places with pictures that are no screenshots, but have text on them often enough. [paths] are patterns for SQL. */
enum class Folder(val paths: List<String>) {
    /** What was received and sent, of the normal app and the one for businesses. */
    WHATSAPP(listOf("%WhatsApp%Images/%", "Pictures/WhatsApp%")),
    DOWNLOAD(listOf("Download/%")),
}

/** Which folders are read besides the screenshots. None of them until the user turns it on. */
class Folders(context: Context) {

    private val prefs = context.getSharedPreferences("folders", Context.MODE_PRIVATE)

    private val _on = MutableStateFlow<Set<Folder>>(Folder.entries.filterTo(LinkedHashSet()) { prefs.getBoolean(it.name, false) })
    val on: StateFlow<Set<Folder>> = _on.asStateFlow()

    fun set(folder: Folder, on: Boolean) {
        prefs.edit { putBoolean(folder.name, on) }
        _on.value = if (on) _on.value + folder else _on.value - folder
    }
}
