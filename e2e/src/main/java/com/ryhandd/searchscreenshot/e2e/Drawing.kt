package com.ryhandd.searchscreenshot.e2e

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import java.io.ByteArrayOutputStream
import kotlin.math.abs

/** A white picture with some lines of text on it, for what none of the samples shows. */
class Drawing(private vararg val lines: String) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(29, 33, 38); textSize = 44f }

    val bitmap: Bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888).also { bitmap ->
        val canvas = Canvas(bitmap).apply { drawColor(Color.WHITE) }
        lines.forEachIndexed { i, line -> canvas.drawText(line, LEFT, baseline(i), paint) }
    }

    private fun baseline(line: Int) = 200f + line * 130

    /** Where the letters of a line are. */
    fun line(i: Int): Rect = Rect().also { paint.getTextBounds(lines[i], 0, lines[i].length, it); it.offset(LEFT.toInt(), baseline(i).toInt()) }

    companion object {
        const val WIDTH = 1080
        const val HEIGHT = 1600
        private const val LEFT = 80f
    }
}

fun Bitmap.png(): ByteArray = ByteArrayOutputStream().also { compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

fun Bitmap.jpeg(): ByteArray = ByteArrayOutputStream().also { compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray()

fun ByteArray.bitmap(): Bitmap = checkNotNull(BitmapFactory.decodeByteArray(this, 0, size)) { "this is no picture" }

/** The same picture with something else on it. */
fun ByteArray.changed(change: Canvas.() -> Unit): ByteArray = bitmap().copy(Bitmap.Config.ARGB_8888, true).also { Canvas(it).change() }.png()

/** The brightest spot in a part of a picture, from 0 for black to 255. */
fun Bitmap.brightest(where: Rect): Int = pixels(where).maxOf { maxOf(Color.red(it), Color.green(it), Color.blue(it)) }

/** How different two pictures are outside of the [covered] parts: the largest difference of a spot, and the average. */
fun Bitmap.difference(other: Bitmap, covered: List<Rect>): Pair<Int, Float> {
    check(width == other.width && height == other.height) { "$width x $height, and ${other.width} x ${other.height}" }
    val all = Rect(0, 0, width, height)
    val mine = pixels(all)
    val theirs = other.pixels(all)
    var most = 0
    var sum = 0L
    var count = 0
    for (y in 0 until height) for (x in 0 until width) {
        if (covered.any { it.contains(x, y) }) continue
        val a = mine[y * width + x]
        val b = theirs[y * width + x]
        val difference = maxOf(abs(Color.red(a) - Color.red(b)), abs(Color.green(a) - Color.green(b)), abs(Color.blue(a) - Color.blue(b)))
        most = maxOf(most, difference)
        sum += difference
        count++
    }
    return most to sum.toFloat() / count
}

private fun Bitmap.pixels(where: Rect) = IntArray(where.width() * where.height()).also {
    getPixels(it, 0, where.width(), where.left, where.top, where.width(), where.height())
}
