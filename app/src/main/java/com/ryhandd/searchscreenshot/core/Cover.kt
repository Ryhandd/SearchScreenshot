package com.ryhandd.searchscreenshot.core

import kotlin.math.abs
import kotlin.math.roundToInt

/** What can be blacked out on a picture before it is shared: its lines of text, and after them its QR codes. */
object Cover {

    /** A letter can stick out of its box, and even a bit of it can give it away. */
    private const val ROOM = 0.18f

    /** Codes are much taller than letters, so for them that would be far too much. */
    private const val MOST_ROOM = 0.012f

    fun parts(page: Page): List<Box> = page.lines.map { it.box } + page.codes.orEmpty().map { it.box }

    /** The part under a finger, by its place in [parts]. */
    fun at(page: Page, x: Float, y: Float): Int? =
        page.lineAt(x, y) ?: page.codes.orEmpty().indexOfFirst { x.toInt() in it.box.left..it.box.right && y.toInt() in it.box.top..it.box.bottom }
            .takeIf { it >= 0 }?.plus(page.lines.size)

    /** All that has to be black so that nothing of [part] can be made out. */
    fun area(part: Box, width: Int, height: Int): Box {
        val room = minOf(part.height * ROOM, width * MOST_ROOM).roundToInt().coerceAtLeast(2)
        return Box(maxOf(part.left - room, 0), maxOf(part.top - room, 0), minOf(part.right + room, width), minOf(part.bottom + room, height))
    }
}

/** The line under a finger, by its place in the page. There is some room for imprecise taps. */
fun Page.lineAt(x: Float, y: Float): Int? = lines.indices
    .filter { i ->
        val box = lines[i].box
        val room = box.height * 0.4f
        x in box.left - room..box.right + room && y in box.top - room..box.bottom + room
    }
    .minByOrNull { abs(lines[it].box.centerY - y) }
