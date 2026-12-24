package com.ryhandd.searchscreenshot.ui

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Light or dark: like the phone, or always the same. [night] is what Android calls it, where "auto" means like the phone. */
enum class Theme(val night: Int) {
    PHONE(UiModeManager.MODE_NIGHT_AUTO),
    LIGHT(UiModeManager.MODE_NIGHT_NO),
    DARK(UiModeManager.MODE_NIGHT_YES),
}

/** How the user wants the app to look. */
class Looks(private val context: Context) {

    private val prefs = context.getSharedPreferences("looks", Context.MODE_PRIVATE)

    private val _theme = MutableStateFlow(prefs.getString(THEME, null).let { saved -> Theme.entries.find { it.name == saved } } ?: Theme.PHONE)
    val theme: StateFlow<Theme> = _theme.asStateFlow()

    init {
        // Android keeps a note of its own. Telling it again at every start makes sure that both say the same.
        tellAndroid()
    }

    fun use(theme: Theme) {
        prefs.edit { putString(THEME, theme.name) }
        _theme.value = theme
        tellAndroid()
    }

    /** The screen shown while the app starts comes from Android, which can be told about the choice since version 12. */
    private fun tellAndroid() {
        if (Build.VERSION.SDK_INT >= 31) context.getSystemService(UiModeManager::class.java).setApplicationNightMode(_theme.value.night)
    }

    private companion object {
        const val THEME = "theme"
    }
}
