package com.ryhandd.searchscreenshot.ui

import androidx.annotation.StringRes
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.ryhandd.searchscreenshot.R
import com.ryhandd.searchscreenshot.core.Box as Area
import com.ryhandd.searchscreenshot.core.Cover
import com.ryhandd.searchscreenshot.core.Links
import com.ryhandd.searchscreenshot.core.Numbers
import com.ryhandd.searchscreenshot.core.Page
import com.ryhandd.searchscreenshot.core.QrContent
import com.ryhandd.searchscreenshot.core.lineAt
import com.ryhandd.searchscreenshot.data.Shot
import kotlinx.coroutines.launch

/** What was read from a picture, and what follows from it. Takes a moment for a very long one. */
@Immutable
data class Contents(val page: Page) {
    val text = page.text
    val links = Links.find(page)
    val numbers = Numbers.find(page)
    val codes = page.codes.orEmpty().map { QrContent.of(it.text) }
}

/** An open picture, what is known about it, and what the user is doing with it. */
@Stable
class Opened {
    var shot by mutableStateOf<Shot?>(null)
    var picture by mutableStateOf<Picture?>(null)

    /** Null until it has been read. */
    var contents by mutableStateOf<Contents?>(null)
        private set

    /** Reading it went wrong. */
    var failed by mutableStateOf(false)

    /** There is nothing to show any more. */
    var gone by mutableStateOf(false)

    /** Lines that were tapped to copy only those, by their place in the page. */
    var picked by mutableStateOf(emptySet<Int>())

    /** What is going to be black, by its place in [Cover.parts]. Null while nobody covers anything. */
    var covered by mutableStateOf<Set<Int>?>(null)

    /** The match that was jumped to last. */
    var jumpedTo by mutableIntStateOf(0)

    /** Says what was read. After a check that happens once more, and whatever was tapped by then stays tapped. */
    fun fill(new: Contents) {
        contents?.page?.let { old ->
            picked = Cover.again(picked, old, new.page).filterTo(LinkedHashSet()) { it < new.page.lines.size }
            covered = covered?.let { Cover.again(it, old, new.page) }
        }
        contents = new
    }
}

/** What can be done with an open picture. */
class PictureActions(
    val copy: (text: String, secret: Boolean) -> Unit,
    val links: (List<String>) -> Unit,
    val share: () -> Unit,
    /** Makes a copy on which these parts are black, and shares that one. */
    val shareCovered: suspend (List<Area>) -> Unit,
    /** Null for a picture that is not in the list. */
    val delete: (() -> Unit)? = null,
)

/** The picture with its panel below it, or beside it when the phone lies on its side. */
@Composable
fun PictureLayout(
    top: @Composable () -> Unit,
    picture: @Composable (Modifier) -> Unit,
    panel: @Composable (Modifier, perRow: Int) -> Unit,
) {
    val sides = WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal)
    BoxWithConstraints(Modifier.fillMaxSize().background(palette.paper).windowInsetsPadding(sides).statusBarsPadding()) {
        // Five words side by side do not fit when the letters are large.
        val large = LocalDensity.current.fontScale > 1.25f
        if (maxWidth > maxHeight && maxHeight < 480.dp) {
            Row(Modifier.fillMaxSize()) {
                picture(Modifier.weight(1f).fillMaxHeight().navigationBarsPadding().padding(12.dp))
                Column(Modifier.width(360.dp).fillMaxHeight()) {
                    top()
                    Spacer(Modifier.weight(1f))
                    panel(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 22.dp)), if (large) 3 else 5)
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                top()
                picture(Modifier.weight(1f).fillMaxWidth().padding(bottom = 12.dp))
                panel(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)), if (large) 3 else 5)
            }
        }
    }
}

