package com.ryhandd.searchscreenshot.core

import com.ryhandd.searchscreenshot.core.QrContent.What
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QrTest {

    private val place = Box(300, 1200, 700, 1600)

    private fun with(vararg codes: String) = Samples.note.copy(codes = codes.map { Code(it, place) })

    /** The fields of a QRIS code: what it is, how long it is, and the text itself. */
    private fun fields(vararg fields: Pair<String, String>) = fields.joinToString("") { (id, text) -> id + "%02d".format(text.length) + text }

    @Test fun knowsWhatACodeIsAbout() {
        assertEquals(QrContent(What.LINK, "https://daftar.example.com/a?b=C"), QrContent.of(" https://daftar.example.com/a?b=C\n"))
        assertEquals(QrContent(What.LINK, "HTTPS://EXAMPLE.COM/A"), QrContent.of("HTTPS://EXAMPLE.COM/A"))
        assertEquals(QrContent(What.TEXT, "LX4471920385"), QrContent.of("LX4471920385"))
        assertEquals("with a sentence around it", What.TEXT, QrContent.of("Buka https://example.com sekarang").what)
    }

    @Test fun readsTheNetwork() {
        assertEquals(QrContent(What.WIFI, "rahasia;123", "Kos Lantai 2"), QrContent.of("WIFI:T:WPA;S:Kos Lantai 2;P:rahasia\\;123;;"))
        assertEquals(QrContent(What.WIFI, "a:b\\c", "Rumah"), QrContent.of("WIFI:P:a:b\\\\c;S:Rumah;T:WPA;H:false;;"))
        assertEquals("without a password only the name is left", QrContent(What.WIFI, "Tamu", "Tamu"), QrContent.of("WIFI:T:nopass;S:Tamu;;"))
        assertEquals(What.TEXT, QrContent.of("WIFI:rusak").what)
    }

    @Test fun readsTheShopThatGetsTheMoney() {
        val code = fields(
            "00" to "01", "01" to "11", "26" to fields("00" to "ID.CO.QRIS.WWW", "01" to "5912345"), "52" to "5411", "53" to "360",
            "58" to "ID", "59" to "TOKO LANGKAH", "60" to "MANADO", "63" to "A1B2",
        )
        assertEquals(QrContent(What.PAYMENT, "TOKO LANGKAH", "TOKO LANGKAH"), QrContent.of(code))
        for (broken in listOf("0002010102", "00020159xxTOKO", "000201599TOKO", "0002", code.replace("5912TOKO", "5999TOKO")))
            assertEquals(broken, What.TEXT, QrContent.of(broken).what)
    }

    @Test fun linksInCodesCanBeOpened() {
        assertEquals(listOf("https://daftar.example.com/Seminar"), Links.find(with("https://Daftar.example.com/Seminar")))
        assertEquals(listOf("https://s.id/tugas1"), Links.find(with("Kumpulkan di s.id/tugas1 ya")))
        assertEquals("printed below the code as well", 1, Links.find(Samples.browser.copy(codes = listOf(Code("https://tokolangkah.id/sepatu-lari", place)))).size)
        assertEquals(setOf(Kind.LINK), Classifier.classify(with("https://daftar.example.com")))
    }

    @Test fun codesCanBeSearchedAndAreMarked() {
        val page = with("https://daftar.example.com/Seminar-UI")
        for (typed in listOf("seminar", "DAFTAR.example", "\"example.com/seminar\"")) {
            val query = Query.parse(typed)
            assertTrue(typed, query.matches(Norm.searchText(page)))
            assertEquals(typed, listOf(place), Matcher.find(page, query))
        }
        assertFalse(Query.parse("seminar").matches(Norm.searchText(Samples.note)))
        assertEquals("a word that is only written is not in the code", 1, Matcher.find(page, Query.parse("futsal")).size)
    }

    @Test fun codesAreStoredWithThePage() {
        for (page in listOf(with(), with("https://example.com", "teks é 😀"), Samples.note.copy(codes = null)))
            assertEquals(page, PageCodec.decode(PageCodec.encode(page)))
    }

    /** Version 1.1.0 wrote the same bytes, only without the codes at the end. */
    @Test fun olderPagesAreStillReadable() {
        val old = PageCodec.encode(Samples.transfer).let { it.copyOf(it.size - 4) }.also { it[0] = 1 }
        val page = PageCodec.decode(old)
        assertNull("nobody has looked for codes yet", page.codes)
        assertEquals(Samples.transfer, page.copy(codes = emptyList()))
    }

    /** The squares of a code look like letters to the OCR now and then. */
    @Test fun nothingIsReadFromTheSquares() {
        val page = PageBuilder().at(320, 1100, "Scan di sini").at(420, 1380, "EI3F").at(330, 1650, "Berlaku sampai besok").build()
        val seen = page.copy(codes = listOf(Code("https://example.com", place)))
        val draft = Draft(seen, mapOf(1 to page.lines[1], 2 to page.lines[0])).withoutNoise()
        assertEquals(listOf("Scan di sini", "Berlaku sampai besok"), draft.page.lines.map { it.text })
        assertEquals("the others are still checked", mapOf(1 to page.lines[0]), draft.doubtful)
        for (whole in listOf(page, page.copy(codes = null))) assertEquals(Draft(whole), Draft(whole).withoutNoise())
    }

    @Test fun aDraftIsOnlyDoneWhenNothingIsLeft() {
        assertTrue(Draft(with("a")).isFinal)
        assertFalse("codes", Draft(Samples.note.copy(codes = null)).isFinal)
        assertFalse("text", Draft(with(), mapOf(1 to Samples.note.lines[1])).isFinal)
    }
}
