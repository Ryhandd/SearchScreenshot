package com.ryhandd.searchscreenshot.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Builds a page the way the OCR would: every char 20 px wide, and a line 40 px high unless it says otherwise. */
class PageBuilder(private val width: Int = 1080, private val height: Int = 2400) {
    private val lines = mutableListOf<Line>()

    fun at(x: Int, y: Int, text: String, high: Int = 40) = apply {
        var left = x
        lines += Line(text.split(' ').map { w ->
            Word(w, Box(left, y, left + w.length * 20, y + high)).also { left += w.length * 20 + 20 }
        })
    }

    fun rightAt(right: Int, y: Int, text: String) = at(right - text.length * 20, y, text)
    fun build() = Page(width, height, lines.toList())
}

object Samples {
    val transfer = PageBuilder()
        .at(60, 20, "14.02").at(400, 300, "Transfer berhasil").at(400, 480, "Rp350.000")
        .at(80, 640, "Penerima").rightAt(1000, 640, "TOKO LANGKAH")
        .at(80, 740, "Catatan").rightAt(1000, 740, "sepatu lari putih")
        .at(80, 840, "Tanggal").rightAt(1000, 840, "20 Des 2026, 14.02")
        .at(80, 940, "No. referensi").rightAt(1000, 940, "261220140298")
        .at(80, 1040, "Biaya admin").rightAt(1000, 1040, "Rp0").build()

    val parcel = PageBuilder()
        .at(60, 20, "09.11").at(80, 160, "Lacak paket").at(280, 300, "Sepatu Lari Aira 2").at(280, 360, "Putih, 42")
        .at(80, 520, "No. resi").at(80, 580, "LX4471920385")
        .at(120, 800, "Paket dibawa kurir ke alamatmu").at(120, 860, "21 Des 09.11")
        .at(120, 960, "Tiba di gudang Manado").at(120, 1020, "20 Des 22.40")
        .at(120, 1120, "Berangkat dari Makassar").at(120, 1180, "19 Des 08.15")
        .at(120, 1280, "Diserahkan ke jasa kirim").at(120, 1340, "18 Des 16.02").build()

    val chat = PageBuilder()
        .at(60, 20, "19.25").at(200, 140, "Dimas").at(200, 190, "online")
        .at(60, 400, "Bro, jadi beli yang mana? 19.20")
        .rightAt(1020, 520, "Yang putih aja, ukuran 42 19.21 //")
        .at(60, 640, "Oke, sepatu lamanya jangan dibuang 19.23")
        .rightAt(1020, 760, "Ambil aja besok di kos 19.24 V/")
        .at(120, 2280, "Ketik pesan").build()

    val chatCropped = PageBuilder(1080, 900)
        .at(60, 100, "Udah sampe belum? 08:20").rightAt(1020, 220, "Belum, macet parah 08:21")
        .at(60, 340, "Yaudah jangan ngebut 08:21").rightAt(1020, 460, "Oke 08:22").build()

    val browser = PageBuilder()
        .at(60, 20, "21.40").at(120, 120, "tokolangkah.id/sepatu-lari").at(60, 1300, "Aira 2, lari harian")
        .at(60, 1380, "Rp350.000").at(60, 1460, "Stok ukuran 42 tinggal 3").at(300, 2200, "Beli sekarang").build()

    val schedule = PageBuilder()
        .at(60, 20, "07.10").at(60, 160, "Jadwal kuliah").at(60, 300, "Senin, Grafika Komputer").at(700, 300, "08.00-09.40")
        .at(60, 400, "Selasa, Basis Data").at(700, 400, "10.00-11.40").at(60, 500, "Rabu, Jaringan").at(700, 500, "13.00-14.40").build()

    val note = PageBuilder()
        .at(60, 20, "08.30").at(60, 200, "Belanja Desember").at(60, 320, "Sepatu futsal adik").at(60, 400, "Kaos kaki 3 pasang").build()
}

class SearchTest {
    private fun found(page: Page, q: String) = Query.parse(q).matches(Norm.searchText(page))

    @Test fun everyTermMustBePresentInAnyOrder() {
        assertTrue(found(Samples.transfer, "sepatu"))
        assertTrue(found(Samples.transfer, "putih TRANSFER"))
        assertFalse(found(Samples.transfer, "sepatu resi"))
    }

