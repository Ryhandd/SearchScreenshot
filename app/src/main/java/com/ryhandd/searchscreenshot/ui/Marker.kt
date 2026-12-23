package com.ryhandd.searchscreenshot.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

/** Grey and inverted, so light text on a dark background becomes dark text on a light one. */
private val Inverted = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            -0.299f, -0.587f, -0.114f, 0f, 255f,
            -0.299f, -0.587f, -0.114f, 0f, 255f,
            -0.299f, -0.587f, -0.114f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ),
)

/** Outline of a marker stroke over [text], slanted like a real one. [progress] is how far it has been drawn. */
fun markerPath(text: Rect, progress: Float = 1f): Path {
    val padX = text.height * 0.14f
    val padY = text.height * 0.08f
    val slant = text.height * 0.10f
    val left = text.left - padX
    val right = left + (text.width + padX * 2) * progress.coerceIn(0f, 1f)
    return Path().apply {
        if (progress <= 0f) return@apply
        moveTo(left + slant, text.top - padY)
        lineTo(right, text.top - padY)
        lineTo(right - slant, text.bottom + padY)
        lineTo(left, text.bottom + padY)
        close()
    }
}

/**
 * One marker stroke over [text]. The ink multiplies with the picture like a real marker, so letters stay readable.
 * [image] fills [imageArea] and is only needed to flip the colours where the text is light on dark.
 */
fun DrawScope.markerStroke(
    text: Rect,
    color: Color,
    progress: Float = 1f,
    image: ImageBitmap? = null,
    imageArea: Rect = Rect.Zero,
) {
    if (progress <= 0f || text.width <= 0f) return
    val stroke = markerPath(text, progress)
    if (image != null) {
        clipPath(stroke) {
            drawImage(
                image = image,
                dstOffset = IntOffset(imageArea.left.roundToInt(), imageArea.top.roundToInt()),
                dstSize = IntSize(imageArea.width.roundToInt(), imageArea.height.roundToInt()),
                colorFilter = Inverted,
            )
        }
    }
    drawPath(stroke, color, blendMode = BlendMode.Multiply)
}

/** Outline around a line the user picked for copying. */
fun DrawScope.pickedOutline(text: Rect, color: Color, width: Float) {
    val pad = text.height * 0.14f
    val area = text.inflate(pad)
    drawRoundRect(
        color = color,
        topLeft = Offset(area.left, area.top),
        size = area.size,
        cornerRadius = CornerRadius(width * 2),
        style = Stroke(width),
    )
}
