package com.ryhandd.searchscreenshot.core

/** Finds web addresses in OCR text, including ones without "https://" and ones wrapped over lines, and in QR codes. */
object Links {

    /** Common enough to trust without a path: "tokolangkah.id". */
    private const val STRONG = "com|id|net|org|io|app|dev|shop|store|site|online|xyz|link|page|web|edu|gov"

    /** Also ordinary words or word endings, so they need a path: "wa.me/62812". */
    private const val WEAK = "me|to|be|ee|ly|gl|gg|tv|ai|co|cc|us|uk|sg|my|jp|info|live|news|pro|tech|space|fun|cloud|blog"

    private const val LABEL = "[a-z0-9](?:[a-z0-9-]*[a-z0-9])?"
    private const val TAIL = "[/?#][^\\s<>\"']*"

    private val SCHEME = Regex("https?\\s?:\\s?/\\s?/\\s?(?=\\S)", RegexOption.IGNORE_CASE)
    private val FULL = Regex("https?://[^\\s<>\"']+\\.[^\\s<>\"']+", RegexOption.IGNORE_CASE)
    private val BARE = Regex(
        "(?<![\\w@.-])(?:(?:$LABEL\\.)+(?:$STRONG)(?::\\d{2,5})?(?:$TAIL)?|(?:$LABEL\\.)+(?:$WEAK)$TAIL)(?![\\w@])",
        RegexOption.IGNORE_CASE,
    )
    private val WRAPPED = Regex("[\\w./?=&%#+:~-]+")
    private val CLOCK = Regex("\\d{1,2}[.:]\\d{2}\\D{0,4}")

    /** Unique addresses, ready to open, in the order they appear. */
    fun find(page: Page): List<String> {
        val urls = LinkedHashSet<String>()
        val lines = page.lines
        for (i in lines.indices) urls += findIn(join(lines, i))
        for (code in page.codes.orEmpty()) {
            val content = QrContent.of(code.text)
            if (content.what == QrContent.What.LINK) urls += lowerHost(content.value) else urls += findIn(code.text)
        }
        return urls.toList()
    }

    fun findIn(raw: String): List<String> {
        val text = SCHEME.replace(raw) { if (it.value.startsWith("https", true)) "https://" else "http://" }
        val spans = ArrayList<IntRange>()
        val hits = ArrayList<Pair<Int, String>>()
        for (m in FULL.findAll(text)) {
            spans += m.range
            clean(m.value)?.let { hits += m.range.first to it }
        }
        for (m in BARE.findAll(text)) {
            if (spans.any { m.range.first in it }) continue
            if (looksLikeSentenceEnd(m.value)) continue
            clean(m.value)?.let { hits += m.range.first to "https://$it" }
        }
        return hits.sortedBy { it.first }.map { lowerHost(it.second) }
    }

    /** "selesai.Id" is a missing space after a full stop, not an address. */
    private fun looksLikeSentenceEnd(s: String): Boolean {
        val host = s.takeWhile { it != '/' && it != '?' && it != '#' && it != ':' }
        val tld = host.substringAfterLast('.')
        val name = host.substringBeforeLast('.')
        val capitalAfterDot = tld.first().isUpperCase() && !name.last().isUpperCase()
        val onlyDigits = name.none(Char::isLetter)
        val tooShort = name.length < 3 && s.length == host.length
        return capitalAfterDot || onlyDigits || tooShort
    }

    private fun clean(s: String): String? {
        var out = s.trimEnd('.', ',', ';', ':', '!', '?', '\'', '"', '\u2026', '*', '_')
        while (out.endsWith(')') && out.count { it == ')' } > out.count { it == '(' }) out = out.dropLast(1)
        return out.takeIf { it.length > 3 }
    }

    private fun lowerHost(url: String): String {
        val start = url.indexOf("://") + 3
        val end = url.indexOfAny(charArrayOf('/', '?', '#'), start).let { if (it < 0) url.length else it }
        return url.substring(0, end).lowercase() + url.substring(end)
    }

    /** Glues the following lines on when an address runs to the edge and simply continues below. */
    private fun join(lines: List<Line>, start: Int): String {
        val text = StringBuilder(lines[start].text)
        var current = lines[start]
        for (next in lines.drop(start + 1).take(3)) {
            if (!continues(text, current, next)) break
            text.append(next.text)
            current = next
        }
        return text.toString()
    }

    private fun continues(text: CharSequence, line: Line, next: Line): Boolean {
        val token = text.toString().substringAfterLast(' ')
        if (findIn(token).isEmpty()) return false
        if (!WRAPPED.matches(next.text) || CLOCK.matches(next.text)) return false
        val h = line.box.height
        val directlyBelow = next.box.top - line.box.bottom in -h / 2..h
        val sameColumn = kotlin.math.abs(next.box.left - line.box.left) <= h * 2
        val lineIsFull = line.box.right >= next.box.right - h
        val looksCut = token.last() in "/-?=&%#_." || next.text.any { it in "/-?=&%#_" || it.isDigit() }
        return directlyBelow && sameColumn && lineIsFull && looksCut
    }
}