    @Test fun findsPartOfAWord() {
        assertTrue(found(Samples.browser, "langkah"))
        assertTrue(found(Samples.transfer, "sepa"))
    }

    @Test fun quotesKeepAPhraseTogether() {
        assertTrue(found(Samples.transfer, "\"sepatu lari\""))
        assertFalse(found(Samples.transfer, "\"lari sepatu\""))
        assertTrue("unfinished quote while typing", found(Samples.transfer, "\"sepatu la"))
    }

    @Test fun moneyMatchesWithAndWithoutDots() {
        assertTrue(found(Samples.transfer, "350.000"))
        assertTrue(found(Samples.transfer, "350000"))
        assertTrue(found(Samples.transfer, "rp350000"))
        assertTrue("while still typing", found(Samples.transfer, "350.0"))
        val plain = PageBuilder().at(0, 0, "Total 350000").build()
        assertTrue(found(plain, "350.000"))
    }

    @Test fun groupedNumbersMatchWithoutSpaces() {
        val page = PageBuilder().at(0, 0, "1234 5678 9012").at(0, 60, "0812-3456-7890").build()
        assertTrue(found(page, "123456789012"))
        assertTrue(found(page, "081234567890"))
        assertTrue(found(page, "5678"))
    }

    @Test fun clockInStatusBarIsNotAPlainNumber() {
        assertFalse(found(Samples.note, "0830"))
        assertTrue(found(Samples.note, "08.30"))
    }

    @Test fun accentsAndCaseAreIgnored() {
        val page = PageBuilder().at(0, 0, "Café CRÈME").build()
        assertTrue(found(page, "cafe creme"))
        assertEquals("cafe creme", Norm.fold("Café CRÈME"))
    }

    /** Letters that look the same are mixed up by every OCR now and then. */
    private val misread = PageBuilder()
        .at(0, 0, "lnformasi Penerimna").at(0, 60, "Prornosi 1ndonesia").at(0, 120, "Resi LX447192O385").build()

    @Test fun findsWordsTheOcrMisread() {
        for (q in listOf("informasi", "penerima", "PROMOSI", "indonesia", "lx4471920385", "\"informasi penerima\"")) assertTrue(q, found(misread, q))
        assertFalse(found(misread, "informal"))
    }

    @Test fun shortWordsHaveToBeReadCorrectly() {
        val page = PageBuilder().at(0, 0, "Email halo install").build()
        assertFalse(found(page, "mall"))
        assertFalse(found(page, "ali"))
        assertFalse(found(page, "10"))
        assertTrue(found(page, "mail"))
    }

    /** A capital "I" is read as a small "l" more often than not in "Ibu". */
    @Test fun shortWordsAreFoundWithAWrongFirstLetter() {
        val page = PageBuilder().at(0, 0, "Transfer ke lbu Rahma").at(0, 60, "Kode 0TP 112233").at(0, 120, "(lda) dan lwan-ltu").at(0, 180, "Total Rp1.250.000 lsi").build()
        for (q in listOf("ibu", "ke ibu", "\"ibu rahma\"", "otp", "ida", "iwan", "itu", "\"1.250.000 isi\"")) assertTrue(q, found(page, q))
        assertTrue("what was read is still found", found(page, "lbu"))
        val right = PageBuilder().at(0, 0, "Lari malam 10 GB, lalu lihat 05.30").build()
        for (q in listOf("iari", "ialu", "ogb", "o5")) assertFalse(q, found(right, q))
    }

    @Test fun differentNumbersStayDifferent() {
        val page = PageBuilder().at(0, 0, "261220140298").build()
        assertTrue(found(page, "261220140298"))
        for (wrong in listOf("261220140299", "261250140298", "261220110298", "861220140298")) assertFalse(wrong, found(page, wrong))
    }

    @Test fun shapesKeepTrackOfTheirSource() {
        val spans = mutableListOf<Pair<Int, Int>>()
        assertEquals("KOLOMYA", Norm.shapes("kolomnya") { a, b -> spans += a to b })
        assertEquals(listOf(0 to 0, 1 to 1, 2 to 2, 3 to 3, 4 to 5, 6 to 6, 7 to 7), spans)
        assertEquals(Norm.shapes("modem"), Norm.shapes("modern"))
        assertEquals("", Norm.shapes(""))
    }