/** The picture itself: to zoom, to pick lines from, and to cover parts of it. If there is none, [gone] is said instead. */
@Composable
fun PictureArea(opened: Opened, marks: List<Mark>, tag: String, @StringRes gone: Int, modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        val picture = opened.picture
        val page = opened.contents?.page
        val covered = opened.covered
        if (picture != null) {
            val about = opened.contents?.text?.take(500).orEmpty().ifEmpty { stringResource(R.string.screenshot) }
            ZoomImage(
                picture = picture,
                marks = if (covered == null) marks else emptyList(),
                current = opened.jumpedTo.coerceAtMost(maxOf(marks.lastIndex, 0)),
                picked = if (covered == null) opened.picked.mapNotNull { page?.lines?.getOrNull(it)?.box } else emptyList(),
                covered = remember(page, covered) {
                    if (page == null || covered == null) emptyList()
                    else Cover.parts(page).let { parts -> covered.mapNotNull(parts::getOrNull) }.map { Cover.area(it, page.width, page.height) }
                },
                onTap = { point ->
                    // As it is now, not as it was last drawn: a quick tap comes sooner than that.
                    val now = opened.contents?.page ?: return@ZoomImage
                    val black = opened.covered
                    if (black == null) now.lineAt(point.x, point.y)?.let { opened.picked = opened.picked.toggled(it) }
                    else Cover.at(now, point.x, point.y)?.let { opened.covered = black.toggled(it) }
                },
                modifier = Modifier.fillMaxSize().testTag(tag).semantics { contentDescription = about },
            )
        } else if (opened.gone) {
            Text(
                stringResource(gone),
                Modifier.padding(32.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = palette.muted,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private fun Set<Int>.toggled(one: Int) = if (one in this) this - one else this + one

// ---- panel ----

/**
 * What is known about the picture, and what can be done with it. [typed] was searched for and is there [matches] times.
 * [waiting] is said as long as the text is not there.
 */
@Composable
fun Panel(
    opened: Opened,
    typed: String,
    matches: Int,
    @StringRes waiting: Int,
    perRow: Int,
    actions: PictureActions,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .background(palette.surface)
            .navigationBarsPadding()
            .padding(start = 18.dp, end = 10.dp, top = 6.dp, bottom = 8.dp),
    ) {
        val contents = opened.contents
        val covered = opened.covered
        if (contents != null && covered != null) {
            Covering(contents.page, covered, onCancel = { opened.covered = null }, onShare = actions.shareCovered)
        } else {
            Status(opened, typed, matches, waiting)
            Chips(contents, actions.copy)
            Actions(opened, perRow, actions)
        }
    }
}

@Composable
private fun Status(opened: Opened, typed: String, matches: Int, @StringRes waiting: Int) {
    val colors = palette
    val page = opened.contents?.page
    val picked = opened.picked.size
    // After a check there may be fewer matches than before.
    val current = opened.jumpedTo.coerceAtMost(maxOf(matches - 1, 0))
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("status"), verticalAlignment = Alignment.CenterVertically) {
        val text = when {
            page == null -> stringResource(if (opened.failed) R.string.read_failed else waiting)
            page.lines.isEmpty() && page.codes.orEmpty().isNotEmpty() -> stringResource(R.string.only_code)
            page.lines.isEmpty() -> stringResource(R.string.no_text)
            picked > 0 -> stringResource(R.string.lines_picked, picked)
            matches > 0 -> stringResource(R.string.matches, matches)
            else -> stringResource(R.string.tap_to_pick)
        }
        val showsQuery = page != null && picked == 0 && matches > 0
        Text(
            buildAnnotatedString {
                append(text)
                if (showsQuery) {
                    append(' ')
                    withStyle(SpanStyle(color = colors.onMarker, background = colors.marker)) { append("\u00A0$typed\u00A0") }
                }
            },
            Modifier.weight(1f),
            style = if (showsQuery || picked > 0) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall,
            color = if (showsQuery || picked > 0) colors.ink else colors.muted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (picked > 0) {
            TextButton({ opened.picked = emptySet() }) { Text(stringResource(R.string.cancel), style = MaterialTheme.typography.labelMedium) }
        } else if (matches > 1) {
            Text("${current + 1}/$matches", Modifier.testTag("position"), style = MaterialTheme.typography.labelMedium, color = colors.muted)
            IconButton({ opened.jumpedTo = (current + matches - 1) % matches }, Modifier.testTag("previous")) {
                Icon(Icons.Up, stringResource(R.string.previous_match), tint = colors.ink)
            }
            IconButton({ opened.jumpedTo = (current + 1) % matches }, Modifier.testTag("next")) {
                Icon(Icons.Down, stringResource(R.string.next_match), tint = colors.ink)
            }
        }
    }
}

/** The numbers that matter and the contents of QR codes. A tap copies them the way a form accepts them. */
@Composable
private fun Chips(contents: Contents?, onCopy: (String, Boolean) -> Unit) {
    val scroll = rememberScrollState()
    Row(
        Modifier
            .fillMaxWidth()
            .animateContentSize()
            .fadedEdges(scroll, palette.surface)
            .horizontalScroll(scroll)
            .padding(end = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (contents == null) return@Row
        for (number in contents.numbers) Chip(stringResource(number.what.label), number.shown, "number") { onCopy(number.copy, false) }
        for (code in contents.codes) {
            Chip(stringResource(code.label, code.name).trim(), code.value, "code") { onCopy(code.value, code.what == QrContent.What.WIFI) }
        }
    }
}

@Composable
private fun Chip(label: String, value: String, tag: String, onCopy: () -> Unit) {
    val colors = palette
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .padding(top = 2.dp, bottom = 6.dp)
            .clip(shape)
            .border(1.dp, colors.line, shape)
            .testTag(tag)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.copy), onClick = onCopy)
            .heightIn(min = 48.dp)
            .padding(start = 12.dp, end = 10.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.widthIn(max = 230.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, style = MaterialTheme.typography.titleSmall, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Copy, null, Modifier.padding(start = 10.dp).size(18.dp), tint = colors.ink)
    }
}

@Composable
private fun Actions(opened: Opened, perRow: Int, actions: PictureActions) {
    val contents = opened.contents
    val picked = opened.picked
    val there = opened.picture != null
    FlowRow(Modifier.fillMaxWidth().padding(end = 8.dp), maxItemsInEachRow = perRow) {
        val lines = contents?.page?.lines.orEmpty()
        Action(Icons.Copy, stringResource(R.string.copy), "copy", lines.isNotEmpty()) {
            val page = contents?.page ?: return@Action
            actions.copy(if (picked.isEmpty()) contents.text else page.copy(lines = picked.sorted().mapNotNull(lines::getOrNull)).text, false)
            opened.picked = emptySet()
        }
        Action(Icons.Link, stringResource(R.string.link), "link", contents?.links.orEmpty().isNotEmpty()) { actions.links(contents?.links.orEmpty()) }
        Action(Icons.Cover, stringResource(R.string.cover), "cover", there && contents != null && Cover.parts(contents.page).isNotEmpty()) {
            // Lines that are picked already are most likely the ones to hide.
            opened.covered = picked
            opened.picked = emptySet()
        }
        Action(Icons.Share, stringResource(R.string.share), "share", there, actions.share)
        if (actions.delete != null) Action(Icons.Delete, stringResource(R.string.delete), "delete", there, actions.delete)
    }
}

/** An icon with a word below it. */
@Composable
fun RowScope.Action(icon: ImageVector, label: String, tag: String, enabled: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .weight(1f)
            .clip(RoundedCornerShape(12.dp))
            .testTag(tag)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.38f)
            .heightIn(min = 60.dp)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = palette.ink)
        Spacer(Modifier.height(5.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = palette.ink, textAlign = TextAlign.Center, maxLines = 1)
    }
}

/** Takes the place of everything else in the panel while parts of the picture are being covered. */
@Composable
private fun Covering(page: Page, covered: Set<Int>, onCancel: () -> Unit, onShare: suspend (List<Area>) -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    Text(
        if (covered.isEmpty()) stringResource(R.string.cover_hint) else stringResource(R.string.cover_count, covered.size),
        Modifier.fillMaxWidth().padding(top = 10.dp, end = 8.dp).testTag("cover_status"),
        style = MaterialTheme.typography.bodySmall,
        color = palette.ink,
    )
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp, end = 8.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onCancel, Modifier.weight(1f).heightIn(min = 52.dp).testTag("cover_cancel")) {
            Text(stringResource(R.string.cancel), style = MaterialTheme.typography.labelLarge)
        }
        InkButton(
            stringResource(if (busy) R.string.cover_busy else R.string.share),
            Modifier.weight(1f).testTag("cover_share"),
            enabled = covered.isNotEmpty() && !busy,
        ) {
            scope.launch {
                busy = true
                try {
                    val parts = Cover.parts(page)
                    onShare(covered.mapNotNull(parts::getOrNull))
                } finally {
                    busy = false
                }
            }
        }
    }
}
