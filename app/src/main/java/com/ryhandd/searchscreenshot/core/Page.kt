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

    fun holds(x: Int, y: Int) = x in left..right && y in top..bottom
}

data class Word(val text: String, val box: Box)

/** One line of text as the OCR saw it. Never empty. */
data class Line(val words: List<Word>) {
    val text: String = words.joinToString(" ") { it.text }
    val box: Box = words.map { it.box }.reduce(Box::union)

    /** The same line in another place, or at another size. */
    fun moved(change: (Box) -> Box) = Line(words.map { it.copy(box = change(it.box)) })
}

/** A QR code: what it says, and where it is. */
data class Code(val text: String, val box: Box)

/** Everything that was read from one screenshot. [codes] is null as long as nobody has looked for any. */
data class Page(val width: Int, val height: Int, val lines: List<Line>, val codes: List<Code>? = emptyList()) {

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
data class Draft(val page: Page, val doubtful: Map<Int, Line> = emptyMap()) {

    /** Nothing is left to check, and nothing left to look for. */
    val isFinal get() = doubtful.isEmpty() && page.codes != null

    /** Now and then the OCR takes the squares of a QR code for letters. What a code says is known already, so those lines go. */
    fun withoutNoise(): Draft {
        val codes = page.codes.orEmpty().map { it.box }
        val kept = page.lines.indices.filter { i -> page.lines[i].box.let { line -> codes.none { it.holds(line.centerX, line.centerY) } } }
        if (kept.size == page.lines.size) return this
        return Draft(page.copy(lines = kept.map(page.lines::get)), kept.withIndex().mapNotNull { (now, before) -> doubtful[before]?.let { now to it } }.toMap())
    }
}

/** Compact binary form of a [Page] for the database: about 16 bytes per word. */
object PageCodec {
    /** Version 1 knew nothing of codes. */
    private const val VERSION = 2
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
                    out.writeBox(word.box)
                }
            }
            out.writeInt(page.codes?.size ?: -1)
            for (code in page.codes.orEmpty()) {
                out.writeUTF(code.text)
                out.writeBox(code.box)
            }
        }
        return bytes.toByteArray()
    }

    private fun DataOutputStream.writeBox(box: Box) =
        intArrayOf(box.left, box.top, box.right, box.bottom).forEach { writeChar(it.coerceIn(0, MAX)) }

    private fun DataInputStream.readBox() = Box(readChar().code, readChar().code, readChar().code, readChar().code)

    fun decode(data: ByteArray): Page = DataInputStream(ByteArrayInputStream(data)).use { input ->
        val version = input.readByte().toInt()
        require(version in 1..VERSION) { "Unknown page version $version" }
        val width = input.readInt()
        val height = input.readInt()
        val lines = List(input.readInt()) { Line(List(input.readInt()) { Word(input.readUTF(), input.readBox()) }) }
        val codes = if (version == 1) -1 else input.readInt()
        Page(width, height, lines, if (codes < 0) null else List(codes) { Code(input.readUTF(), input.readBox()) })
    }
}
