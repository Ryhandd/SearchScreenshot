package com.ryhandd.searchscreenshot.ui

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.ryhandd.searchscreenshot.App
import com.ryhandd.searchscreenshot.core.Box
import com.ryhandd.searchscreenshot.core.Kind
import com.ryhandd.searchscreenshot.core.Period
import com.ryhandd.searchscreenshot.core.Query
import com.ryhandd.searchscreenshot.data.Folder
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
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The tabs above the lists: everything, the favourites, and one for each kind. */
enum class Tab(val kind: Kind? = null) {
    ALL, STAR, TRANSACTION(Kind.TRANSACTION), RECEIPT(Kind.RECEIPT), CHAT(Kind.CHAT), LINK(Kind.LINK)
}

/** What a search found. [shots] is for all tabs, so each of them can show its own count. */
data class Results(val query: Query, val period: Period, val shots: List<Shot>) {
    private val byTab: Map<Tab, List<Shot>> = Tab.entries.associateWith { tab ->
        when (tab) {
            Tab.ALL -> shots
            Tab.STAR -> shots.filter { it.star }
            else -> shots.filter { tab.kind in it.kinds }
        }
    }

    fun of(tab: Tab): List<Shot> = byTab.getValue(tab)
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application, private val saved: SavedStateHandle) : AndroidViewModel(application) {

    private val app = application as App
    val images = Images(app, app.db)
    val lock get() = app.lock
    val looks get() = app.looks
    val scan get() = app.scanner.state
    val folders get() = app.folders.on
    val searches get() = app.history.searches

    /** True while there is more to read than anyone would wait for. */
    val longScan: Flow<Boolean> = scan.map { it.isLong }.distinctUntilChanged()

    /** Text in the search field. */
    val text: StateFlow<String> = saved.getStateFlow(TEXT, "")

    /** Media store id of the screenshot that was opened from a list. Swiping on from there does not change it. */
    val opened: StateFlow<Long?> = saved.getStateFlow(OPENED, null)

    /** The open screenshot that is on the screen right now. */
    var current: Long?
        get() = saved[CURRENT]
        set(id) {
            saved[CURRENT] = id
            app.scanner.prefer(id)
        }

    private val _tab = MutableStateFlow(Tab.ALL)
    val tab: StateFlow<Tab> = _tab.asStateFlow()

    private val _period = MutableStateFlow<Period>(Period.All)
    val period: StateFlow<Period> = _period.asStateFlow()

    private val _selected = MutableStateFlow<Set<Long>>(emptySet())

    /** Screenshots that were picked to do something with all of them at once. */
    val selected: StateFlow<Set<Long>> = _selected.asStateFlow()

    private val _access = MutableStateFlow(app.media.access)
    val access: StateFlow<Access> = _access.asStateFlow()

    /** Goes up at most about once a second, however fast the scan runs. */
    private val indexVersion: Flow<Int> = scan.map { it.version }.distinctUntilChanged().conflate().transform {
        emit(it)
        delay(800)
    }

    init {
        app.scanner.prefer(current)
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

    fun show(tab: Tab) {
        _tab.value = tab
    }

    fun show(period: Period) {
        _period.value = period
    }

    fun clearFilters() {
        _tab.value = Tab.ALL
        _period.value = Period.All
    }

    // ---- earlier searches ----

    /** The search led somewhere, so it may be wanted again. */
    fun remember(search: String) = app.history.add(search)

    fun forget(search: String) = app.history.remove(search)

    fun forgetAllSearches() = app.history.clear()

    // ---- one screenshot ----

    /** The list that the open screenshot is from, as it was then. Whatever happens to it, nothing jumps under the finger. */
    private var around: List<Long> = emptyList()

    fun open(id: Long, from: List<Long>) {
        around = from
        current = id
        saved[OPENED] = id
    }

    fun close() {
        saved[OPENED] = null
        current = null
    }

    /** The screenshots that can be reached by swiping, with the open one among them. */
    fun neighbours(id: Long): List<Long> = around.takeIf { id in it } ?: listOf(id)

    /** The same after Android had ended the app. Then the list has to be put together again. */
    suspend fun neighboursAgain(id: Long): List<Long> {
        if (id !in around) around = results.filterNotNull().first().of(tab.value).map { it.id }
        return neighbours(id)
    }

    suspend fun page(id: Long) = withContext(Dispatchers.IO) { app.db.page(id) }

    suspend fun shot(id: Long) = withContext(Dispatchers.IO) { app.db.shot(id) }

    suspend fun covered(picture: Uri, parts: List<Box>): Uri? = app.copies.covered(picture, parts)

    // ---- several screenshots ----

    fun toggle(id: Long) {
        _selected.value = if (id in _selected.value) _selected.value - id else _selected.value + id
    }

    fun select(ids: Collection<Long>) {
        _selected.value = ids.toSet()
    }

    fun star(ids: Collection<Long>, on: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            app.db.star(ids, on)
            app.scanner.changed()
        }
    }

    // ---- cleaning up ----

    /** Not null while the clean-up is open. */
    var cleanup by mutableStateOf<Cleanup?>(null)
        private set

    fun cleanUp() {
        cleanup = Cleanup(app.db, images)
    }

    fun cleanedUp() {
        cleanup = null
    }

    /** The phone moved these to its trash. */
    fun trashed(ids: Collection<Long>) {
        if (current in ids) close()
        _selected.value -= ids.toSet()
        viewModelScope.launch(Dispatchers.IO) {
            app.db.remove(ids)
            app.scanner.changed()
        }
    }

    /** They came back from the trash; reading them again takes a moment. */
    fun restored() = app.scanSoon()

    // ---- settings ----

    fun read(folder: Folder, on: Boolean) = app.read(folder, on)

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

    private companion object {
        const val TEXT = "text"
        const val OPENED = "opened"
        const val CURRENT = "current"
        const val NOTIFICATIONS = "notifications"
    }
}