    @Test fun emptyInputGivesNoTerms() {
        assertTrue(Query.parse("   ").isEmpty)
        assertTrue(Query.parse("\"").isEmpty)
    }
}

class MatcherTest {
    private fun boxes(page: Page, q: String) = Matcher.find(page, Query.parse(q))

    @Test fun marksTheWholeWord() {
        val word = Samples.transfer.lines.flatMap { it.words }.first { it.text == "sepatu" }
        assertEquals(listOf(word.box), boxes(Samples.transfer, "sepatu"))
    }

    @Test fun marksOnlyTheMatchingPartOfALongWord() {
        val url = Samples.browser.lines[1].box
        val hit = boxes(Samples.browser, "sepatu").single()
        assertTrue("$hit in $url", hit.left > url.left + url.width * 0.45 && hit.right < url.left + url.width * 0.92)
        assertEquals(url.top, hit.top)
    }

    @Test fun phraseIsOneStroke() {
        val hit = boxes(Samples.transfer, "\"sepatu lari\"").single()
        val words = Samples.transfer.lines.first { "sepatu" in it.text }.words
        assertEquals(words[0].box.union(words[1].box), hit)
    }

    @Test fun everyTermIsMarked() = assertEquals(2, boxes(Samples.transfer, "sepatu putih").size)

    @Test fun numberTypedWithoutDotsIsMarked() {
        val word = Samples.transfer.lines.first { it.text == "Rp350.000" }.words[0]
        val hit = boxes(Samples.transfer, "350000").single()
        assertEquals(word.box.right, hit.right)
        assertTrue(hit.left > word.box.left)
    }

    @Test fun numberSplitOverWordsIsOneStroke() {
        val page = PageBuilder().at(100, 0, "1234 5678 9012").build()
        assertEquals(page.lines[0].box, boxes(page, "123456789012").single())
    }

    @Test fun misreadWordsAreMarkedToo() {
        val page = PageBuilder().at(100, 0, "Total Penerimna baru").at(100, 60, "Penerima").build()
        assertEquals(listOf(page.lines[0].words[1].box, page.lines[1].box), boxes(page, "penerima"))
    }

    @Test fun aWrongFirstLetterIsMarkedToo() {
        val page = PageBuilder().at(100, 0, "Kepada lbu Rahma").at(100, 60, "Kode 0TP 112233").build()
        assertEquals(page.lines[0].words[1].box, boxes(page, "ibu").single())
        assertEquals(page.lines[1].words[1].box, boxes(page, "otp").single())
    }

    @Test fun aWordIsNeverMarkedTwice() {
        val page = PageBuilder().at(100, 0, "kolomnya kolom").at(100, 60, "modern Rp350.000").build()
        assertEquals(2, boxes(page, "kolom").size)
        assertEquals(1, boxes(page, "modern").size)
        assertEquals(1, boxes(page, "rp350000").size)
        assertEquals(1, boxes(page, "350.000").size)
    }

    @Test fun everyIndexHitCanBeMarked() {
        val misread = PageBuilder().at(100, 0, "35O.OOO Sepatv").at(100, 60, "Iari alumnl").at(100, 120, "Rp1.250.000 lbu 0TP").build()
        val pages = with(Samples) { listOf(transfer, parcel, chat, browser, note) } + misread
        for (page in pages) for (q in listOf("sepatu", "42", "350000", "a", "lx44", "des 2026", "\"lari a\"", "alumni", "alumn", "350.000", "ibu", "\"1250000 ibu\"", "otp")) {
            val query = Query.parse(q)
            if (query.matches(Norm.searchText(page))) assertTrue(q, Matcher.find(page, query).isNotEmpty())
        }
    }
}

/** Lines drawn as plain bars: 4 px of ink and 4 px of nothing for a letter, 14 px of nothing for a space. */
class SnapTest {
    private val paper = 0xFFFFFFFF.toInt()
    private val ink = 0xFF202020.toInt()

    private class Drawing(val pixels: IntArray, val words: List<Box>)

