package com.ryhandd.searchscreenshot.core

import kotlin.math.abs

/**
 * The OCR knows what a word says, but only guesses where it begins and ends, often half a letter off.
 * This moves the edges to the blank columns between the words, so the marker covers the word and nothing else.
 */
object Snap {

    /** The pixels have to go this far beyond the line on both sides, in line heights. */
    const val MARGIN = 0.9f

    /** An edge that would have to move further than this, in line heights, stays where it is. */
    private const val REACH = 0.6f

    /** The same for an edge where there is no doubt which space it belongs to. */
    private const val SURE_REACH = 1.1f

    /**
     * @param pixels the picture behind [line], row by row, each row [width] pixels long
     * @param left the column of the picture that the rows start at
     */
    fun words(line: Line, pixels: IntArray, left: Int, width: Int): Line {
        val height = line.box.height
        val inside = (line.box.left - left).coerceIn(0, width)..<(line.box.right - left).coerceIn(0, width)
        val ink = inkColumns(pixels, width, inside) ?: return line
        val spaces = spaces(blanks(ink), width, line.words.size - 1, height)
        val inner = spaces.filter { it.isInside(width) }
        // With as many spaces as there should be, it is clear which one lies between which words.
        val matched = inner.size == line.words.size - 1
        fun edge(x: Int, space: IntRange?, side: (IntRange) -> Int): Int =
            if (matched && space != null) listOf(left + side(space)).near(x, height * SURE_REACH)
            else spaces.map { left + side(it) }.near(x, height * REACH)
        val words = line.words.mapIndexed { i, word ->
            val box = word.box.copy(
                left = edge(word.box.left, inner.getOrNull(i - 1)) { it.last + 1 },
                right = edge(word.box.right, inner.getOrNull(i)) { it.first },
            )
            // A single "1" may well be much narrower than the guess, but only where the spaces leave no doubt.
            if (box.width * (if (matched) 20 else 2) > word.box.width) word.copy(box = box) else word
        }
        val inOrder = words.zipWithNext().all { (a, b) -> a.box.left < b.box.left && a.box.right < b.box.right }
        return if (inOrder) Line(words) else line
    }

    private fun List<Int>.near(x: Int, reach: Float) = minByOrNull { abs(it - x) }?.takeIf { abs(it - x) <= reach } ?: x

    /** For every column: is a part of a letter in it? Null when the text hardly differs from its background. */
    private fun inkColumns(pixels: IntArray, width: Int, inside: IntRange): BooleanArray? {
        val darkest = IntArray(width) { 255 }
        val lightest = IntArray(width)
        for (i in pixels.indices) {
            val p = pixels[i]
            val luma = ((p shr 16 and 0xFF) * 77 + (p shr 8 and 0xFF) * 150 + (p and 0xFF) * 29) shr 8
            val x = i % width
            if (luma < darkest[x]) darkest[x] = luma
            if (luma > lightest[x]) lightest[x] = luma
        }
        // A column of plain background has one colour from top to bottom, whatever that colour is.
        val text = inside.maxOfOrNull { lightest[it] - darkest[it] } ?: return null
        if (text < 30) return null
        return BooleanArray(width) { (lightest[it] - darkest[it]) * 4 > text }
    }

    /** Runs of columns without a letter. */
    private fun blanks(ink: BooleanArray): List<IntRange> {
        val runs = ArrayList<IntRange>()
        var start = -1
        for (x in 0..ink.size) {
            val blank = x < ink.size && !ink[x]
            if (blank && start < 0) start = x
            if (!blank && start >= 0) {
                runs += start..<x
                start = -1
            }
        }
        return runs
    }

    /** The [blanks] that separate words, not just letters. A line with [count] spaces has that many wide ones. */
    private fun spaces(blanks: List<IntRange>, width: Int, count: Int, height: Int): List<IntRange> {
        val widths = blanks.filter { it.isInside(width) }.map { it.length }.sortedDescending()
        val narrowest = widths.getOrElse(count - 1) { 0 }
        val next = widths.getOrElse(count) { 0 }
        val clear = narrowest * 10 > next * 13
        val limit = (if (clear) (narrowest + next) / 2f else height * 0.22f).coerceIn(height * 0.12f, height * 0.3f)
        return blanks.filter { it.length >= limit }
    }

    private val IntRange.length get() = last - first + 1

    /** Not the blank margin at either end of the pixels. */
    private fun IntRange.isInside(width: Int) = first > 0 && last < width - 1
}
