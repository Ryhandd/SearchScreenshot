package com.ryhandd.searchscreenshot.core

import java.text.Normalizer

/** Text folding shared by the index and the query, so both sides always agree. */
object Norm {

    /** Lower case, no accents, plain quotes and dashes. One char in, one char out. */
    fun fold(text: String): String {
        val out = CharArray(text.length)
        for (i in text.indices) out[i] = foldChar(text[i])
        return String(out)
    }

    private fun foldChar(c: Char): Char = when {
        c in 'A'..'Z' -> c + 32
        c.code < 128 -> c
        c == '\u00A0' || c == '\u2009' || c == '\u202F' -> ' '
        c == '\u2018' || c == '\u2019' -> '\''
        c == '\u201C' || c == '\u201D' -> '"'
        c == '\u2013' || c == '\u2014' || c == '\u2212' -> '-'
        c.isSurrogate() -> c
        else -> Normalizer.normalize(c.toString(), Normalizer.Form.NFD)[0].lowercaseChar()
    }

    /** Drops separators inside numbers: "350.000" becomes "350000", "0812-3456" becomes "08123456". */
    fun squeeze(text: String): String {
        if (text.none(Char::isDigit)) return text
        return buildString(text.length) {
            for (i in text.indices) if (!isSeparator(text, i)) append(text[i])
        }
    }

    /**
     * True for a thousands separator, or for the gap in a grouped number such as a bank account.
     * A clock time ("14.02") is left alone, otherwise every status bar would match "1402".
     */
    fun isSeparator(text: String, i: Int): Boolean = when (text[i]) {
        '.', ',' -> digitsBefore(text, i) >= 1 && digitsAfter(text, i) == 3
        ' ', '-' -> digitsBefore(text, i) >= 3 && digitsAfter(text, i) >= 2
        else -> false
    }

    private fun digitsBefore(text: String, i: Int): Int {
        var n = 0
        while (i - n - 1 >= 0 && text[i - n - 1].isDigit()) n++
        return n
    }

    private fun digitsAfter(text: String, i: Int): Int {
        var n = 0
        while (i + n + 1 < text.length && text[i + n + 1].isDigit()) n++
        return n
    }

    /**
     * The rough look of a word: letters that OCR mixes up become the same one, so "lnforrnasi" and "informasi" agree.
     * The result is in capitals and therefore never mistaken for normal folded text.
     * [source] is told which chars of [text] each char of the result stands for.
     */
    fun shapes(text: String, source: (first: Int, last: Int) -> Unit = { _, _ -> }): String = buildString(text.length) {
        var i = 0
        while (i < text.length) {
            val first = i
            var end = i
            while (arches(text, end) > 0) end += arches(text, end)
            when {
                end - i >= 2 -> { append('M'); i = end }
                text.startsWith("vv", i) -> { append('W'); i += 2 }
                else -> append(shape(text[i++]))
            }
            source(first, i - 1)
        }
    }

    /** Length of an "m", "n" or "rn" at [i]. Two or more of them in a row are hard to tell from a single "m". */
    private fun arches(text: String, i: Int): Int = when {
        i >= text.length -> 0
        text[i] == 'm' || text[i] == 'n' -> 1
        text.startsWith("rn", i) -> 2
        else -> 0
    }

    private fun shape(c: Char): Char = when (c) {
        'i', '1', '|', '!' -> 'L'
        '0' -> 'O'
        '2' -> 'Z'
        '5' -> 'S'
        '8' -> 'B'
        else -> c.uppercaseChar()
    }

    private val WRONG_START = Regex("(?<![a-z0-9])(?:l(?=[b-df-hj-np-tv-z])|0(?=[a-z]{2}))")

    /**
     * The words that were meant where the first letter cannot be right. No word starts with "lb", so "lbu" is a capital "I"
     * that looks like a small "l", and "0tp" starts with an "O". One char in, one char out.
     */
    fun meant(text: String): String = WRONG_START.replace(text) { if (it.value == "l") "i" else "o" }

    /**
     * What gets stored for searching: folded lines, copies of them where numbers or first letters differ, and the look of all
     * of them. QR codes are never misread, so they are only folded.
     */
    fun searchText(page: Page): String {
        val plain = page.lines.map { fold(it.text) }
        val squeezed = plain.map(::squeeze)
        val meant = squeezed.map(::meant)
        return buildList {
            addAll(plain)
            squeezed.filterIndexedTo(this) { i, s -> s != plain[i] }
            meant.filterIndexedTo(this) { i, s -> s != squeezed[i] }
            squeezed.mapTo(this) { shapes(it) }
            page.codes.orEmpty().mapTo(this) { fold(it.text) }
        }.joinToString("\n")
    }
}

/** A parsed search: every term must be present, in any order. Quotes keep a phrase together. */
data class Query(val terms: List<Term>) {

    /** Spellings that count as this term. The first one is what was typed. */
    data class Term(val spellings: List<String>)

    val isEmpty get() = terms.isEmpty()

    fun matches(searchText: String) =
        terms.all { term -> term.spellings.any { it in searchText } }

