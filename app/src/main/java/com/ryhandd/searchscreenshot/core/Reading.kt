package com.ryhandd.searchscreenshot.core

/** Corrects what the OCR says where it is known to go wrong. */
object Reading {

    /** Next to a digit it may just as well be a "1", and in HCl it really is a small letter. */
    private val LOOKS_LIKE_I = Regex("(?<![C\\d])l(?!\\d)")

    private val EXACT = Regex("[/@]|\\d{4}|\\p{L}\\.\\p{L}{2}")

    /** Addresses and long numbers are of no use with a single mistake in them. */
    fun hasToBeExact(text: String) = EXACT.containsMatchIn(text)

    /** A capital "I" and a small "l" look the same in most fonts. Among capitals it is an "I": "BRl" says BRI. */
    fun capitals(word: String): String {
        val others = word.filter { it.isLetter() && it != 'l' }
        return if (others.length >= 2 && others.all(Char::isUpperCase)) LOOKS_LIKE_I.replace(word, "I") else word
    }

    /**
     * Of several readings of one line, the one that the others are most alike to.
     * The letters decide, then the spaces between them, and after that the earlier reading wins.
     */
    fun best(readings: List<Line>): Line {
        val texts = readings.map { it.text }
        val letters = texts.map { it.replace(" ", "") }
        return readings[
            readings.indices.minWith(
                compareBy({ i -> letters.sumOf { distance(it, letters[i]) } }, { i -> texts.sumOf { distance(it, texts[i]) } }),
            ),
        ]
    }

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
