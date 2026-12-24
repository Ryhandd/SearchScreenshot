package com.ryhandd.searchscreenshot.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.ryhandd.searchscreenshot.core.Box
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Position of a picture inside the view. [scale] is screen pixels for each image pixel. */
@Stable
class ZoomState(private val width: Float, private val height: Float) {
    var view by mutableStateOf(Size.Zero)
        private set
    var scale by mutableFloatStateOf(0f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set

    val ready get() = scale > 0f

    private val whole get() = minOf(view.width / width, view.height / height)
    private val fullWidth get() = view.width / width

    /** The whole screenshot, or its full width when it is so tall that the whole would be a thin line. */
    val startScale get() = if (whole * width < view.width * 0.5f) fullWidth else whole
    private val maxScale get() = maxOf(fullWidth * 5f, whole * 5f)

    fun resize(size: Size, focus: Box?) {
        if (size == view || size.width <= 0f || size.height <= 0f) return
        val first = !ready
        // Whoever has not zoomed yet keeps seeing the whole picture when the view changes.
        val untouched = first || abs(scale - startScale) < startScale * 0.001f
        view = size
        if (untouched) scale = startScale
        scale = scale.coerceIn(whole, maxScale)
        offset = if (first) centred(focus, scale) else clamp(offset, scale)
    }

    /** Where the picture has to be for [box] to sit in the middle. Without a box: at the top. */
    fun centred(box: Box?, scale: Float): Offset {
        if (box == null) return clamp(Offset.Zero, scale)
        return clamp(Offset(view.width / 2 - box.centerX * scale, view.height / 2 - box.centerY * scale), scale)
    }

    fun moveTo(offset: Offset, scale: Float = this.scale) {
        this.scale = scale.coerceIn(whole, maxScale)
        this.offset = clamp(offset, this.scale)
    }

    fun zoom(factor: Float, around: Offset, pan: Offset) {
        val next = (scale * factor).coerceIn(whole, maxScale)
        moveTo(around - (around - offset) * (next / scale) + pan, next)
    }

    /** What a double tap at [point] leads to: closer, or back to the start. */
    fun toggled(point: Offset): Pair<Offset, Float> {
        val near = maxOf(fullWidth * 1.8f, startScale * 1.8f)
        val next = if (scale > startScale * 1.1f) startScale else near
        return clamp(point - (point - offset) * (next / scale), next) to next
    }

    /** False when there is nothing more of the picture on the side that a finger moving by [dx] would bring into view. */
    fun canMove(dx: Float): Boolean {
        val hidden = width * scale - view.width
        return hidden > 1f && if (dx > 0f) offset.x < -1f else offset.x > 1f - hidden
    }

    fun toImage(point: Offset) = (point - offset) / scale

    fun toView(box: Box) = Rect(
        offset.x + box.left * scale, offset.y + box.top * scale,
        offset.x + box.right * scale, offset.y + box.bottom * scale,
    )

    /** Never leaves a gap at an edge while the picture is larger than the view. */
    private fun clamp(o: Offset, scale: Float): Offset {
        val w = width * scale
        val h = height * scale
        return Offset(
            if (w <= view.width) (view.width - w) / 2 else o.x.coerceIn(view.width - w, 0f),
            if (h <= view.height) (view.height - h) / 2 else o.y.coerceIn(view.height - h, 0f),
        )
    }
}

/**
 * A picture with marker strokes over the matches, and black over what is [covered]. Pinch, drag and double tap to move
 * around, tap a line of text to pick it. Dragging sideways where the picture ends is left to whatever is around it.
 */
@Composable
fun ZoomImage(
    picture: Picture,
    marks: List<Mark>,
    current: Int,
    picked: List<Box>,
    covered: List<Box>,
    onTap: (Offset) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = palette
    val scope = rememberCoroutineScope()
    val zoom = remember(picture) { ZoomState(picture.width.toFloat(), picture.height.toFloat()) }
    val tiles = remember(picture) { mutableStateMapOf<Int, ImageBitmap>() }
    val swipe = remember(picture) { Animatable(0f) }
    var motion by remember { mutableStateOf<Job?>(null) }
    val tap by rememberUpdatedState(onTap)
    val focus = marks.getOrNull(current)?.box

    suspend fun glide(to: Offset, scale: Float) {
        val fromOffset = zoom.offset
        val fromScale = zoom.scale
        Animatable(0f).animateTo(1f, tween(280, easing = FastOutSlowInEasing)) {
            zoom.moveTo(lerp(fromOffset, to, value), fromScale + (scale - fromScale) * value)
        }
    }

    LaunchedEffect(picture, marks.isNotEmpty()) {
        if (marks.isNotEmpty()) swipe.animateTo(1f, tween(320, delayMillis = 80, easing = FastOutSlowInEasing))
    }
    // Derived, so that pinching does not recompose anything.
    val ready by remember(zoom) { derivedStateOf { zoom.ready } }
    LaunchedEffect(focus, ready) {
        if (focus != null && ready && !zoom.view.contains(zoom.toView(focus))) {
            glide(zoom.centred(focus, zoom.scale), zoom.scale)
        }
    }

    // Sharp tiles for the visible part of very tall screenshots.
    val visible by remember(picture) {
        derivedStateOf {
            if (picture.tiles == 0 || !zoom.ready || zoom.scale * picture.sample <= 1f) return@derivedStateOf IntRange.EMPTY
            val top = (-zoom.offset.y / zoom.scale / Picture.TILE).toInt()
            val bottom = ((zoom.view.height - zoom.offset.y) / zoom.scale / Picture.TILE).toInt()
            top.coerceIn(0, picture.tiles - 1)..bottom.coerceIn(0, picture.tiles - 1)
        }
    }
    LaunchedEffect(picture, visible) {
        tiles.keys.filter { it !in visible.first - 1..visible.last + 1 }.forEach { tiles.remove(it) }
        for (i in visible) if (i !in tiles) picture.tile(i)?.let { tiles[i] = it }
    }

    Canvas(
        modifier
            .clipToBounds()
            .onSizeChanged { zoom.resize(it.toSize(), focus) }
            .pointerInput(zoom) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    motion?.cancel()
                    val speed = VelocityTracker()
                    var moving = false
                    var leaving = false
                    var fingers = 1
                    var travelled = Offset.Zero
                    do {
                        val event = awaitPointerEvent()
                        fingers = maxOf(fingers, event.changes.count { it.pressed })
                        val pan = event.calculatePan()
                        travelled += pan
                        if (!moving && !leaving) {
                            if (fingers > 1) moving = true
                            else if (travelled.getDistance() > viewConfiguration.touchSlop) {
                                leaving = abs(travelled.x) > abs(travelled.y) && !zoom.canMove(travelled.x)
                                moving = !leaving
                            }
                        }
                        if (moving) {
                            val around = event.calculateCentroid(useCurrent = false)
                            if (around.isSpecified) zoom.zoom(event.calculateZoom(), around, pan)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                        event.changes.firstOrNull()?.let { speed.addPosition(it.uptimeMillis, it.position) }
                    } while (event.changes.any { it.pressed })
                    if (moving && fingers == 1) {
                        val v = speed.calculateVelocity()
                        motion = scope.launch {
                            Animatable(zoom.offset, Offset.VectorConverter)
                                .animateDecay(Offset(v.x, v.y), exponentialDecay(frictionMultiplier = 1.4f)) { zoom.moveTo(value) }
                        }
                    }
                }
            }
            .pointerInput(zoom) {
                detectTaps(
                    onTap = { point -> if (zoom.ready) tap(zoom.toImage(point)) },
                    onDoubleTap = { point ->
                        val (offset, scale) = zoom.toggled(point)
                        motion?.cancel()
                        motion = scope.launch { glide(offset, scale) }
                    },
                )
            },
    ) {
        if (!zoom.ready) return@Canvas
        val area = Rect(zoom.offset, Size(picture.width * zoom.scale, picture.height * zoom.scale))
        val corner = CornerRadius(14.dp.toPx())
        val shape = Path().apply { addRoundRect(RoundRect(area, corner)) }
        clipPath(shape) {
            drawIn(area, picture.base)
            for ((index, tile) in tiles) drawIn(zoom.toView(picture.tileBox(index)), tile)
            for (mark in marks) {
                markerStroke(zoom.toView(mark.box), colors.marker, swipe.value, picture.base.takeIf { mark.onDark }, area)
            }
        }
        drawPath(shape, colors.line, style = Stroke(1.dp.toPx()))
        if (marks.size > 1 && focus != null) pickedOutline(zoom.toView(focus), colors.ink, 2.dp.toPx())
        for (box in picked) {
            val text = zoom.toView(box)
            markerStroke(text, colors.marker.copy(alpha = 0.45f))
            pickedOutline(text, colors.marker, 2.5.dp.toPx())
        }
        for (box in covered) {
            val area = zoom.toView(box)
            drawRect(Color.Black, area.topLeft, area.size)
            // Only here, so that it can be seen on a dark picture. The copy has no such edge.
            drawRect(colors.marker, area.topLeft, area.size, style = Stroke(1.5.dp.toPx()))
        }
    }
}