    companion object {
        /** Shorter words have to be read correctly, or "mall" would find every "Email". */
        private const val MIN_SHAPES = 5
        private val TOKEN = Regex("\"([^\"]+)\"?|(\\S+)")

        fun parse(raw: String): Query {
            val terms = TOKEN.findAll(Norm.fold(raw))
                .map { m -> (m.groupValues[1].ifEmpty { m.groupValues[2] }).trim().replace(Regex("\\s+"), " ") }
                .filter { it.isNotEmpty() && it != "\"" }
                .distinct()
                .map { typed ->
                    val number = Norm.squeeze(typed)
                    Term(listOfNotNull(typed, number, Norm.shapes(number).takeIf { number.length >= MIN_SHAPES }).distinct())
                }
                .toList()
            return Query(terms)
        }
    }
}

/** Finds where on the image a query matched. */
object Matcher {

    fun find(page: Page, query: Query): List<Box> {
        if (query.isEmpty) return emptyList()
        val spellings = query.terms.flatMap { it.spellings }
        val found = LinkedHashSet<Box>()
        for (line in page.lines) {
            val plain = Projection.of(line)
            val squeezed = plain.squeezed()
            val meant = (squeezed ?: plain).meant()
            val exact = LinkedHashSet<Box>()
            val similar = LinkedHashSet<Box>()
            for (spelling in spellings) {
                plain.boxesOf(spelling, exact)
                squeezed?.boxesOf(spelling, exact)
                meant?.boxesOf(spelling, exact)
            }
            val shapes = (squeezed ?: plain).shapes()
            for (spelling in spellings) shapes.boxesOf(spelling, similar)
            found += exact
            // Words that were read correctly look right as well, and are marked already.
            found += similar.filter { s -> exact.none { s.centerX in it.left..it.right } }
        }
        for (code in page.codes.orEmpty()) {
            val text = Norm.fold(code.text)
            if (spellings.any { it in text }) found += code.box
        }
        return found.sortedWith(compareBy({ it.top }, { it.left }))
    }

    /** Folded line text where every char still knows which word it came from, and which chars of it: [pos] to [end]. */
    private class Projection(
        val line: Line,
        val text: String,
        val word: IntArray,
        val pos: IntArray,
        val end: IntArray = pos,
    ) {
        fun squeezed(): Projection? {
            val keep = text.indices.filterNot { Norm.isSeparator(text, it) }
            if (keep.size == text.length) return null
            return Projection(
                line,
                String(CharArray(keep.size) { text[keep[it]] }),
                IntArray(keep.size) { word[keep[it]] },
                IntArray(keep.size) { pos[keep[it]] },
            )
        }

        fun meant(): Projection? = Norm.meant(text).takeIf { it != text }?.let { Projection(line, it, word, pos, end) }

        fun shapes(): Projection {
            val first = ArrayList<Int>(text.length)
            val last = ArrayList<Int>(text.length)
            val shapes = Norm.shapes(text) { a, b -> first += a; last += b }
            return Projection(
                line, shapes,
                IntArray(shapes.length) { word[first[it]] }, IntArray(shapes.length) { pos[first[it]] }, IntArray(shapes.length) { end[last[it]] },
            )
        }

        fun boxesOf(needle: String, into: MutableSet<Box>) {
            var from = text.indexOf(needle)
            while (from >= 0) {
                boxOf(from, from + needle.length - 1)?.let(into::add)
                from = text.indexOf(needle, from + needle.length)
            }
        }

        private fun boxOf(from: Int, to: Int): Box? {
            var first = from
            var last = to
            while (first <= last && word[first] < 0) first++
            while (last >= first && word[last] < 0) last--
            if (first > last) return null
            var box = part(word[first], pos[first], if (word[first] == word[last]) end[last] else Int.MAX_VALUE)
            for (w in word[first] + 1..word[last]) {
                box = box.union(part(w, 0, if (w == word[last]) end[last] else Int.MAX_VALUE))
            }
            return box
        }

        /** Slice of a word box, using rough glyph widths so "sepatu" in a long URL is marked in the right spot. */
        private fun part(wordIndex: Int, fromChar: Int, toChar: Int): Box {
            val w = line.words[wordIndex]
            val end = minOf(toChar, w.text.length - 1)
            if (fromChar == 0 && end == w.text.length - 1) return w.box
            var before = 0f
            var inside = 0f
            var total = 0f
            w.text.forEachIndexed { i, c ->
                val width = glyphWidth(c)
                total += width
                if (i < fromChar) before += width else if (i <= end) inside += width
            }
            val left = w.box.left + (w.box.width * before / total).toInt()
            val right = w.box.left + Math.ceil((w.box.width * (before + inside) / total).toDouble()).toInt()
            return Box(left, w.box.top, right, w.box.bottom)
        }

        companion object {
            fun of(line: Line): Projection {
                val text = StringBuilder()
                val word = ArrayList<Int>()
                val pos = ArrayList<Int>()
                line.words.forEachIndexed { wi, w ->
                    if (wi > 0) {
                        text.append(' ')
                        word += -1
                        pos += -1
                    }
                    text.append(Norm.fold(w.text))
                    for (i in w.text.indices) {
                        word += wi
                        pos += i
                    }
                }
                return Projection(line, text.toString(), word.toIntArray(), pos.toIntArray())
            }

            private fun glyphWidth(c: Char): Float = when (c) {
                'i', 'j', 'l', 'I', '.', ',', ':', ';', '\'', '|', '!' -> 0.45f
                'f', 't', 'r', '/', '(', ')', '-', '"' -> 0.65f
                'm', 'w', 'M', 'W', '@', '%' -> 1.5f
                in 'A'..'Z' -> 1.2f
                else -> 1f
            }
        }
    }
}