    /** [letters] is the number of letters of each word, the first one starts at column 60. */
    private fun draw(letters: List<Int>, paper: Int = this.paper, ink: Int = this.ink, decorate: (IntArray) -> Unit = {}): Drawing {
        val pixels = IntArray(WIDTH * HEIGHT) { paper }
        var x = 60
        val words = letters.map { count ->
            val left = x
            repeat(count) { i ->
                for (y in 8..<32) for (c in x..<x + 4) pixels[y * WIDTH + c] = ink
                x += if (i == count - 1) 4 else 8
            }
            Box(left, 0, x, HEIGHT).also { x += 14 }
        }
        decorate(pixels)
        return Drawing(pixels, words)
    }

    private fun line(boxes: List<Box>) = Line(boxes.mapIndexed { i, b -> Word("w$i", b) })
    private fun off(boxes: List<Box>, left: Int, right: Int) = boxes.map { it.copy(left = it.left + left, right = it.right + right) }
    private fun snapped(boxes: List<Box>, d: Drawing) = Snap.words(line(boxes), d.pixels, 0, WIDTH).words.map { it.box }

    @Test fun movesWordsOntoTheirLetters() {
        val d = draw(listOf(3, 6, 4, 1, 5))
        for ((l, r) in listOf(0 to 0, 9 to 11, -9 to -7, 6 to -8, -5 to 9)) assertEquals("$l $r", d.words, snapped(off(d.words, l, r), d))
    }

    @Test fun worksForASingleWordAndForLightTextOnDark() {
        val one = draw(listOf(7), paper = 0xFF232D34.toInt(), ink = 0xFFE8EDF0.toInt())
        assertEquals(one.words, snapped(off(one.words, 8, 9), one))
        assertEquals(one.words, snapped(off(one.words, -10, -6), one))
    }

    @Test fun leavesTheLineAloneWhenThereAreNoGaps() {
        val underlined = draw(listOf(3, 5)) { p -> for (x in 0..<WIDTH) p[34 * WIDTH + x] = ink }
        val rough = off(underlined.words, 6, 8)
        assertEquals(rough, snapped(rough, underlined))
        val blank = Drawing(IntArray(WIDTH * HEIGHT) { paper }, underlined.words)
        assertEquals(rough, snapped(rough, blank))
    }

    @Test fun picturesBetweenWordsAreNotPartOfThem() {
        // An emoji that the OCR skipped, between the first and the second word.
        val d = draw(listOf(3, 4, 5)) { p -> for (y in 6..<34) for (x in 0..<30) p[y * WIDTH + 94 + x] = p[y * WIDTH + 94 + x] and 0xFFE0A030.toInt() }
        val words = listOf(d.words[0], d.words[2])
        val found = snapped(off(words, 4, 5), d)
        assertEquals(words[0].left, found[0].left)
        assertEquals(words[0].right, found[0].right)
        assertEquals(words[1], found[1])
    }

    private companion object {
        const val WIDTH = 400
        const val HEIGHT = 40
    }
}

class ReadingTest {
    private fun line(text: String, left: Int = 0) =
        Line(text.split(" ").mapIndexed { i, w -> Word(w, Box(left + i * 100, 0, left + i * 100 + 80, 40)) })

    private fun best(vararg texts: String) = Reading.best(texts.map { line(it) }).text

    @Test fun smallLAmongCapitalsIsAnI() {
        for ((read, meant) in listOf("WIFl" to "WIFI", "BRl" to "BRI", "BNl," to "BNI,", "lNDOMARET" to "INDOMARET", "MANDlRl" to "MANDIRI"))
            assertEquals(meant, Reading.corrected(read))
        for (right in listOf("HCl", "Ali", "Al", "mobil", "lari", "l", "Rp1.250.000", "Bl8", "4l", "toko.example.com", "WIFI"))
            assertEquals(right, Reading.corrected(right))
    }

