package com.ryhandd.searchscreenshot.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryhandd.searchscreenshot.R
import com.ryhandd.searchscreenshot.core.Query
import com.ryhandd.searchscreenshot.core.Twins
import com.ryhandd.searchscreenshot.data.Shot
import com.ryhandd.searchscreenshot.data.ShotDb
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Finds what can go: twins, of which one is enough, and what is old. Lives as long as its screen is open. */
@Stable
class Cleanup(private val db: ShotDb, private val images: Images) {

    enum class Part { TWINS, OLD }

    var part by mutableStateOf(Part.TWINS)

    /** Groups that show the same, with the one to keep in front. Null while they are still being looked for. */
    var twins by mutableStateOf<List<List<Shot>>?>(null)
        private set
    private var found: List<List<Shot>>? = null
    private var pickedTwins by mutableStateOf(emptySet<Long>())

    /** Everything that is older than these [months] and no favourite, newest first. */
    var old by mutableStateOf(emptyList<Shot>())
        private set
    var months by mutableIntStateOf(6)
        private set
    private var pickedOld by mutableStateOf(emptySet<Long>())

    /** The whole index, by id and newest first. */
    private var known: Map<Long, Shot> = emptyMap()

    val picked: Set<Long> get() = if (part == Part.TWINS) pickedTwins else pickedOld

    /** The picked ones that can be seen on this part of the screen. Nothing else may be deleted from here. */
    val chosen: List<Shot> get() = (if (part == Part.TWINS) twins.orEmpty().flatten() else old).filter { it.id in picked }

    fun pick(ids: Set<Long>) {
        if (part == Part.TWINS) pickedTwins = ids else pickedOld = ids
    }

    fun toggle(id: Long) = pick(if (id in picked) picked - id else picked + id)

    /** The same text comes first, because it is known already. Only for what has a match there, the pictures are compared. */
    suspend fun findTwins() {
        if (found != null) return
        val groups = withContext(Dispatchers.IO) {
            val alike = LinkedHashMap<Int, MutableList<Shot>>()
            db.eachPage { shot, page ->
                ensureActive()
                alike.getOrPut(Twins.key(page, shot.size).hashCode()) { ArrayList(1) } += shot
            }
            alike.values.filter { it.size > 1 }.flatMap { shots -> Twins.groups(shots) { images.look(it.uri) } }
        }
        // Within a group the newest is in front already, unless there is a favourite.
        found = groups.map { group -> group.sortedByDescending { it.star } }.sortedByDescending { it.first().taken }
        pickedTwins = found.orEmpty().flatMap { it.drop(1) }.filterNot { it.star }.mapTo(HashSet()) { it.id }
        refresh()
    }

    /** Asks the index again, after something was deleted, came back, or became a favourite. */
    suspend fun refresh() {
        known = withContext(Dispatchers.IO) { db.search(Query.parse("")) }.associateBy { it.id }
        show()
    }

    fun olderThan(months: Int) {
        this.months = months
        show()
    }

    private fun show() {
        val limit = LocalDate.now().minusMonths(months.toLong()).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        old = known.values.filter { it.taken < limit && !it.star }
        // Whoever has lost all twins to the trash is no twin any more, until they are brought back.
        twins = found?.map { group -> group.mapNotNull { known[it.id] } }?.filter { it.size > 1 }
    }

    companion object {
        val MONTHS = listOf(3, 6, 12)
    }
}

/** What leads out of the clean-up. */
class CleanupActions(
    val back: () -> Unit,
    val open: (Long, List<Shot>) -> Unit,
    val delete: (List<Shot>) -> Unit,
)

@Composable
fun CleanupScreen(vm: MainViewModel, cleanup: Cleanup, actions: CleanupActions) {
    val scan by vm.scan.collectAsStateWithLifecycle()
    LaunchedEffect(cleanup, scan.version) { cleanup.refresh() }
    LaunchedEffect(cleanup) { cleanup.findTwins() }

    val shown = if (cleanup.part == Cleanup.Part.TWINS) cleanup.twins.orEmpty().flatten() else cleanup.old
    // Here a tap picks, because that is what this screen is for.
    val touch = Touch(cleanup.picked, picking = true, onTap = cleanup::toggle, onHold = { actions.open(it, shown) }, hold = R.string.open)

    Column(
        Modifier
            .fillMaxSize()
            .background(palette.paper)
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            .statusBarsPadding()
            .testTag("cleanup"),
    ) {
        TopBar(stringResource(R.string.cleanup), actions.back)
        Column(Modifier.padding(horizontal = Side)) {
            Segments(
                Cleanup.Part.entries, cleanup.part,
                label = { stringResource(if (it == Cleanup.Part.TWINS) R.string.cleanup_twins else R.string.cleanup_old) },
                tag = { "cleanup_${it.name}" },
                onSelect = { cleanup.part = it },
            )
        }
        if (cleanup.part == Cleanup.Part.TWINS) TwinList(vm.images, cleanup.twins, touch) else OldList(vm.images, cleanup, touch)
        DeleteBar(cleanup.chosen, actions.delete)
    }
}