/**
 * Tells one tap from two. Compose takes any two quick taps for a double tap, wherever they are, or drops the second one.
 * Here a double tap has to stay in its place, so whoever quickly taps one line after the other gets both of them.
 */
private suspend fun PointerInputScope.detectTaps(onTap: (Offset) -> Unit, onDoubleTap: (Offset) -> Unit) {
    val reach = 32.dp.toPx()
    fun samePlace(a: PointerInputChange, b: PointerInputChange) = (a.position - b.position).getDistance() < reach
    awaitEachGesture {
        awaitFirstDown().consume()
        var last = waitForUpOrCancellation()?.apply { consume() } ?: return@awaitEachGesture
        while (true) {
            val next = withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis) {
                var down = awaitFirstDown()
                // Some screens lose a finger for an instant, which is no second tap.
                while (samePlace(last, down) && down.uptimeMillis - last.uptimeMillis < viewConfiguration.doubleTapMinTimeMillis) down = awaitFirstDown()
                down.apply { consume() }
            }
            val double = next != null && samePlace(last, next)
            if (!double) onTap(last.position)
            if (next == null) return@awaitEachGesture
            val up = waitForUpOrCancellation()?.apply { consume() }
            if (double) {
                if (up != null) onDoubleTap(up.position) else onTap(last.position)
                return@awaitEachGesture
            }
            last = up ?: return@awaitEachGesture
        }
    }
}

private fun DrawScope.drawIn(area: Rect, image: ImageBitmap) = drawImage(
    image = image,
    dstOffset = IntOffset(area.left.roundToInt(), area.top.roundToInt()),
    dstSize = IntSize(area.width.roundToInt(), area.height.roundToInt()),
)

private fun Size.contains(r: Rect) = r.left >= 0f && r.top >= 0f && r.right <= width && r.bottom <= height