    @Test fun aWrongFirstLetterIsCorrected() {
        for ((read, meant) in listOf(
            "lbu" to "Ibu", "lbunya," to "Ibunya,", "(ltu" to "(Itu", "lsi:" to "Isi:", "lbu-ibu" to "Ibu-ibu", "lkan" to "Ikan", "lya" to "Iya",
            "lwan" to "Iwan", "lda," to "Ida,", "llham" to "Ilham", "ldentitas" to "Identitas", "ljazahnya" to "Ijazahnya", "lD" to "ID", "lG:" to "IG:", "lP" to "IP", "0TP" to "OTP", "(0VO)" to "(OVO)", "0NGKlR" to "ONGKIR",
        )) assertEquals(meant, Reading.corrected(read))
        for (right in listOf("lho", "lgi", "lma", "lg", "lbh", "lmao", "lsusb", "lspci", "lari", "Lbu", "bulbu", "0GB", "0KM", "0MBPS", "0", "05", "0AB12", "Rp0", "RP0", "bit.ly/lbu", "s.id/lD"))
            assertEquals(right, Reading.corrected(right))
    }

    @Test fun romanNumeralsAreMadeOfCapitals() {
        for ((read, meant) in listOf("ll" to "II", "Ill" to "III", "|l" to "II", "I|" to "II", "Xll" to "XII", "Vl" to "VI", "VllI," to "VIII,", "(lll)" to "(III)", "lV" to "IV", "XVll" to "XVII"))
            assertEquals(meant, Reading.corrected(read))
        for (right in listOf("|", "||", "l", "ill", "I'll", "dll", "Al", "All", "XL", "V", "X", "1ll", "Xi", "II", "XII")) assertEquals(right, Reading.corrected(right))
    }

    @Test fun amountsAreMadeOfDigits() {
        for ((read, meant) in listOf("RpO" to "Rp0", "(RpO)" to "(Rp0)", "Rp1OO.000," to "Rp100.000,")) assertEquals(meant, Reading.corrected(read))
        for (right in listOf("Rp", "Rp350.000", "RpOke", "OPPO", "O")) assertEquals(right, Reading.corrected(right))
    }

    @Test fun aNarrowBlankAfterAOneIsNoSpace() {
        fun closed(a: String, b: String, blank: Int) =
            Reading.closed(Line(listOf(Word("cek", Box(0, 0, 40, 40)), Word(a, Box(60, 0, 200, 40)), Word(b, Box(200 + blank, 0, 400, 40)))))
        assertEquals("cek youtu.be/aB1cD2eF3gH", closed("youtu.be/aB1", "cD2eF3gH", 11).text)
        assertEquals(Box(60, 0, 400, 40), closed("youtu.be/aB1", "cD2eF3gH", 11).words.last().box)
        assertEquals("cek t.me/kelas11a", closed("t.me/kelas1", "1a", 12).text)
        assertEquals("a real space", "cek youtu.be/aB1 cD2eF3gH", closed("youtu.be/aB1", "cD2eF3gH", 17).text)
        assertEquals("a word of its own", "cek s.id/tugas1 ya", closed("s.id/tugas1", "ya", 11).text)
        assertEquals("no address", "cek kelas1 1a", closed("kelas1", "1a", 11).text)
        assertEquals("only after a 1", "cek s.id/tugas2 3a", closed("s.id/tugas2", "3a", 11).text)
    }

    @Test fun aLostSlashComesBack() {
        assertEquals("https://toko.example.com/a", Reading.corrected("https:/toko.example.com/a"))
        assertEquals("https://wa.me/62812", Reading.corrected("https:l/wa.me/62812"))
        for (right in listOf("https://lokasi.example.com", "http://example.com", "https://", "s.id/a")) assertEquals(right, Reading.corrected(right))
        assertEquals("https://lokasi.example.com", Reading.corrected("https:/lokasi.example.com"))
    }

    @Test fun addressesAndLongNumbersHaveToBeExact() {
        for (t in listOf("https://wa.me/6281 23456789", "toko.example.com", "admin @example.com", "No. rek 1234567890", "0812-3456-7890")) assertTrue(t, Reading.hasToBeExact(t))
        for (t in listOf("Transfer berhasil", "14.02 WITA", "Rp350.000", "No. 14", "Kak, sepatu", "1. Promo berlaku")) assertFalse(t, Reading.hasToBeExact(t))
    }

    @Test fun theReadingThatTheOthersAgreeWithWins() {
        assertEquals("Penerima", best("Penerimna", "Penerima", "Penerima"))
        assertEquals("toko.example.com/sepatu", best("toko.example.com/sepatu", "toko.exanmple.com/sepatu", "toko.example.com/sepatu"))
        assertEquals("closest to both", "14.02 WITA", best("14.02 ITA", "14.02 WITA", "14.02 VWITA"))
    }