@Composable
private fun ColumnScope.TwinList(images: Images, twins: List<List<Shot>>?, touch: Touch) {
    val area = Modifier.weight(1f)
    when {
        twins == null -> Hint(stringResource(R.string.cleanup_looking), area.testTag("cleanup_busy"))
        twins.isEmpty() -> Nothing(stringResource(R.string.cleanup_no_twins), stringResource(R.string.cleanup_no_twins_body), area)
        else -> LazyVerticalGrid(
            columns = GridCells.Adaptive(100.dp),
            modifier = area.fillMaxSize().testTag("twins"),
            contentPadding = listPadding(bar = true),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(key = "hint", span = { GridItemSpan(maxLineSpan) }, contentType = "hint") {
                Text(
                    stringResource(R.string.cleanup_twins_hint),
                    Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted,
                )
            }
            for (group in twins) {
                item(key = "g${group.first().id}", span = { GridItemSpan(maxLineSpan) }, contentType = "group") {
                    Text(
                        stringResource(R.string.cleanup_group, number(group.size)),
                        Modifier.padding(top = 10.dp, bottom = 4.dp).testTag("cleanup_group"),
                        style = MaterialTheme.typography.titleSmall,
                        color = palette.ink,
                    )
                }
                items(group, key = { it.id }, contentType = { "thumbnail" }) { shot ->
                    Thumbnail(images, shot, touch, note = if (shot.id in touch.picked) null else stringResource(R.string.cleanup_kept))
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.OldList(images: Images, cleanup: Cleanup, touch: Touch) {
    val grid = rememberLazyGridState()
    Column(Modifier.padding(start = Side, end = Side, top = 10.dp)) {
        Segments(
            Cleanup.MONTHS, cleanup.months,
            label = { stringResource(R.string.cleanup_months, it) },
            tag = { "cleanup_$it" },
            onSelect = cleanup::olderThan,
        )
    }
    val shots = cleanup.old
    if (shots.isEmpty()) {
        Nothing(stringResource(R.string.cleanup_no_old), stringResource(R.string.cleanup_no_old_body), Modifier.weight(1f))
        return
    }
    Row(Modifier.fillMaxWidth().padding(start = Side, end = Side - 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.cleanup_old_hint, number(shots.size)),
            Modifier.weight(1f).testTag("cleanup_count"),
            style = MaterialTheme.typography.bodySmall,
            color = palette.muted,
        )
        val all = cleanup.chosen.size == shots.size
        TextButton(
            onClick = { cleanup.pick(if (all) emptySet() else shots.mapTo(HashSet()) { it.id }) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("cleanup_all"),
        ) {
            Text(stringResource(if (all) R.string.select_none else R.string.select_all), style = MaterialTheme.typography.labelMedium)
        }
    }
    Gallery(images, shots, grid, touch, bar = true, Modifier.weight(1f))
}

@Composable
private fun Hint(text: String, modifier: Modifier) {
    Text(text, modifier.fillMaxWidth().padding(horizontal = Side, vertical = 28.dp), style = MaterialTheme.typography.bodyLarge, color = palette.muted)
}

@Composable
private fun Nothing(title: String, body: String, modifier: Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = Side, vertical = 28.dp).testTag("cleanup_nothing")) {
        Text(title, style = MaterialTheme.typography.headlineSmall, color = palette.ink)
        Spacer(Modifier.height(8.dp))
        Text(body, style = MaterialTheme.typography.bodyLarge, color = palette.muted)
    }
}

/** Says how many go and how much room that makes, so nobody deletes more than intended. */
@Composable
private fun DeleteBar(chosen: List<Shot>, onDelete: (List<Shot>) -> Unit) {
    Column(Modifier.fillMaxWidth().background(palette.surface).navigationBarsPadding().padding(horizontal = Side, vertical = 12.dp)) {
        InkButton(
            if (chosen.isEmpty()) stringResource(R.string.cleanup_pick)
            else stringResource(R.string.cleanup_delete, number(chosen.size), megabytes(chosen.sumOf { it.size })),
            Modifier.fillMaxWidth().testTag("cleanup_delete"),
            enabled = chosen.isNotEmpty(),
        ) { onDelete(chosen) }
    }
}
