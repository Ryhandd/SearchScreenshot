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

/** Builds a page the way the OCR would: every char 20 px wide, every line 40 px high. */
class PageBuilder(private val width: Int = 1080, private val height: Int = 2400) {
    private val lines = mutableListOf<Line>()

    fun at(x: Int, y: Int, text: String) = apply {
        var left = x
        lines += Line(text.split(' ').map { w ->
            Word(w, Box(left, y, left + w.length * 20, y + 40)).also { left += w.length * 20 + 20 }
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

    @Test fun everyIndexHitCanBeMarked() {
        val pages = with(Samples) { listOf(transfer, parcel, chat, browser, note) }
        for (page in pages) for (q in listOf("sepatu", "42", "350000", "a", "lx44", "des 2026", "\"lari a\"")) {
            val query = Query.parse(q)
            if (query.matches(Norm.searchText(page))) assertTrue(q, Matcher.find(page, query).isNotEmpty())
        }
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
