package com.ryhandd.searchscreenshot.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

/** Pixel box in the coordinates of the original image. */
data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
    val centerX get() = (left + right) / 2
    val centerY get() = (top + bottom) / 2

    fun union(o: Box) =
        Box(minOf(left, o.left), minOf(top, o.top), maxOf(right, o.right), maxOf(bottom, o.bottom))

    fun offset(dx: Int, dy: Int) = Box(left + dx, top + dy, right + dx, bottom + dy)
}

data class Word(val text: String, val box: Box)

/** One line of text as the OCR saw it. Never empty. */
data class Line(val words: List<Word>) {
    val text: String = words.joinToString(" ") { it.text }
    val box: Box = words.map { it.box }.reduce(Box::union)

    /** The same line in an image that begins [dy] pixels higher up. */
    fun down(dy: Int) = if (dy == 0) this else Line(words.map { it.copy(box = it.box.offset(0, dy)) })
}

/** Everything the OCR read from one screenshot. */
data class Page(val width: Int, val height: Int, val lines: List<Line>) {

    /** Text for copying: rows top to bottom, a label and its value stay on one row. */
    val text: String
        get() = rows().joinToString("\n") { row -> row.joinToString(" ") { it.text } }

    fun rows(): List<List<Line>> {
        val rows = mutableListOf<MutableList<Line>>()
        for (line in lines.sortedBy { it.box.centerY }) {
            val row = rows.lastOrNull()
            if (row != null && sameRow(row.first().box, line.box)) row += line
            else rows += mutableListOf(line)
        }
        return rows.map { row -> row.sortedBy { it.box.left } }
    }

    private fun sameRow(a: Box, b: Box): Boolean {
        val overlap = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
        return overlap * 2 > minOf(a.height, b.height)
    }
}

/**
 * What reading a screenshot gave. The [doubtful] lines were only read once and may have mistakes. They are listed by their
 * index in the [page], just as the OCR saw them: a check that starts from the tidied line does not read as well.
 */
data class Draft(val page: Page, val doubtful: Map<Int, Line> = emptyMap())

/** Compact binary form of a [Page] for the database: about 16 bytes per word. */
object PageCodec {
    private const val VERSION = 1
    private const val MAX = 0xFFFF

    fun encode(page: Page): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeByte(VERSION)
            out.writeInt(page.width)
            out.writeInt(page.height)
            out.writeInt(page.lines.size)
            for (line in page.lines) {
                out.writeInt(line.words.size)
                for (word in line.words) {
                    out.writeUTF(word.text)
                    with(word.box) { intArrayOf(left, top, right, bottom) }
                        .forEach { out.writeChar(it.coerceIn(0, MAX)) }
                }
            }
        }
        return bytes.toByteArray()
    }

    fun decode(data: ByteArray): Page = DataInputStream(ByteArrayInputStream(data)).use { input ->
        val version = input.readByte().toInt()
        require(version == VERSION) { "Unknown page version $version" }
        val width = input.readInt()
        val height = input.readInt()
        val lines = List(input.readInt()) {
            Line(List(input.readInt()) {
                Word(
                    input.readUTF(),
                    Box(input.readChar().code, input.readChar().code, input.readChar().code, input.readChar().code),
                )
            })
        }
        Page(width, height, lines)
    }
}
