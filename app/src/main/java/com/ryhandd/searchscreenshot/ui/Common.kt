package com.ryhandd.searchscreenshot.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import com.ryhandd.searchscreenshot.R

/** The one filled button on a screen. */
@Composable
fun InkButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 52.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = palette.ink, contentColor = palette.paper),
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 14.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/** Back arrow and title. */
@Composable
fun TopBar(title: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onBack, Modifier.testTag("back")) { Icon(Icons.Back, stringResource(R.string.back), tint = palette.ink) }
        Text(title, Modifier.padding(start = 4.dp), style = MaterialTheme.typography.titleMedium, color = palette.ink)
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
