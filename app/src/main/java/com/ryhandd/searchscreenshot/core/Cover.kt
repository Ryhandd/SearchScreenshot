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
        page.lineAt(x, y) ?: page.codes.orEmpty().indexOfFirst { it.box.holds(x.toInt(), y.toInt()) }.takeIf { it >= 0 }?.plus(page.lines.size)

    /**
     * Where the [chosen] parts are after the picture was checked. Lines that turned out to be the squares of a QR code are gone
     * then, and all others move up. Without this, another line would become black than the one that was tapped.
     */
    fun again(chosen: Set<Int>, before: Page, after: Page): Set<Int> {
        val old = parts(before)
        val new = parts(after)
        return chosen.mapNotNullTo(LinkedHashSet()) { i ->
            val was = old.getOrNull(i) ?: return@mapNotNullTo null
            // The code takes the place of such a line, even if its middle is further away than the next line.
            new.indices.minWithOrNull(
                compareBy(
                    { !new[it].holds(was.centerX, was.centerY) },
                    { abs(new[it].centerX - was.centerX) + abs(new[it].centerY - was.centerY) },
                ),
            )
        }
    }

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
