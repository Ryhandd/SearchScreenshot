package com.ryhandd.searchscreenshot.core

/** Corrects what the OCR says where it is known to go wrong. */
object Reading {

    /** Next to a digit it may just as well be a "1", and in HCl it really is a small letter. */
    private val I_AMONG_CAPITALS = Regex("(?<![C\\d])l(?!\\d)")

    /** "0TP" says OTP, but "0GB" and "0KM" are amounts. */
    private val O_BEFORE_CAPITALS =
        Regex("(?<![\\p{L}\\d])0(?!(?:[KMGT]I?B(?:PS)?|K[MG]|KWH|[CM]M|M[LG]|RB|JT|WI[BT]A?)(?!\\p{L}))(?=\\p{Lu}{2,}(?![\\p{L}\\d]))")

    /** Everyday words that the OCR likes to start with a small "l", and "ID", "IG", "IP" and "IT". */
    private val I_AT_THE_FRONT =
        Regex("(?<![\\p{L}\\d])l(?=\\p{Lu}|(?:bu|tu|ni|si|ya|kan|kut)(?:nya|lah|kah|mu|ku|nda|i)?(?![\\p{L}\\d]))")

    private val SCHEME = Regex("(https?):[lI|]?/(?=\\w)", RegexOption.IGNORE_CASE)

    private val EXACT = Regex("[/@]|\\d{4}|\\p{L}\\.\\p{L}{2}")

    private val MAIL = Regex("[\\w.+-]@[\\w-]+\\.\\w")

    /** Addresses and long numbers are of no use with a single mistake in them. */
    fun hasToBeExact(text: String) = EXACT.containsMatchIn(text)

    /** What [word] really says. A capital "I" and a small "l" look the same in most fonts, and so do "O" and "0". */
    fun corrected(word: String): String {
        val others = word.filter { it.isLetter() && it != 'l' }
        return when {
            others.length >= 2 && others.all(Char::isUpperCase) ->
                O_BEFORE_CAPITALS.replace(I_AMONG_CAPITALS.replace(word, "I"), "O")
            hasToBeExact(word) -> SCHEME.replace(word, "$1://")
            else -> I_AT_THE_FRONT.replace(word, "I")
        }
    }

    /**
     * Whether [again] confirms [first]. A different space only matters inside an address or a number.
     * With another word after an address, twice the same is not enough: both may have cut it at the same "1".
     */
    fun agree(first: Line, again: Line) =
        if (hasToBeExact(first.text)) first.text == again.text && first.words.zipWithNext().none { (a, b) -> mayBelongTogether(a, b) }
        else letters(first) == letters(again)

    /**
     * Of several readings of one line, the one that the others are most alike to.
     * The letters decide, then the spaces if they matter, and after that the earlier reading wins.
     */
    fun best(readings: List<Line>): Line {
        val texts = readings.map { it.text }
        val letters = readings.map(::letters)
        val spaces = texts.any(::hasToBeExact)
        val best = readings[
            readings.indices.minWith(
                compareBy(
                    { i -> letters.sumOf { distance(it, letters[i]) } },
                    { i -> if (spaces) texts.sumOf { distance(it, texts[i]) } else 0 },
                ),
            ),
        ]
        return if (spaces) joined(best, readings) else best
    }

    /**
     * Puts the parts of an address together again: "wa.me/6281 23456789". The OCR often sees a space after a "1" or a "."
     * but next to never misses a real one, so it only counts if it is there in all [readings].
     */
    private fun joined(line: Line, readings: List<Line>): Line {
        val words = ArrayList<Word>()
        for (word in line.words) {
            val before = words.lastOrNull()
            if (before != null && mayBelongTogether(before, word) && readings.any { it.hasTogether(before.text, word.text) }) {
                words[words.lastIndex] = Word(before.text + word.text, before.box.union(word.box))
            } else {
                words += word
            }
        }
        return Line(words)
    }

    /** Whether [a] could be the beginning of an address that goes on with [b]. */
    private fun mayBelongTogether(a: Word, b: Word): Boolean {
        if (a.text.none { it in ".:/@" } && b.text[0] != '@') return false
        val both = a.text + b.text
        return MAIL.containsMatchIn(both) || Links.findIn(both).isNotEmpty()
    }

    /** Whether [a] and [b] follow each other here without a space. */
    private fun Line.hasTogether(a: String, b: String): Boolean {
        val start = letters(this).indexOf(a + b, ignoreCase = true)
        if (start < 0) return false
        var end = 0
        return words.none { word ->
            end += word.text.length
            end == start + a.length
        }
    }

    /** [again] with the words of [first] at both ends that it does not reach: a bullet or a number in front is easily missed. */
    fun completed(again: Line, first: Line) = Line(
        first.words.filter { it.box.centerX < again.box.left } + again.words + first.words.filter { it.box.centerX > again.box.right },
    )

    private fun letters(line: Line) = line.text.replace(" ", "")

    /** How many letters have to be added, removed or replaced to get from [a] to [b]. */
    private fun distance(a: String, b: String): Int {
        var row = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val next = IntArray(b.length + 1)
            next[0] = i + 1
            for (j in b.indices) next[j + 1] = minOf(row[j + 1] + 1, next[j] + 1, row[j] + if (a[i] == b[j]) 0 else 1)
            row = next
        }
        return row[b.length]
    }
}