    @Test fun spacesOnlyMatterInAddressesAndNumbers() {
        assertEquals("cek bit.ly/3kWmNz9", best("cek bit. ly/3 kWmNz9", "cek bit.ly/3kWmNz9", "cek bit.ly/3kWmNz9"))
        assertEquals("wa.me/628123456789", best("wa.me/6281 23456789", "wa.me/628123456789", "wa.me/628123456789"))
        assertEquals("Minyak 1 L", best("Minyak 1 L", "Minyak 1L", "Minyak 1L"))
        assertTrue(Reading.agree(line("Minyak 1 L"), line("Minyak 1L")))
        assertFalse(Reading.agree(line("Penerimna"), line("Penerima")))
        assertFalse(Reading.agree(line("wa.me/6281 23456789"), line("wa.me/628123456789")))
        assertTrue(Reading.agree(line("wa.me/628123456789"), line("wa.me/628123456789")))
    }

    @Test fun oneReadingWithoutTheSpaceIsEnoughForAnAddress() {
        assertEquals("cek s.id/tugas11 ya", best("cek s.id/tugas1 1 ya", "cek s.id/tugas1 1 ya", "cek s. id/tugas11 ya"))
        assertEquals("cek s.id/tugas11 ya", best("cek s. id/tugas1 1 ya", "cek s.id/tugas11 ya", "cek s. id/tugas1 1 ya"))
        assertEquals("nama@example.com", best("nama@example. com", "nama@example. com", "nama@example.com"))
        assertEquals("other letters do not matter", "Kode bit.ly/3kWmNz9", best("Kode bit.ly/3kWm Nz9", "Kode bit.ly/3kWm Nz9", "Kade bit.ly/3kWmNz9"))
        assertEquals("admin@example.com", best("admin @example.com", "admin @example.com", "admin@example.com"))
        assertEquals("a name is no address", "kata @budi kapan", best("kata @budi kapan", "kata @budi kapan", "kata @budikapan"))
        assertEquals("only addresses", "RT 01/RW 11", best("RT 01/RW 11", "RT 01/RW 11", "RT01/RW11"))
        assertEquals("a sentence is none", "selesai. Ini 1234", best("selesai. Ini 1234", "selesai. Ini 1234", "selesai.Ini 1234"))
        assertEquals(Box(0, 0, 180, 40), Reading.best(listOf(line("s.id/tugas1 1"), line("s.id/tugas1 1"), line("s.id/tugas11"))).words.single().box)
    }

    @Test fun aWordAfterAnAddressCallsForAThirdReading() {
        assertFalse(Reading.agree(line("cek s.id/tugas1 1"), line("cek s.id/tugas1 1")))
        assertTrue(Reading.agree(line("cek s.id/tugas11"), line("cek s.id/tugas11")))
        assertTrue(Reading.agree(line("No. rek 1190 0112 3451"), line("No. rek 1190 0112 3451")))
    }

    @Test fun nothingAtTheEndsGetsLost() {
        val first = line("1. Promno berlaku W")
        val again = Line(line("? Promo berlaku").words.drop(1))
        assertEquals("1. Promo berlaku W", Reading.completed(again, first).text)
        assertEquals("1. Promno berlaku W", Reading.completed(first, first).text)
        assertEquals("Promo berlaku", Reading.completed(again, again).text)
    }

    @Test fun theFirstReadingWinsWhenThereIsNoMajority() {
        assertEquals("Oli", best("Oli", "0li"))
        assertEquals("aman", best("aman", "amam", "amun"))
        assertEquals("sama", best("sama"))
    }

    @Test fun theBoxesBelongToTheReadingThatWon() {
        val readings = listOf(line("Penerimna", 10), line("Penerima", 20), line("Penerima", 30))
        assertEquals(Box(20, 0, 100, 40), Reading.best(readings).box)
    }
}

class LinksTest {
    private fun one(text: String) = Links.findIn(text)

