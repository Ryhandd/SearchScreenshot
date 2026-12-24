package com.ryhandd.searchscreenshot.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryhandd.searchscreenshot.R
import com.ryhandd.searchscreenshot.core.Period
import com.ryhandd.searchscreenshot.core.Query
import com.ryhandd.searchscreenshot.data.MediaScreens.Access
import com.ryhandd.searchscreenshot.data.Shot
import com.ryhandd.searchscreenshot.scan.Scanner
import kotlinx.coroutines.flow.first

/** What leads out of the search screen. */
class SearchActions(
    val open: (Long, List<Shot>) -> Unit,
    val settings: () -> Unit,
    val period: () -> Unit,
    val moreAccess: () -> Unit,
    val share: (List<Shot>) -> Unit,
    val delete: (List<Shot>) -> Unit,
)

@Composable
fun SearchScreen(vm: MainViewModel, actions: SearchActions) {
    val text by vm.text.collectAsStateWithLifecycle()
    val tab by vm.tab.collectAsStateWithLifecycle()
    val period by vm.period.collectAsStateWithLifecycle()
    val access by vm.access.collectAsStateWithLifecycle()
    val scan by vm.scan.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()
    val searches by vm.searches.collectAsStateWithLifecycle()
    val folders by vm.folders.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()

    val list = results?.of(tab).orEmpty()
    // Whatever is no longer in the list must not be deleted along with the rest.
    val picked = remember(list, selected) { if (selected.isEmpty()) emptyList() else list.filter { it.id in selected } }
    val picking = picked.isNotEmpty()

    val gallery = rememberLazyGridState()
    val strips = rememberLazyGridState()

    // A new search starts at the top. Results that only grew during a scan stay where they are,
    // and so does the gallery when a search is over.
    var shown by remember { mutableStateOf<Triple<Query, Tab, Period>?>(null) }
    LaunchedEffect(results, tab) {
        val now = results?.let { Triple(it.query, tab, it.period) } ?: return@LaunchedEffect
        val before = shown
        shown = now
        if (before == null || before == now) return@LaunchedEffect
        strips.scrollToItem(0)
        if (before.second != now.second || before.third != now.third) gallery.scrollToItem(0)
    }

    // Earlier searches are offered as long as the field waits for the first letter.
    val focus = LocalFocusManager.current
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    var typing by remember { mutableStateOf(false) }
    val remembering = typing && text.isEmpty() && searches.isNotEmpty()
    LaunchedEffect(remembering) {
        if (!remembering) return@LaunchedEffect
        // Whoever puts the keyboard away without typing anything wants the list back.
        val keyboard = snapshotFlow { ime.getBottom(density) > 0 }
        keyboard.first { it }
        keyboard.first { !it }
        focus.clearFocus()
    }

    // Going back leaves the search first, and only then the app. The last of these comes first.
    BackHandler(text.isNotEmpty() || tab != Tab.ALL || period != Period.All) {
        vm.type("")
        vm.clearFilters()
    }
    BackHandler(remembering) { focus.clearFocus() }
    BackHandler(picking) { vm.select(emptySet()) }

    val touch = Touch(
        picked = selected,
        picking = picking,
        onTap = { id ->
            if (picking) {
                vm.toggle(id)
            } else {
                vm.remember(text)
                actions.open(id, list)
            }
        },
        onHold = { id ->
            focus.clearFocus()
            vm.toggle(id)
        },
        hold = R.string.select,
    )

    Column(
        Modifier
            .fillMaxSize()
            .background(palette.paper)
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            .statusBarsPadding(),
    ) {
        if (picking) {
            SelectionBar(picked.size, onClose = { vm.select(emptySet()) }, onAll = { vm.select(list.map { it.id }) })
        } else {
            SearchField(
                text = text,
                onType = vm::type,
                onTyping = { typing = it },
                onSearch = {
                    vm.remember(text)
                    focus.clearFocus()
                },
                onClear = {
                    vm.type("")
                    if (ime.getBottom(density) == 0) focus.clearFocus()
                },
                onSettings = actions.settings,
            )
        }
        if (remembering) {
            SearchHistory(
                searches,
                onPick = {
                    vm.type(it)
                    vm.remember(it)
                    focus.clearFocus()
                },
                onForget = vm::forget,
                onForgetAll = vm::forgetAllSearches,
            )
        } else {
            // Another tab or date would hide what is picked, so they have to wait.
            Tabs(results, tab, !picking, vm::show)
            SummaryRow(results?.of(tab)?.size, results?.query?.isEmpty != false, folders.isNotEmpty(), period, !picking, actions.period)
            if (access == Access.PARTIAL) PartialAccess(actions.moreAccess)
            ScanProgress(scan)
            results?.let { found ->
                val area = Modifier.weight(1f)
                when {
                    list.isNotEmpty() && found.query.isEmpty -> Gallery(vm.images, list, gallery, touch, picking, area)
                    list.isNotEmpty() -> Strips(vm.images, list, found.query, strips, touch, picking, area)
                    tab == Tab.STAR && found.query.isEmpty && period == Period.All -> NoFavourites()
                    else -> NothingFound(found.query.isEmpty, text.trim(), tab != Tab.ALL || period != Period.All, scan, vm::clearFilters)
                }
            }
            if (picking) {
                val starred = picked.all { it.star }
                SelectionActions(
                    starred,
                    onShare = { actions.share(picked) },
                    onStar = {
                        vm.star(picked.map { it.id }, !starred)
                        vm.select(emptySet())
                    },
                    onDelete = { actions.delete(picked) },
                )
            }
        }
    }
}

