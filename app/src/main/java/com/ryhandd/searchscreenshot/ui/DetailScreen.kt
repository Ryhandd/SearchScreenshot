package com.ryhandd.searchscreenshot.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryhandd.searchscreenshot.R
import com.ryhandd.searchscreenshot.core.Matcher
import com.ryhandd.searchscreenshot.core.Query
import com.ryhandd.searchscreenshot.data.Shot
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** What leads out of the detail screen. */
class DetailActions(
    val back: () -> Unit,
    val copy: (text: String, secret: Boolean) -> Unit,
    val links: (List<String>) -> Unit,
    val share: (Uri) -> Unit,
    val delete: (Long) -> Unit,
    val coverFailed: () -> Unit,
)

/** One screenshot from close up. Its neighbours in the list are a swipe away. [opened] is where it starts. */
@Composable
fun DetailScreen(vm: MainViewModel, opened: Long, actions: DetailActions) {
    val typed by vm.text.collectAsStateWithLifecycle()
    val query = remember(typed) { Query.parse(typed) }

    var ids by remember { mutableStateOf(vm.neighbours(vm.current ?: opened)) }
    LaunchedEffect(Unit) { ids = vm.neighboursAgain(vm.current ?: opened) }
    val pager = remember(ids) { PagerState(ids.indexOf(vm.current ?: opened).coerceAtLeast(0)) { ids.size } }

    // Whoever comes first makes the entry: the page with the picture, or the panel below it.
    val pages = remember { HashMap<Long, Opened>() }
    LaunchedEffect(pager, pager.settledPage) {
        val here = pager.settledPage
        vm.current = ids[here]
        // Pictures take a lot of memory, so only those next to this one are kept.
        pages.keys.retainAll((here - 1..here + 1).mapNotNullTo(HashSet(), ids::getOrNull))
    }

    val id = ids[pager.currentPage]
    val one = pages.getOrPut(id) { Opened() }
    BackHandler(one.covered != null) { one.covered = null }

    PictureLayout(
        top = {
            TopBar(one.shot?.let { fullTime(it.taken) }.orEmpty(), actions.back) {
                one.shot?.let { shot -> StarButton(shot.star) { vm.star(listOf(shot.id), it) } }
            }
        },
        picture = { modifier ->
            HorizontalPager(
                state = pager,
                modifier = modifier,
                pageSpacing = 12.dp,
                beyondViewportPageCount = 1,
                key = { ids[it] },
                userScrollEnabled = one.covered == null,
            ) { index ->
                val away = abs(index - pager.currentPage)
                val page = pages.getOrPut(ids[index]) { Opened() }
                Load(vm, ids[index], page, away)
                PictureArea(page, marks(page, query), if (away == 0) "picture" else "neighbour", R.string.screenshot_gone, Modifier.fillMaxSize())
            }
        },
        panel = { modifier, perRow ->
            Panel(
                one, typed.trim(), marks(one, query).size, R.string.not_read_yet, perRow,
                PictureActions(
                    copy = actions.copy,
                    links = actions.links,
                    share = { actions.share(Shot.uriOf(id)) },
                    shareCovered = { parts -> vm.covered(Shot.uriOf(id), parts)?.let(actions.share) ?: actions.coverFailed() },
                    delete = { actions.delete(id) },
                ),
                modifier,
            )
        },
    )
}

/** Fills in what is known about a screenshot that is so many pages [away]. The one on the screen comes first, its neighbours after that. */
@Composable
private fun Load(vm: MainViewModel, id: Long, page: Opened, away: Int) {
    val scan by vm.scan.collectAsStateWithLifecycle()
    var turn by remember(page) { mutableStateOf(away == 0) }
    LaunchedEffect(page, away == 0) {
        if (away > 0) delay(250)
        turn = true
    }
    LaunchedEffect(page, turn, away > 1) {
        if (!turn || away > 1 || page.picture != null) return@LaunchedEffect
        page.picture = vm.images.open(Shot.uriOf(id))
        page.gone = page.picture == null
    }
    // A screenshot opened before it was read gets its text as soon as the scan is done with it, and once more after a check.
    LaunchedEffect(page, scan.version) {
        vm.shot(id)?.let { page.shot = it }
        val read = vm.page(id)
        if (read != null && read != page.contents?.page) page.contents = withContext(Dispatchers.Default) { Contents(read) }
    }
}

@Composable
private fun marks(one: Opened, query: Query): List<Mark> {
    val page = one.contents?.page
    val picture = one.picture
    return remember(page, picture, query) { if (page == null || picture == null) emptyList() else Matcher.find(page, query).map(picture::mark) }
}

@Composable
private fun StarButton(on: Boolean, onChange: (Boolean) -> Unit) {
    IconToggleButton(on, onChange, Modifier.testTag("star")) {
        if (on) Icon(Icons.StarFilled, null, tint = palette.marker)
        Icon(Icons.Star, stringResource(R.string.kind_star), tint = palette.ink)
    }
}