    @Test fun findsFullAndBareAddresses() {
        assertEquals(listOf("https://tokolangkah.id/sepatu-lari"), one("tokolangkah.id/sepatu-lari"))
        assertEquals(listOf("https://www.contoh.co.id/a?b=1&c=2"), one("cek https://www.contoh.co.id/a?b=1&c=2 ya"))
        assertEquals(listOf("https://wa.me/6281234567890"), one("wa.me/6281234567890"))
        assertEquals(listOf("https://s.id/tugas3"), one("Kumpul di s.id/tugas3."))
        assertEquals(listOf("http://contoh.com/x"), one("http://contoh.com/x"))
    }

    @Test fun repairsSpacesInTheScheme() =
        assertEquals(listOf("https://contoh.com/abc"), one("https: //contoh.com/abc"))

    @Test fun keepsPathCaseButNotHostCase() =
        assertEquals(listOf("https://youtu.be/AbC123"), one("YouTu.be/AbC123"))

    @Test fun dropsPunctuationAroundTheAddress() =
        assertEquals(listOf("https://contoh.com/a_(b)"), one("(lihat contoh.com/a_(b))."))

    @Test fun ignoresThingsThatOnlyLookLikeAddresses() {
        for (t in listOf("nama@gmail.com", "budi.id@gmail.com", "Rp350.000", "jam 14.02", "selesai.Me too", "oke.Id card", "foto.jpg", "v1.0.0", "12.30.id", "kirim ke.to"))
            assertEquals(t, emptyList<String>(), one(t))
    }

    @Test fun joinsAnAddressWrappedOverTwoLines() {
        val page = PageBuilder().at(60, 100, "https://contoh.com/produk/sepatu-lari-").at(60, 150, "putih-42?ref=chat").at(60, 220, "19.24").build()
        assertEquals(listOf("https://contoh.com/produk/sepatu-lari-putih-42?ref=chat"), Links.find(page))
    }

    @Test fun doesNotGlueTheClockOrTheNextSentenceOn() {
        val clock = PageBuilder().at(60, 100, "https://contoh.com/abc").at(60, 150, "19.24").build()
        assertEquals(listOf("https://contoh.com/abc"), Links.find(clock))
        val words = PageBuilder().at(60, 100, "https://contoh.com/abc").at(60, 150, "itu linknya").build()
        assertEquals(listOf("https://contoh.com/abc"), Links.find(words))
    }

    @Test fun keepsTwoAddressesThatShareAStart() {
        val page = PageBuilder().at(0, 0, "contoh.com/a").at(0, 300, "contoh.com/abc").build()
        assertEquals(listOf("https://contoh.com/a", "https://contoh.com/abc"), Links.find(page))
    }
}

class ClassifierTest {
    @Test fun samples() {
        assertEquals(setOf(Kind.TRANSACTION), Classifier.classify(Samples.transfer))
        assertEquals(setOf(Kind.RECEIPT), Classifier.classify(Samples.parcel))
        assertEquals(setOf(Kind.CHAT), Classifier.classify(Samples.chat))
        assertEquals(setOf(Kind.CHAT), Classifier.classify(Samples.chatCropped))
        assertEquals(setOf(Kind.LINK), Classifier.classify(Samples.browser))
        assertEquals(emptySet<Kind>(), Classifier.classify(Samples.schedule))
        assertEquals(emptySet<Kind>(), Classifier.classify(Samples.note))
    }

    @Test fun courierWordsInsideOtherWordsDoNotCount() {
        val page = PageBuilder().at(0, 200, "Presiden bahas resiko banjir").at(0, 260, "12345678901").build()
        assertEquals(emptySet<Kind>(), Classifier.classify(page))
    }

    @Test fun oneScreenshotCanBeSeveralKinds() {
        val page = PageBuilder()
            .at(200, 190, "online").at(60, 400, "ini ya tokolangkah.id/aira 19.20").rightAt(1020, 520, "sip 19.21")
            .at(60, 640, "oke 19.22").at(120, 2280, "Ketik pesan").build()
        assertEquals(setOf(Kind.CHAT, Kind.LINK), Classifier.classify(page))
    }

    @Test fun maskRoundTrip() {
        for (mask in 0..15) assertEquals(mask, Kind.toMask(Kind.fromMask(mask)))
    }
}

class PageTest {
    @Test fun copiedTextKeepsLabelAndValueTogether() {
        assertTrue(Samples.transfer.text.contains("Penerima TOKO LANGKAH\nCatatan sepatu lari putih"))
    }