// ---- top ----

@Composable
private fun SearchField(
    text: String,
    onType: (String) -> Unit,
    onTyping: (Boolean) -> Unit,
    onSearch: () -> Unit,
    onClear: () -> Unit,
    onSettings: () -> Unit,
) {
    val colors = palette
    var typedWidth by remember { mutableFloatStateOf(0f) }
    Row(
        Modifier
            .padding(start = Side, end = Side, top = 8.dp)
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface)
            .border(1.6.dp, colors.ink, RoundedCornerShape(16.dp))
            .padding(start = 16.dp, end = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Search, null, tint = colors.ink)
        Spacer(Modifier.width(12.dp))
        val hint = stringResource(R.string.search_hint)
        BasicTextField(
            value = text,
            onValueChange = onType,
            modifier = Modifier
                .weight(1f)
                .drawBehind {
                    // The marker lies under whatever is typed, and stops at the edge of the field.
                    val width = minOf(typedWidth, size.width)
                    if (width > 0f) {
                        val inset = size.height * 0.08f
                        drawPath(markerPath(Rect(0f, inset, width, size.height - inset)), colors.marker)
                    }
                }
                .onFocusChanged { onTyping(it.isFocused) }
                .testTag("search")
                .semantics { contentDescription = hint },
            singleLine = true,
            textStyle = MaterialTheme.typography.titleLarge.copy(color = colors.onMarker),
            cursorBrush = SolidColor(colors.ink),
            onTextLayout = { typedWidth = if (it.layoutInput.text.isEmpty()) 0f else it.getLineRight(0) - it.getLineLeft(0) },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Search,
            ),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            decorationBox = { field ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (text.isEmpty()) {
                        Text(hint, style = MaterialTheme.typography.bodyLarge, color = colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    field()
                }
            },
        )
        if (text.isEmpty()) {
            IconButton(onSettings, Modifier.testTag("settings")) {
                Icon(Icons.Settings, stringResource(R.string.settings), tint = colors.ink)
            }
        } else {
            IconButton(onClear, Modifier.testTag("clear")) {
                Icon(Icons.Close, stringResource(R.string.search_clear), tint = colors.ink)
            }
        }
    }
}

/** Takes the place of the search field, at the same size, while screenshots are being picked. */
@Composable
private fun SelectionBar(count: Int, onClose: () -> Unit, onAll: () -> Unit) {
    val colors = palette
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .padding(start = Side, end = Side, top = 8.dp)
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clip(shape)
            .background(colors.marker)
            .border(1.6.dp, colors.onMarker, shape)
            .padding(horizontal = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClose, Modifier.testTag("select_close")) {
            Icon(Icons.Close, stringResource(R.string.select_close), tint = colors.onMarker)
        }
        Text(
            stringResource(R.string.select_count, number(count)),
            Modifier.weight(1f).padding(start = 4.dp).testTag("selected").semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.titleMedium,
            color = colors.onMarker,
        )
        TextButton(onAll, Modifier.heightIn(min = 48.dp).testTag("select_all")) {
            Text(stringResource(R.string.select_all), style = MaterialTheme.typography.labelMedium, color = colors.onMarker)
        }
    }
}

