package com.ryhandd.searchscreenshot.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ryhandd.searchscreenshot.R

/** The one filled button on a screen. */
@Composable
fun InkButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 52.dp),
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = palette.ink,
            contentColor = palette.paper,
            disabledContainerColor = palette.line,
            disabledContentColor = palette.muted,
        ),
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 14.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/** Back arrow, title, and maybe a button at the end. */
@Composable
fun TopBar(title: String, onBack: () -> Unit, end: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 6.dp).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onBack, Modifier.testTag("back")) { Icon(Icons.Back, stringResource(R.string.back), tint = palette.ink) }
        Text(title, Modifier.weight(1f).padding(start = 4.dp), style = MaterialTheme.typography.titleMedium, color = palette.ink)
        end()
    }
}

/** Whatever goes on beyond the edges of a row fades out there, so it is clear that there is more. Goes before the scrolling. */
fun Modifier.fadedEdges(scroll: ScrollState, background: Color) = drawWithContent {
    drawContent()
    val width = 26.dp.toPx()
    val clear = background.copy(alpha = 0f)
    if (scroll.canScrollBackward) {
        drawRect(Brush.horizontalGradient(listOf(background, clear), 0f, width), size = Size(width, size.height))
    }
    if (scroll.canScrollForward) {
        val left = size.width - width
        drawRect(Brush.horizontalGradient(listOf(clear, background), left, size.width), Offset(left, 0f), Size(width, size.height))
    }
}

/**
 * All choices side by side, with the marker on the chosen one. [tag] names each of them for the tests.
 * More than three take two rows when one of them does not fit into its field.
 */
@Composable
fun <T> Segments(options: List<T>, selected: T, label: @Composable (T) -> String, tag: (T) -> String, onSelect: (T) -> Unit) {
    val colors = palette
    val frame = RoundedCornerShape(14.dp)
    val field = RoundedCornerShape(10.dp)
    val style = MaterialTheme.typography.titleSmall
    val labels = options.map { label(it) }
    val measurer = rememberTextMeasurer()
    val longest = with(LocalDensity.current) { labels.maxOf { measurer.measure(it, style).size.width }.toDp() }
    val gap = 4.dp
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .clip(frame)
            .background(colors.surface)
            .border(1.dp, colors.line, frame)
            .padding(gap)
            .selectableGroup(),
    ) {
        val room = (maxWidth - gap * (options.size - 1)) / options.size - gap * 2
        val perRow = if (options.size > 3 && longest > room) 2 else options.size
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            for (row in options.indices.chunked(perRow)) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    for (i in row) {
                        val active = options[i] == selected
                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(field)
                                .then(if (active) Modifier.background(colors.marker).border(1.6.dp, colors.onMarker, field) else Modifier)
                                .testTag(tag(options[i]))
                                .selectable(active, role = Role.RadioButton) { onSelect(options[i]) }
                                .heightIn(min = 48.dp)
                                .padding(horizontal = gap, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(labels[i], style = style, color = if (active) colors.onMarker else colors.muted, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}

/** Text with a marker stroke over [marked], drawn once from left to right. */
@Composable
fun MarkedText(text: String, marked: String, style: TextStyle, modifier: Modifier = Modifier) {
    val colors = palette
    val from = text.indexOf(marked)
    val to = from + marked.length
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val swipe = remember { Animatable(0f) }
    LaunchedEffect(Unit) { swipe.animateTo(1f, tween(480, delayMillis = 240, easing = FastOutSlowInEasing)) }
    Text(
        text = buildAnnotatedString {
            append(text)
            if (from >= 0) addStyle(SpanStyle(color = colors.onMarker), from, to)
        },
        modifier = modifier.drawBehind {
            val lines = layout ?: return@drawBehind
            if (from < 0 || to > lines.layoutInput.text.length) return@drawBehind
            for (line in lines.getLineForOffset(from)..lines.getLineForOffset(to - 1)) {
                val first = maxOf(from, lines.getLineStart(line))
                val last = minOf(to, lines.getLineEnd(line, visibleEnd = true)) - 1
                if (last < first) continue
                val a = lines.getBoundingBox(first)
                val b = lines.getBoundingBox(last)
                val inset = a.height * 0.1f
                drawPath(markerPath(Rect(a.left, a.top + inset, b.right, a.bottom - inset), swipe.value), colors.marker)
            }
        },
        color = colors.ink,
        style = style,
        onTextLayout = { layout = it },
    )
}