    @Test fun codecRoundTrip() {
        for (p in listOf(Samples.transfer, Samples.chat, Page(1080, 20000, emptyList()))) assertEquals(p, PageCodec.decode(PageCodec.encode(p)))
        val tall = PageBuilder(1080, 40000).at(10, 39000, "ujung é 😀").build()
        assertEquals(tall, PageCodec.decode(PageCodec.encode(tall)))
    }
}

class CropTest {
    private fun mark(x: Int, y: Int) = Box(x, y, x + 200, y + 40)

    @Test fun centresOnTheMatch() {
        val crop = Crop.strip(1080, 2400, listOf(mark(700, 1200)))
        assertEquals(0, crop.left)
        assertEquals(1080, crop.width)
        assertEquals(1220, crop.centerY)
    }

    @Test fun staysInsideTheImage() {
        assertEquals(0, Crop.strip(1080, 2400, listOf(mark(0, 5))).top)
        assertEquals(2400, Crop.strip(1080, 2400, listOf(mark(0, 2380))).bottom)
        assertEquals(Box(0, 0, 100, 31), Crop.strip(100, 5000, emptyList()))
        assertEquals(Box(0, 0, 10, 3), Crop.strip(900, 10, emptyList()))
    }

    @Test fun prefersThePlaceWithMostMatches() {
        val crop = Crop.strip(1080, 2400, listOf(mark(0, 100), mark(0, 1500), mark(0, 1600), mark(300, 1700)))
        assertTrue("$crop", crop.top <= 1500 && crop.bottom >= 1740)
    }

    @Test fun landscapeIsNarrowedToTheMatch() {
        val crop = Crop.strip(2400, 1080, listOf(mark(1900, 500)))
        assertEquals(1080, crop.width)
        assertTrue("$crop", crop.left <= 1900 && crop.right >= 2100 && crop.right <= 2400)
    }

    @Test fun everyMatchedSampleShowsItsMatch() {
        for (page in with(Samples) { listOf(transfer, parcel, chat, chatCropped, browser, note) }) {
            val marks = Matcher.find(page, Query.parse("a"))
            val crop = Crop.strip(page.width, page.height, marks)
            assertTrue(marks.any { it.top >= crop.top && it.bottom <= crop.bottom })
        }
    }
}

class DatesTest {
    private val zone = ZoneId.of("Asia/Makassar")
    private val now = Instant.parse("2026-12-23T08:00:00Z")
    private fun local(ms: Long?) = ms?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(it), zone).toString() }

    @Test fun readsCommonFileNames() {
        assertEquals("2026-12-23T15:34:22", local(NameDate.parse("Screenshot_20261223-153422.png", zone, now)))
        assertEquals("2026-12-23T15:34:22", local(NameDate.parse("Screenshot_2026-12-23-15-34-22-12_abc123.jpg", zone, now)))
        assertEquals("2026-12-20T14:02:09", local(NameDate.parse("Screenshot_20261220_140209_Chrome.jpg", zone, now)))
        assertEquals("2026-12-20T14:02:09", local(NameDate.parse("Screenshot 2026-12-20 at 14.02.09.png", zone, now)))
    }

    @Test fun rejectsNamesWithoutABelievableTime() {
        for (n in listOf("Screenshot.png", "IMG_0001.png", "20261399-999999.png", "Screenshot_20391223-153422.png")) assertNull(n, NameDate.parse(n, zone, now))
    }

    @Test fun rangeCoversWholeDays() {
        val today = LocalDate.of(2026, 12, 23)
        val r = DateRange.lastDays(7, today)
        assertEquals(LocalDate.of(2026, 12, 17), r.from)
        assertEquals("2026-12-17T00:00", local(r.startMillis(zone)))
        assertEquals("2026-12-24T00:00", local(r.endMillis(zone)))
        assertEquals(LocalDate.of(2026, 1, 1), DateRange.thisYear(today).from)
    }

    @Test fun periods() {
        val today = LocalDate.of(2026, 12, 23)
        assertNull(Period.All.range(today))
        assertEquals(DateRange(today, today), Period.Today.range(today))
        assertEquals(LocalDate.of(2026, 11, 24), Period.Month.range(today).from)
        val custom = DateRange(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 5))
        assertEquals(custom, Period.Custom(custom).range(today))
    }
}