/** What can be done with all picked screenshots at once. */
@Composable
private fun SelectionActions(starred: Boolean, onShare: () -> Unit, onStar: () -> Unit, onDelete: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
            .background(palette.surface)
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 8.dp),
    ) {
        Action(Icons.Share, stringResource(R.string.share), "share", true, onShare)
        Action(Icons.Star, stringResource(if (starred) R.string.star_remove else R.string.kind_star), "star", true, onStar)
        Action(Icons.Delete, stringResource(R.string.delete), "delete", true, onDelete)
    }
}

/** Earlier searches, the latest on top. */
@Composable
private fun SearchHistory(searches: List<String>, onPick: (String) -> Unit, onForget: (String) -> Unit, onForgetAll: () -> Unit) {
    val bottom = WindowInsets.navigationBars.union(WindowInsets.ime).asPaddingValues().calculateBottomPadding()
    LazyColumn(Modifier.fillMaxSize().testTag("history"), contentPadding = PaddingValues(top = 8.dp, bottom = bottom + 16.dp)) {
        item(key = "") {
            Row(Modifier.fillMaxWidth().padding(start = Side, end = Side - 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.history_title),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    color = palette.ink,
                )
                TextButton(onForgetAll, Modifier.heightIn(min = 48.dp).testTag("history_clear")) {
                    Text(stringResource(R.string.history_clear), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        items(searches, key = { it }) { search ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .testTag("history_entry")
                    .clickable(role = Role.Button) { onPick(search) }
                    .heightIn(min = 52.dp)
                    .padding(start = Side, end = Side - 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Clock, null, tint = palette.muted)
                Text(
                    search,
                    Modifier.weight(1f).padding(horizontal = 14.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                IconButton({ onForget(search) }, Modifier.testTag("history_remove")) {
                    Icon(Icons.Close, stringResource(R.string.history_remove, search), Modifier.size(20.dp), tint = palette.muted)
                }
            }
        }
    }
}

@Composable
private fun Tabs(results: Results?, selected: Tab, enabled: Boolean, onSelect: (Tab) -> Unit) {
    val scroll = rememberScrollState()
    Row(
        Modifier
            .fillMaxWidth()
            .fadedEdges(scroll, palette.paper)
            .horizontalScroll(scroll)
            .selectableGroup()
            .padding(horizontal = Side - 9.dp),
    ) {
        for (tab in Tab.entries) {
            val count = results?.of(tab)?.size ?: 0
            val active = tab == selected
            val colors = palette
            val label = stringResource(tab.label)
            // The last ones may be cut off on a narrow screen.
            val view = remember { BringIntoViewRequester() }
            LaunchedEffect(active) { if (active) view.bringIntoView() }
            Row(
                Modifier
                    .bringIntoViewRequester(view)
                    .testTag("kind_${tab.name}")
                    .selectable(active, enabled = enabled, role = Role.Tab) { onSelect(tab) }
                    .alpha(if (enabled || active) 1f else 0.45f)
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 9.dp)
                    .drawBehind {
                        if (active) {
                            val y = size.height - 9.dp.toPx()
                            drawRect(colors.marker, Offset(0f, y), Size(size.width, 4.dp.toPx()))
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val counted = active || results?.query?.isEmpty == false
                val color = if (active) colors.ink else colors.muted
                // The word "Favorit" would push the last tab off the screen of most phones.
                if (tab == Tab.STAR) {
                    Box(Modifier.padding(end = if (counted) 4.dp else 0.dp).size(20.dp)) {
                        if (active) Icon(Icons.StarFilled, null, tint = colors.marker)
                        Icon(Icons.Star, label, tint = color)
                    }
                }
                val text = listOfNotNull(label.takeIf { tab != Tab.STAR }, number(count).takeIf { counted }).joinToString(" ")
                if (text.isNotEmpty()) Text(text, style = MaterialTheme.typography.titleSmall, color = color)
            }
        }
    }
}

@Composable
private fun SummaryRow(count: Int?, everything: Boolean, mixed: Boolean, period: Period, enabled: Boolean, onPeriod: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = Side, end = Side - 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val text = when {
            count == null -> ""
            everything -> stringResource(if (mixed) R.string.count_all_mixed else R.string.count_all, number(count))
            else -> stringResource(if (mixed) R.string.count_found_mixed else R.string.count_found, number(count))
        }
        Text(text, Modifier.weight(1f).testTag("summary"), style = MaterialTheme.typography.bodySmall, color = palette.muted)
        Row(
            Modifier
                .clip(RoundedCornerShape(8.dp))
                .testTag("period")
                .clickable(enabled = enabled, role = Role.Button, onClick = onPeriod)
                .alpha(if (enabled) 1f else 0.45f)
                .heightIn(min = 48.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(periodText(period), style = MaterialTheme.typography.labelMedium, color = palette.ink)
            Icon(Icons.Down, null, Modifier.padding(start = 2.dp).size(18.dp), tint = palette.ink)
        }
    }
}

@Composable
private fun PartialAccess(onMoreAccess: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = Side, end = Side - 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.partial_access), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = palette.ink)
        TextButton(onMoreAccess) { Text(stringResource(R.string.partial_access_button), style = MaterialTheme.typography.labelMedium) }
    }
}

@Composable
private fun ScanProgress(scan: Scanner.State) {
    if (!scan.running || scan.total == 0) return
    val colors = palette
    val reading = scan.done < scan.total
    val finished = if (reading) scan.done else scan.total - scan.drafts
    Column(Modifier.fillMaxWidth().padding(start = Side, end = Side, bottom = 10.dp).testTag("progress")) {
        Text(
            if (reading) stringResource(R.string.scan_progress, number(scan.done), number(scan.total))
            else stringResource(R.string.scan_checking, number(scan.drafts)),
            style = MaterialTheme.typography.bodySmall,
            color = colors.ink,
        )
        if (scan.isLong) {
            Text(stringResource(R.string.scan_leave), style = MaterialTheme.typography.bodySmall, color = colors.muted)
        }
        Spacer(Modifier.height(6.dp))
        Canvas(Modifier.fillMaxWidth().height(4.dp)) {
            drawRect(colors.line)
            drawRect(colors.marker, size = Size(size.width * finished / scan.total, size.height))
        }
    }
}

// ---- empty ----

@Composable
private fun NoFavourites() {
    Column(Modifier.fillMaxWidth().padding(horizontal = Side, vertical = 36.dp).testTag("empty")) {
        Text(stringResource(R.string.empty_star_title), style = MaterialTheme.typography.headlineSmall, color = palette.ink)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.empty_star_body), style = MaterialTheme.typography.bodyLarge, color = palette.muted)
    }
}

@Composable
private fun NothingFound(everything: Boolean, typed: String, filtered: Boolean, scan: Scanner.State, onClear: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Side, vertical = 36.dp).testTag("empty")) {
        val title = if (everything && !filtered) R.string.empty_title else R.string.nothing_title
        val body = when {
            everything && !filtered -> stringResource(R.string.empty_body)
            everything -> stringResource(R.string.nothing_filtered)
            filtered -> stringResource(R.string.nothing_body_filtered, typed)
            else -> stringResource(R.string.nothing_body, typed)
        }
        Text(stringResource(title), style = MaterialTheme.typography.headlineSmall, color = palette.ink)
        Spacer(Modifier.height(8.dp))
        Text(body, style = MaterialTheme.typography.bodyLarge, color = palette.muted)
        if (scan.running && scan.done < scan.total) {
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.nothing_still_reading, number(scan.total - scan.done)),
                style = MaterialTheme.typography.bodyLarge,
                color = palette.muted,
            )
        }
        if (filtered) {
            Spacer(Modifier.height(16.dp))
            InkButton(stringResource(R.string.clear_filters), Modifier.testTag("clear_filters"), onClick = onClear)
        }
    }
}
