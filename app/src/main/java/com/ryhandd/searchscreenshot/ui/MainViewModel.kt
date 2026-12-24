package com.ryhandd.searchscreenshot.ui

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.ryhandd.searchscreenshot.App
import com.ryhandd.searchscreenshot.core.Kind
import com.ryhandd.searchscreenshot.core.Period
import com.ryhandd.searchscreenshot.core.Query
import com.ryhandd.searchscreenshot.data.MediaScreens.Access
import com.ryhandd.searchscreenshot.data.Shot
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What a search found. [shots] ignores the kind filter, so every tab can show its own count. */
data class Results(val query: Query, val period: Period, val shots: List<Shot>) {
    private val byKind: Map<Kind, List<Shot>> = Kind.entries.associateWith { k -> shots.filter { k in it.kinds } }

    fun of(kind: Kind?): List<Shot> = if (kind == null) shots else byKind.getValue(kind)
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application, private val saved: SavedStateHandle) : AndroidViewModel(application) {

    private val app = application as App
    val images = Images(app, app.db)
    val lock get() = app.lock
    val looks get() = app.looks
    val scan get() = app.scanner.state

    /** True while there is more to read than anyone would wait for. */
    val longScan: Flow<Boolean> = scan.map { it.isLong }.distinctUntilChanged()

    /** Text in the search field. */
    val text: StateFlow<String> = saved.getStateFlow(TEXT, "")

    /** Media store id of the opened screenshot. */
    val opened: StateFlow<Long?> = saved.getStateFlow(OPENED, null)

    private val _kind = MutableStateFlow<Kind?>(null)
    val kind: StateFlow<Kind?> = _kind.asStateFlow()

    private val _period = MutableStateFlow<Period>(Period.All)
    val period: StateFlow<Period> = _period.asStateFlow()

    private val _access = MutableStateFlow(app.media.access)
    val access: StateFlow<Access> = _access.asStateFlow()

    /** Goes up at most about once a second, however fast the scan runs. */
    private val indexVersion: Flow<Int> = scan.map { it.version }.distinctUntilChanged().conflate().transform {
        emit(it)
        delay(800)
    }

    init {
        app.scanner.prefer(opened.value)
    }

    /** Null until the first answer is there. */
    val results: StateFlow<Results?> =
        combine(text.debounce { if (it.isEmpty()) 0L else 120L }, period, indexVersion) { t, p, _ -> t to p }
            .mapLatest { (t, p) ->
                withContext(Dispatchers.IO) {
                    val query = Query.parse(t)
                    Results(query, p, app.db.search(query, p.range(LocalDate.now())))
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun type(value: String) {
        // Pasted text can have several lines, the search field has one.
        saved[TEXT] = value.replace('\n', ' ')
    }

    fun show(kind: Kind?) {
        _kind.value = kind
    }

    fun show(period: Period) {
        _period.value = period
    }

    fun clearFilters() {
        _kind.value = null
        _period.value = Period.All
    }

    fun open(id: Long?) {
        saved[OPENED] = id
        app.scanner.prefer(id)
    }

    /** Called whenever the app comes to the front, because access can change in the phone's settings. */
    fun refreshAccess() {
        _access.value = app.media.access
        if (_access.value != Access.NONE) app.startScanning()
    }

    /** The notification only shows how far a long scan is, so asking for it once is enough. */
    fun mayAskForNotifications(): Boolean {
        val asked = app.getSharedPreferences("asked", Context.MODE_PRIVATE)
        if (asked.getBoolean(NOTIFICATIONS, false) || app.getSystemService(NotificationManager::class.java).areNotificationsEnabled()) return false
        asked.edit { putBoolean(NOTIFICATIONS, true) }
        return true
    }

    suspend fun page(id: Long) = withContext(Dispatchers.IO) { app.db.page(id) }

    suspend fun shot(id: Long) = withContext(Dispatchers.IO) { app.db.shot(id) }

    /** The phone moved the screenshot to its trash. */
    fun trashed(id: Long) {
        if (opened.value == id) open(null)
        viewModelScope.launch(Dispatchers.IO) {
            app.db.remove(listOf(id))
            app.scanner.changed()
        }
    }

    /** The screenshot came back from the trash; reading it again takes a moment. */
    fun restored() = app.scanSoon()

    private companion object {
        const val TEXT = "text"
        const val OPENED = "opened"
        const val NOTIFICATIONS = "notifications"
    }
}
