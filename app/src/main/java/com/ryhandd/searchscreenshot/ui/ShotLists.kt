package com.ryhandd.searchscreenshot.ui

import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.ryhandd.searchscreenshot.R
import com.ryhandd.searchscreenshot.core.Crop
import com.ryhandd.searchscreenshot.core.Query
import com.ryhandd.searchscreenshot.data.Shot
import kotlin.math.roundToInt

/** Space between the lists and the edges of the screen. */
val Side = 16.dp

/** What a finger on a screenshot in a list does. While [picking], each of them shows whether it is among the [picked]. */
@Immutable
class Touch(
    val picked: Set<Long>,
    val picking: Boolean,
    val onTap: (Long) -> Unit,
    val onHold: (Long) -> Unit,
    @param:StringRes val hold: Int,
)

@Composable
private fun Modifier.touch(id: Long, touch: Touch) = this
    .combinedClickable(
        role = Role.Button,
        onLongClickLabel = stringResource(touch.hold),
        onLongClick = { touch.onHold(id) },
        onClick = { touch.onTap(id) },
    )
    .then(if (touch.picking) Modifier.semantics { selected = id in touch.picked } else Modifier)

/** Room at the end of a list. With a [bar] below it, that one keeps clear of the buttons of Android. */
@Composable
fun listPadding(bar: Boolean): PaddingValues {
    val bottom = WindowInsets.navigationBars.union(WindowInsets.ime).asPaddingValues().calculateBottomPadding()
    return PaddingValues(start = Side, end = Side, top = 4.dp, bottom = if (bar) 16.dp else bottom + 24.dp)
}

/** Screenshots in the order they come in, grouped by month. */
@Composable
fun Gallery(images: Images, shots: List<Shot>, grid: LazyGridState, touch: Touch, bar: Boolean, modifier: Modifier = Modifier) {
    val months = remember(shots) { shots.groupBy { monthOf(it.taken) }.toList() }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(100.dp),
        state = grid,
        modifier = modifier.fillMaxSize().testTag("gallery"),
        contentPadding = listPadding(bar),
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
            items(group, key = { it.id }, contentType = { "thumbnail" }) { shot -> Thumbnail(images, shot, touch) }
        }
    }
}

/** A small picture. The [note] is written over its lower edge. */
@Composable
fun Thumbnail(images: Images, shot: Shot, touch: Touch, note: String? = null) {
    val shape = RoundedCornerShape(8.dp)
    val about = stringResource(R.string.screenshot_about, kindsText(shot.kinds), fullTime(shot.taken)) +
        if (shot.star) ", " + stringResource(R.string.kind_star) else ""
    BoxWithConstraints(
        Modifier
            .aspectRatio(0.58f)
            .clip(shape)
            .background(palette.surface)
            .border(1.dp, palette.line, shape)
            .testTag("thumbnail")
            .touch(shot.id, touch)
            .semantics { contentDescription = about },
    ) {
        val width = constraints.maxWidth
        val image by produceState<ImageBitmap?>(null, shot.id, width) {
            value = images.thumbnail(shot, width)
        }
        image?.let { Image(it, null, Modifier.fillMaxSize(), Alignment.TopCenter, ContentScale.Crop) }
        if (note != null) {
            Text(
                note,
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(palette.paper).padding(vertical = 5.dp, horizontal = 8.dp),
                style = MaterialTheme.typography.labelSmall,
                color = palette.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (touch.picking) PickMark(shot.id in touch.picked, shape)
        // On a picture of any colour, so the dark outline stays in both themes.
        if (shot.star) StarMark(20.dp, palette.onMarker, Modifier.align(Alignment.TopStart).padding(5.dp))
    }
}

/** A frame and a tick for what is picked, an empty circle for what is not. */
@Composable
private fun BoxScope.PickMark(picked: Boolean, shape: Shape) {
    val colors = palette
    if (picked) Box(Modifier.matchParentSize().border(1.2.dp, colors.onMarker, shape).border(4.5.dp, colors.marker, shape))
    Box(
        Modifier
            .align(Alignment.TopEnd)
            .padding(7.dp)
            .size(24.dp)
            .background(if (picked) colors.marker else Color.White.copy(alpha = 0.55f), CircleShape)
            .border(1.6.dp, colors.onMarker, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (picked) Icon(Icons.Check, null, Modifier.size(17.dp), tint = colors.onMarker)
    }
}

/** The star of a favourite. */
@Composable
fun StarMark(size: Dp, outline: Color, modifier: Modifier = Modifier) {
    Box(modifier) {
        Icon(Icons.StarFilled, null, Modifier.size(size), tint = palette.marker)
        Icon(Icons.Star, null, Modifier.size(size), tint = outline)
    }
}

/** Search results: the piece of each screenshot around the match, with the marker over it. */
@Composable
fun Strips(images: Images, shots: List<Shot>, query: Query, grid: LazyGridState, touch: Touch, bar: Boolean, modifier: Modifier = Modifier) {
    val focus = LocalFocusManager.current
    // Scrolling through the results puts the keyboard away.
    val dragged by grid.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragged) { if (dragged) focus.clearFocus() }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(300.dp),
        state = grid,
        modifier = modifier.fillMaxSize().testTag("strips"),
        contentPadding = listPadding(bar),
        horizontalArrangement = Arrangement.spacedBy(Side),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        items(shots, key = { it.id }, contentType = { "strip" }) { shot -> StripItem(images, shot, query, touch) }
    }
}

@Composable
private fun StripItem(images: Images, shot: Shot, query: Query, touch: Touch) {
    val colors = palette
    val shape = RoundedCornerShape(12.dp)
    var strip by remember(shot.id) { mutableStateOf<Strip?>(null) }
    val swipe = remember(shot.id) { Animatable(0f) }
    Column(
        Modifier
            .fillMaxWidth()
            .testTag("strip")
            .clip(shape)
            .touch(shot.id, touch),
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
                strip = images.strip(shot.id, query, width) ?: return@LaunchedEffect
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
            if (touch.picking) PickMark(shot.id in touch.picked, shape)
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 2.dp, end = 2.dp, top = 7.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val matches = strip?.matches ?: 0
            Text(
                kindsText(shot.kinds) + if (matches > 1) stringResource(R.string.more_matches, matches) else "",
                Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (shot.star) StarMark(16.dp, colors.ink, Modifier.padding(end = 6.dp))
            Text(shortTime(shot.taken), style = MaterialTheme.typography.bodySmall, color = colors.muted)
        }
    }
}
