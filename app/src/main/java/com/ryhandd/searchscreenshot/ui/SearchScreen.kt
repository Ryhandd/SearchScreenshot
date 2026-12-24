package com.ryhandd.searchscreenshot.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryhandd.searchscreenshot.R
import com.ryhandd.searchscreenshot.core.Crop
import com.ryhandd.searchscreenshot.core.Kind
import com.ryhandd.searchscreenshot.core.Period
import com.ryhandd.searchscreenshot.core.Query
import com.ryhandd.searchscreenshot.data.MediaScreens.Access
import com.ryhandd.searchscreenshot.data.Shot
import com.ryhandd.searchscreenshot.scan.Scanner
import kotlin.math.roundToInt

private val Side = 16.dp

@Composable
fun SearchScreen(
    vm: MainViewModel,
    onOpen: (Long) -> Unit,
    onSettings: () -> Unit,
    onPeriod: () -> Unit,
    onMoreAccess: () -> Unit,
) {
    val text by vm.text.collectAsStateWithLifecycle()
    val kind by vm.kind.collectAsStateWithLifecycle()
    val period by vm.period.collectAsStateWithLifecycle()
    val access by vm.access.collectAsStateWithLifecycle()
    val scan by vm.scan.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()

    val gallery = rememberLazyGridState()
    val strips = rememberLazyGridState()

    // A new search starts at the top. Results that only grew during a scan stay where they are,
    // and so does the gallery when a search is over.
    var shown by remember { mutableStateOf<Triple<Query, Kind?, Period>?>(null) }
    LaunchedEffect(results, kind) {
        val now = results?.let { Triple(it.query, kind, it.period) } ?: return@LaunchedEffect
        val before = shown
        shown = now
        if (before == null || before == now) return@LaunchedEffect
        strips.scrollToItem(0)
        if (before.second != now.second || before.third != now.third) gallery.scrollToItem(0)
    }

    // Going back leaves the search first, and only then the app.
    BackHandler(text.isNotEmpty() || kind != null || period != Period.All) {
        vm.type("")
        vm.clearFilters()
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(palette.paper)
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            .statusBarsPadding(),
    ) {
        SearchField(text, vm::type, onSettings)
        KindTabs(results, kind, vm::show)
        SummaryRow(results?.of(kind)?.size, results?.query?.isEmpty != false, period, onPeriod)
        if (access == Access.PARTIAL) PartialAccess(onMoreAccess)
        ScanProgress(scan)
        results?.let { found ->
            val list = found.of(kind)
            when {
                list.isNotEmpty() && found.query.isEmpty -> Gallery(vm, list, gallery, onOpen)
                list.isNotEmpty() -> Strips(vm, list, found.query, strips, onOpen)
                else -> NothingFound(found.query.isEmpty, text.trim(), kind != null || period != Period.All, scan, vm::clearFilters)
            }
        }
    }
}

// ---- top ----

@Composable
private fun SearchField(text: String, onType: (String) -> Unit, onSettings: () -> Unit) {
    val colors = palette
    val focus = LocalFocusManager.current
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
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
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
            IconButton({ onType("") }, Modifier.testTag("clear")) {
                Icon(Icons.Close, stringResource(R.string.search_clear), tint = colors.ink)
            }
        }
    }
}

@Composable
private fun KindTabs(results: Results?, selected: Kind?, onSelect: (Kind?) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .selectableGroup()
            .padding(horizontal = Side - 9.dp),
    ) {
        for (kind in listOf<Kind?>(null) + Kind.entries) {
            val count = results?.of(kind)?.size ?: 0
            val active = kind == selected
            val colors = palette
            val label = stringResource(kind?.label ?: R.string.kind_all)
            Row(
                Modifier
                    .testTag("kind_${kind?.name ?: "ALL"}")
                    .selectable(active, role = Role.Tab) { onSelect(kind) }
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
                Text(
                    if (active || results?.query?.isEmpty == false) "$label ${number(count)}" else label,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (active) colors.ink else colors.muted,
                )
            }
        }
    }
}

