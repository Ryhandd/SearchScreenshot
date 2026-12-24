package com.ryhandd.searchscreenshot.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryhandd.searchscreenshot.R
import com.ryhandd.searchscreenshot.core.Links
import com.ryhandd.searchscreenshot.core.Matcher
import com.ryhandd.searchscreenshot.core.Page
import com.ryhandd.searchscreenshot.core.Query
import com.ryhandd.searchscreenshot.data.Shot

/** What the user can do with an open screenshot. */
class DetailActions(
    val back: () -> Unit,
    val copy: (String) -> Unit,
    val links: (List<String>) -> Unit,
    val share: (Shot) -> Unit,
    val delete: (Shot) -> Unit,
)

@Composable
fun DetailScreen(vm: MainViewModel, id: Long, actions: DetailActions) {
    val typed by vm.text.collectAsStateWithLifecycle()
    val scan by vm.scan.collectAsStateWithLifecycle()
    val query = remember(typed) { Query.parse(typed) }

    var shot by remember(id) { mutableStateOf<Shot?>(null) }
    var page by remember(id) { mutableStateOf<Page?>(null) }
    var picture by remember(id) { mutableStateOf<Picture?>(null) }
    var gone by remember(id) { mutableStateOf(false) }
    LaunchedEffect(id) {
        shot = vm.shot(id)
        picture = vm.images.open(id)
        gone = picture == null
    }
    // A screenshot opened before it was read gets its text as soon as the scan is done with it, and once more after a check.
    LaunchedEffect(id, scan.version) { vm.page(id)?.let { page = it } }

    val marks = remember(page, picture, query) {
        val p = page
        val image = picture
        if (p == null || image == null) emptyList() else Matcher.find(p, query).map(image::mark)
    }
    val links = remember(page) { page?.let(Links::find).orEmpty() }
    var jumpedTo by remember(id, query) { mutableIntStateOf(0) }
    // After a check there may be fewer matches than before.
    val current = jumpedTo.coerceAtMost(maxOf(marks.lastIndex, 0))
    var picked by remember(id) { mutableStateOf(emptySet<Int>()) }

    Column(
        Modifier
            .fillMaxSize()
            .background(palette.paper)
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            .statusBarsPadding(),
    ) {
        TopBar(shot?.let { fullTime(it.taken) }.orEmpty(), actions.back)

        Box(Modifier.weight(1f).fillMaxWidth().padding(bottom = 12.dp), contentAlignment = Alignment.Center) {
            val image = picture
            when {
                image != null -> {
                    val about = page?.text?.take(500).orEmpty().ifEmpty { stringResource(R.string.screenshot) }
                    ZoomImage(
                        picture = image,
                        marks = marks,
                        current = current,
                        picked = picked.mapNotNull { page?.lines?.getOrNull(it)?.box },
                        onTap = { point -> page?.lineAt(point)?.let { picked = if (it in picked) picked - it else picked + it } },
                        modifier = Modifier.fillMaxSize().testTag("picture").semantics { contentDescription = about },
                    )
                }
                gone -> Text(
                    stringResource(R.string.screenshot_gone),
                    Modifier.padding(32.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.muted,
                    textAlign = TextAlign.Center,
                )
            }
        }

        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                .background(palette.surface)
                .navigationBarsPadding()
                .padding(start = 18.dp, end = 10.dp, top = 6.dp, bottom = 8.dp),
        ) {
            Status(page, typed.trim(), marks.size, current, picked.size, onJump = { jumpedTo = it }, onUnpick = { picked = emptySet() })
            val text = page?.let { p -> if (picked.isEmpty()) p.text else p.copy(lines = picked.sorted().map(p.lines::get)).text }.orEmpty()
            Row(Modifier.fillMaxWidth().padding(end = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Action(Icons.Copy, stringResource(if (picked.isEmpty()) R.string.copy_all else R.string.copy_picked), "copy", text.isNotEmpty()) {
                    actions.copy(text)
                    picked = emptySet()
                }
                Action(Icons.Link, stringResource(R.string.open_link), "link", links.isNotEmpty()) { actions.links(links) }
                Action(Icons.Share, stringResource(R.string.share), "share", shot != null && !gone) { shot?.let(actions.share) }
                Action(Icons.Delete, stringResource(R.string.delete), "delete", shot != null && !gone) { shot?.let(actions.delete) }
            }
        }
    }
}

@Composable
private fun Status(
    page: Page?,
    typed: String,
    matches: Int,
    current: Int,
    picked: Int,
    onJump: (Int) -> Unit,
    onUnpick: () -> Unit,
) {
    val colors = palette
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("status"), verticalAlignment = Alignment.CenterVertically) {
        val text = when {
            page == null -> stringResource(R.string.not_read_yet)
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
            TextButton(onUnpick) { Text(stringResource(R.string.cancel), style = MaterialTheme.typography.labelMedium) }
        } else if (matches > 1) {
            Text("${current + 1}/$matches", Modifier.testTag("position"), style = MaterialTheme.typography.labelMedium, color = colors.muted)
            IconButton({ onJump((current + matches - 1) % matches) }, Modifier.testTag("previous")) {
                Icon(Icons.Up, stringResource(R.string.previous_match), tint = colors.ink)
            }
            IconButton({ onJump((current + 1) % matches) }, Modifier.testTag("next")) {
                Icon(Icons.Down, stringResource(R.string.next_match), tint = colors.ink)
            }
        }
    }
}

@Composable
private fun RowScope.Action(icon: ImageVector, label: String, tag: String, enabled: Boolean, onClick: () -> Unit) {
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

/** The line under a finger, with some room for imprecise taps. */
private fun Page.lineAt(point: Offset): Int? = lines.indices
    .filter { i ->
        val b = lines[i].box
        val room = b.height * 0.4f
        point.x in b.left - room..b.right + room && point.y in b.top - room..b.bottom + room
    }
    .minByOrNull { kotlin.math.abs(lines[it].box.centerY - point.y) }
