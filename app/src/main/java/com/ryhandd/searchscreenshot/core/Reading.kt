package com.ryhandd.searchscreenshot.core

/** Corrects what the OCR says where it is known to go wrong. */
object Reading {

    /** Next to a digit it may just as well be a "1", and in HCl it really is a small letter. */
    private val I_AMONG_CAPITALS = Regex("(?<![C\\d])l(?!\\d)")

    /** "0TP" says OTP, but "0GB" and "0KM" are amounts. */
    private val O_BEFORE_CAPITALS =
        Regex("(?<![\\p{L}\\d])0(?!(?:[KMGT]I?B(?:PS)?|K[MG]|KWH|[CM]M|M[LG]|RB|JT|WI[BT]A?)(?!\\p{L}))(?=\\p{Lu}{2,}(?![\\p{L}\\d]))")

    /** How common words and names go on after a capital "I". Without a list "lgi" and "lho" would change as well. */
    private val AFTER_I = """
        badah blis brahim bu bunda cha da de dentitas dola dris dul fa fah hsan jazah jin ka kan kat khlas klan klim kon kut
        lham lmiah lmu lustrasi lyas mam man mbauan migrasi mlek mpor msak na nah ndah ndeks ndira ndo ndomaret ndomie ndonesia
        ndra nduk ndustri nfaq nfo nformasi ngat ngatkan nggris ngin ni nisial nka nnova novasi nput nsentif nspirasi nstagram
        nstal nstall nstansi nstitut nstruksi nsya nsyaallah ntan nternal nternasional nternet nvestasi nvoice qbal ra rama ran
        rfan rma rna rwan sa sak shak si slam smail sna snaini solasi srael stana stilah stimewa stirahat stri su sya syarat
        ta talia tem tu van vo wan ya yan zin zinkan zul
    """.trim().replace(Regex("\\s+"), "|")

    /** "lbu" and "lwan" say Ibu and Iwan, and "lD" says ID. */
    private val I_AT_THE_FRONT = Regex("(?<![\\p{L}\\d])l(?=\\p{Lu}|(?:$AFTER_I)(?:nya|lah|kah|mu|ku|i)?(?![\\p{L}\\d]))")

    /** Kelas Xll, Bab lll. But "||" is part of a program. */
    private val ROMAN = Regex("[^\\p{L}\\d|]*(?!\\|\\|)(?:[XV]?[Il|]{2,3}|[XV][Il|])[^\\p{L}\\d|]*")

    /** "RpO" says Rp0. */
    private val AMOUNT = Regex("[^\\p{L}\\d]*Rp[\\dO.,]+[^\\p{L}\\d]*")

    private val SCHEME = Regex("(https?):[lI|]?/(?=\\w)", RegexOption.IGNORE_CASE)

    private val EXACT = Regex("[/@]|\\d{4}|\\p{L}\\.\\p{L}{2}")

    private val MAIL = Regex("[\\w.+-]@[\\w-]+\\.\\w")

    /** Letters and digits as they stand in many links, not a word that could follow one. */
    private val CODE = Regex("\\d|\\p{Ll}\\p{Lu}")

    /** In line heights. The blank after a "1" is up to 0.3 wide, and a space makes that 0.42 or more. */
    private const val NO_SPACE = 0.36f

    /** Addresses and long numbers are of no use with a single mistake in them. */
    fun hasToBeExact(text: String) = EXACT.containsMatchIn(text)

    /** What [word] really says. A capital "I" and a small "l" look the same in most fonts, and so do "O" and "0". */
    fun corrected(word: String): String {
        val others = word.filter { it.isLetter() && it != 'l' }
        return when {
            ROMAN.matches(word) -> word.replace('l', 'I').replace('|', 'I')
            AMOUNT.matches(word) -> word.replace('O', '0')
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
    private fun joined(line: Line, readings: List<Line>) =
        merged(line) { a, b -> mayBelongTogether(a, b) && readings.any { it.hasTogether(a.text, b.text) } }

    /**
     * All readings may have cut an address at the same "1": "youtu.be/aB1 cD2eF3gH".
     * As soon as the boxes of [line] fit the letters, the blank itself tells whether it is a space.
     */
    fun closed(line: Line) = merged(line) { a, b ->
        a.text.last() == '1' && b.box.left - a.box.right < line.box.height * NO_SPACE &&
            CODE.containsMatchIn(b.text) && mayBelongTogether(a, b)
    }

    private fun merged(line: Line, together: (Word, Word) -> Boolean): Line {
        val words = ArrayList<Word>()
        for (word in line.words) {
            val before = words.lastOrNull()
            if (before != null && together(before, word)) words[words.lastIndex] = Word(before.text + word.text, before.box.union(word.box))
            else words += word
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