@Composable
private fun SummaryRow(count: Int?, everything: Boolean, period: Period, onPeriod: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = Side, end = Side - 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val text = when {
            count == null -> ""
            everything -> stringResource(R.string.count_all, number(count))
            else -> stringResource(R.string.count_found, number(count))
        }
        Text(text, Modifier.weight(1f).testTag("summary"), style = MaterialTheme.typography.bodySmall, color = palette.muted)
        Row(
            Modifier
                .clip(RoundedCornerShape(8.dp))
                .testTag("period")
                .clickable(role = Role.Button, onClick = onPeriod)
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

// ---- lists ----

@Composable
private fun listPadding(): PaddingValues {
    val bottom = WindowInsets.navigationBars.union(WindowInsets.ime).asPaddingValues().calculateBottomPadding()
    return PaddingValues(start = Side, end = Side, top = 4.dp, bottom = bottom + 24.dp)
}

/** Everything, newest first, grouped by month. */
@Composable
private fun Gallery(vm: MainViewModel, shots: List<Shot>, grid: LazyGridState, onOpen: (Long) -> Unit) {
    val months = remember(shots) { shots.groupBy { monthOf(it.taken) }.toList() }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(100.dp),
        state = grid,
        modifier = Modifier.fillMaxSize().testTag("gallery"),
        contentPadding = listPadding(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for ((month, group) in months) {
            item(key = month, span = { GridItemSpan(maxLineSpan) }, contentType = "month") {
                Text(
                    month,
                    Modifier.padding(top = 10.dp, bottom = 4.dp),
                    style = MaterialTheme.typography.titleSmall,
                    color = palette.ink,
                )
            }
            items(group, key = { it.id }, contentType = { "thumbnail" }) { shot -> Thumbnail(vm, shot, onOpen) }
        }
    }
}

@Composable
private fun Thumbnail(vm: MainViewModel, shot: Shot, onOpen: (Long) -> Unit) {
    val about = stringResource(R.string.screenshot_about, kindsText(shot.kinds), fullTime(shot.taken))
    BoxWithConstraints(
        Modifier
            .aspectRatio(0.58f)
            .clip(RoundedCornerShape(8.dp))
            .background(palette.surface)
            .border(1.dp, palette.line, RoundedCornerShape(8.dp))
            .testTag("thumbnail")
            .clickable(role = Role.Button) { onOpen(shot.id) }
            .semantics { contentDescription = about },
    ) {
        val width = constraints.maxWidth
        val image by produceState<ImageBitmap?>(null, shot.id, width) {
            value = vm.images.thumbnail(shot, width)
        }
        image?.let { Image(it, null, Modifier.fillMaxSize(), Alignment.TopCenter, ContentScale.Crop) }
    }
}

/** Search results: the piece of each screenshot around the match, with the marker over it. */
@Composable
private fun Strips(vm: MainViewModel, shots: List<Shot>, query: Query, grid: LazyGridState, onOpen: (Long) -> Unit) {
    val focus = LocalFocusManager.current
    // Scrolling through the results puts the keyboard away.
    val dragged by grid.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragged) { if (dragged) focus.clearFocus() }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(300.dp),
        state = grid,
        modifier = Modifier.fillMaxSize().testTag("strips"),
        contentPadding = listPadding(),
        horizontalArrangement = Arrangement.spacedBy(Side),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        items(shots, key = { it.id }, contentType = { "strip" }) { shot -> StripItem(vm, shot, query, onOpen) }
    }
}

@Composable
private fun StripItem(vm: MainViewModel, shot: Shot, query: Query, onOpen: (Long) -> Unit) {
    val colors = palette
    val shape = RoundedCornerShape(12.dp)
    var strip by remember(shot.id) { mutableStateOf<Strip?>(null) }
    val swipe = remember(shot.id) { Animatable(0f) }
    Column(
        Modifier
            .fillMaxWidth()
            .testTag("strip")
            .clip(shape)
            .clickable(role = Role.Button) { onOpen(shot.id) },
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f / Crop.RATIO)
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line, shape),
        ) {
            val width = constraints.maxWidth
            LaunchedEffect(shot.id, query, width) {
                strip = vm.images.strip(shot.id, query, width) ?: return@LaunchedEffect
                swipe.animateTo(1f, tween(260, easing = FastOutSlowInEasing))
            }
            strip?.let { s ->
                Canvas(Modifier.fillMaxSize()) {
                    val scale = size.width / s.crop.width
                    val area = Rect(0f, 0f, size.width, s.crop.height * scale)
                    drawImage(s.image, dstOffset = IntOffset.Zero, dstSize = IntSize(area.width.roundToInt(), area.height.roundToInt()))
                    for (mark in s.marks) {
                        val b = mark.box
                        val text = Rect(
                            (b.left - s.crop.left) * scale, (b.top - s.crop.top) * scale,
                            (b.right - s.crop.left) * scale, (b.bottom - s.crop.top) * scale,
                        )
                        markerStroke(text, colors.marker, swipe.value, s.image.takeIf { mark.onDark }, area)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 2.dp, end = 2.dp, top = 7.dp, bottom = 2.dp)) {
            val matches = strip?.matches ?: 0
            Text(
                kindsText(shot.kinds) + if (matches > 1) stringResource(R.string.more_matches, matches) else "",
                Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(shortTime(shot.taken), style = MaterialTheme.typography.bodySmall, color = colors.muted)
        }
    }
}

// ---- empty ----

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
            InkButton(stringResource(R.string.clear_filters), Modifier.testTag("clear_filters"), onClear)
        }
    }
}
