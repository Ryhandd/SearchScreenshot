package com.ryhandd.searchscreenshot.core

import kotlin.math.abs

/** Finds screenshots of the same screen, of which one is enough. */
object Twins {

    /** Size of the small grey pictures that are compared. */
    const val WIDTH = 32
    const val HEIGHT = 64

    /** The clock and the battery up there differ even when nothing else does. */
    private const val STATUS_BAR = 0.055f

    /** With less text than this, other pictures easily have the same. */
    private const val ENOUGH = 12

    /** From this difference in brightness on, out of 255, a spot shows something else. */
    private const val DIFFERENT = 20

    /**
     * What a screenshot shares with its twins: the text below the status bar, or the size of the file if there is hardly any.
     * It goes from top to bottom, because the OCR hands out the same lines in another order when the status bar looks different.
     * Letters that it mixes up count as the same one. Two digits never do, or another receipt could be taken for this one.
     * Whether they really are twins is only certain after a look at them, see [same].
     */
    fun key(page: Page, bytes: Long): String {
        val text = page.copy(lines = page.lines.filter { it.box.centerY > page.height * STATUS_BAR }).text
        val look = Norm.shapes(Norm.fold(text).filter(Char::isLetterOrDigit))
        return "${page.width}x${page.height}/" + if (look.length >= ENOUGH) look else "$bytes"
    }

    /** Compares two small grey pictures spot by spot, so one other sticker in a chat is enough to tell them apart. */
    fun same(a: ByteArray, b: ByteArray): Boolean {
        val first = Math.ceil((HEIGHT * STATUS_BAR).toDouble()).toInt() * WIDTH
        return a.size == b.size && (first until a.size).all { abs((a[it].toInt() and 0xFF) - (b[it].toInt() and 0xFF)) < DIFFERENT }
    }

    /** Splits [candidates] into groups of twins. Whoever has none is left out. */
    inline fun <T> groups(candidates: List<T>, look: (T) -> ByteArray?): List<List<T>> {
        val groups = ArrayList<Pair<ByteArray, MutableList<T>>>()
        for (one in candidates) {
            val picture = look(one) ?: continue
            val group = groups.find { same(it.first, picture) }
            if (group == null) groups += picture to mutableListOf(one) else group.second += one
        }
        return groups.map { it.second }.filter { it.size > 1 }
    }
}
