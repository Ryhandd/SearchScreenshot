package com.ryhandd.searchscreenshot.data

import android.content.Context
import androidx.core.content.edit
import com.ryhandd.searchscreenshot.core.Recent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What was searched for lately. Like everything else it never leaves the phone. */
class History(context: Context) {

    private val prefs = context.getSharedPreferences("history", Context.MODE_PRIVATE)

    // The search field has a single line, so no search contains a line break.
    private val _searches = MutableStateFlow(prefs.getString(KEY, null)?.split('\n').orEmpty())
    val searches: StateFlow<List<String>> = _searches.asStateFlow()

    fun add(text: String) = keep(Recent.add(_searches.value, text))

    fun remove(text: String) = keep(_searches.value - text)

    fun clear() = keep(emptyList())

    private fun keep(searches: List<String>) {
        if (searches == _searches.value) return
        _searches.value = searches
        prefs.edit { if (searches.isEmpty()) remove(KEY) else putString(KEY, searches.joinToString("\n")) }
    }

    private companion object {
        const val KEY = "searches"
    }
}
