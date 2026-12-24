package com.ryhandd.searchscreenshot

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ryhandd.searchscreenshot.core.Box
import com.ryhandd.searchscreenshot.core.Code
import com.ryhandd.searchscreenshot.core.DateRange
import com.ryhandd.searchscreenshot.core.Draft
import com.ryhandd.searchscreenshot.core.Kind
import com.ryhandd.searchscreenshot.core.Line
import com.ryhandd.searchscreenshot.core.Matcher
import com.ryhandd.searchscreenshot.core.Page
import com.ryhandd.searchscreenshot.core.PageCodec
import com.ryhandd.searchscreenshot.core.QrContent
import com.ryhandd.searchscreenshot.core.Query
import com.ryhandd.searchscreenshot.core.Twins
import com.ryhandd.searchscreenshot.core.Word
import com.ryhandd.searchscreenshot.data.Found
import com.ryhandd.searchscreenshot.data.Pending
import com.ryhandd.searchscreenshot.data.Progress
import com.ryhandd.searchscreenshot.data.ShotDb
import com.ryhandd.searchscreenshot.scan.Ocr
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import kotlin.random.Random
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The parts that need a real Android: text recognition, the database and the permissions. */
@RunWith(AndroidJUnit4::class)
class EngineTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val ocr = Ocr(context)

    // ---- reading ----

    /** An image with text at known places. */
    private inner class Drawing(width: Int, height: Int, background: Int, private val ink: Int) {
        private val bitmap: Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        private val canvas = Canvas(bitmap).apply { drawColor(background) }
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        fun text(text: String, x: Float, baseline: Float, size: Float) {
            paint.color = ink
            paint.textSize = size
            canvas.drawText(text, x, baseline, paint)
        }

        fun boxOf(text: String, word: String, x: Float, baseline: Float, size: Float): Box {
            paint.textSize = size
            val left = x + paint.measureText(text.substringBefore(word))
            return Box(left.toInt(), (baseline - size * 0.74f).toInt(), (left + paint.measureText(word)).toInt(), (baseline + size * 0.2f).toInt())
        }

        /** Draws a QR code, with the empty space around it that every code has. Returns where it is. */
        fun code(rows: String, left: Int, top: Int, dot: Int): Box {
            val lines = rows.split(" ")
            val size = lines.size * dot
            paint.color = Color.WHITE
            canvas.drawRect(left - 4f * dot, top - 4f * dot, left + size + 4f * dot, top + size + 4f * dot, paint)
            paint.color = Color.BLACK
            lines.forEachIndexed { y, line ->
                val dots = line.toLong(16)
                for (x in lines.indices) if (dots shr (lines.size - 1 - x) and 1 == 1L) {
                    canvas.drawRect(left + x * dot.toFloat(), top + y * dot.toFloat(), left + (x + 1f) * dot, top + (y + 1f) * dot, paint)
                }
            }
            return Box(left, top, left + size, top + size)
        }

        fun save(name: String): Uri {
            val file = File(context.cacheDir, name)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            return Uri.fromFile(file)
        }
    }

    /** Reads an image like a few new ones, and like one of many: quickly first, and checked later. Both have to give the same. */
    private suspend fun bothWays(uri: Uri): Page {
        val atOnce = ocr.read(uri)
        val quick = ocr.read(uri, thorough = false)
        assertTrue("nothing was left to check", quick.doubtful.isNotEmpty())
        val stored = ShotDb(context, null).use { db ->
            db.sync(listOf(found(1)))
            db.save(db.next()!!, quick)
            db.next()!!.draft!!
        }
        val checked = ocr.check(uri, stored)
        assertEquals(atOnce.page.text, checked.page.text)
        assertEquals(atOnce, checked)
        return checked.page
    }

    /** Left and right have to fit to the letter. Above and below there is only empty space. */
    private fun assertNear(expected: Box, actual: Box) {
        val beside = maxOf(abs(expected.left - actual.left), abs(expected.right - actual.right))
        val above = maxOf(abs(expected.top - actual.top), abs(expected.bottom - actual.bottom))
        assertTrue("expected $expected but the word was found at $actual", beside <= 6 && above <= 14)
    }

    @Test fun readsTextAndKnowsWhereItIs() = runBlocking {
        val note = "Catatan sepatu lari putih"
        val drawing = Drawing(1080, 1600, Color.WHITE, Color.rgb(29, 33, 38))
        drawing.text("Transfer berhasil", 90f, 300f, 54f)
        drawing.text("Rp350.000", 90f, 460f, 90f)
        drawing.text(note, 90f, 700f, 46f)
        val expected = drawing.boxOf(note, "sepatu", 90f, 700f, 46f)
        val page = ocr.read(drawing.save("terang.png")).page

        assertEquals(1080 to 1600, page.width to page.height)
        assertTrue(page.text, "Transfer berhasil" in page.text)
        assertTrue(page.text, "350.000" in page.text)
        val marks = Matcher.find(page, Query.parse("SEPATU"))
        assertEquals(page.text, 1, marks.size)
        assertNear(expected, marks.single())
    }

    @Test fun readsLightTextOnDark() = runBlocking {
        val line = "Kak, sepatu yang kemarin masih ada?"
        val drawing = Drawing(1080, 900, Color.rgb(15, 20, 24), Color.rgb(230, 235, 239))
        drawing.text(line, 70f, 420f, 46f)
        val expected = drawing.boxOf(line, "sepatu", 70f, 420f, 46f)
        val page = ocr.read(drawing.save("gelap.png")).page
        assertNear(expected, Matcher.find(page, Query.parse("sepatu")).single())
    }

    /** Scrolling screenshots are read in strips. Nothing may be lost or doubled where two strips meet. */
    @Test fun readsEveryLineOfATallImageExactlyOnce() = runBlocking {
        val first = 101
        val count = 145
        val drawing = Drawing(1080, 12_000, Color.WHITE, Color.BLACK)
        for (i in 0 until count) drawing.text("Baris nomor ${first + i} sudah dibaca", 80f, 100f + i * 82f, 44f)
        // In the first strip, in the middle and in the last one.
        for (i in listOf(3, 70, 140)) drawing.text("wa.me/628123456783", 760f, 100f + i * 82f, 28f)

        val page = bothWays(drawing.save("panjang.png"))
        assertEquals(12_000, page.height)
        val texts = page.lines.map { it.text }
        val wrong = (0 until count).filter { i -> texts.count { "nomor ${first + i} sudah" in it } != 1 }
        assertTrue("lines that are not there exactly once: ${wrong.map { it + first }}", wrong.isEmpty())
        assertEquals(page.text, 3, texts.count { "wa.me/628123456783" in it })
        val last = Matcher.find(page, Query.parse("${first + count - 1}")).single()
        assertTrue("$last", abs(last.bottom - (100 + (count - 1) * 82)) < 30)
    }

    /** Read only once, some of these came out as "examnple.com", "VWITA", "3kVWmNz9" or "wa.me/6281 23456789". */
    @Test fun readsLinksAndCodesToTheLetter() = runBlocking {
        val light = listOf(
            30f to "Jumat bit.ly/3kWmNz9 mentega rekening basis lari roti daging ongkos",
            30f to "Ikan warna ruangan ayam aman tahun tiba unduh wortel mewah akun",
            38f to "Bit.ly/3kWmNz9 lengkap mungkin No. 14 WIFI tolong",
            42f to "Sabtu daftar.example.com/seminar-ui teh teh",
            44f to "Transfer BRI ke BNI 0812-3456-7890",
            34f to "https://www.example.co.id/promo/minuman",
            24f to "Hubungi wa.me/6281234567890 atau admin@example.com",
        )
        val dark = listOf(
            30f to "Https://toko.example.com/sepatu-lari kurir alamat ibu peserta aman",
            34f to "Rp350.000 08.45 WITA sayur layar kabel menit",
            34f to "Akun pendaftaran 08.45 WITA aman mnemonic LX4471920385",
            46f to "Bit.ly/3kWmNz9 memakai minyak tomat",
            46f to "https://wa.me/628123456789",
            36f to "Https://wa.me/628123456789 lari tahun habis",
            24f to "No. rekening 1190 0112 3451 atau 119001123451",
        )
        for ((lines, drawing) in listOf(
            light to Drawing(1080, 900, Color.WHITE, Color.rgb(29, 33, 38)),
            dark to Drawing(1080, 900, Color.rgb(17, 27, 33), Color.rgb(233, 237, 239)),
        )) {
            lines.forEachIndexed { i, (size, text) -> drawing.text(text, 60f, 120f + i * 110, size) }
            assertEquals(lines.joinToString("\n") { it.second }, bothWays(drawing.save("huruf.png")).text)
        }
    }

    /** The capital "I" in "Ibu" is taken for a small "l" more often than not, and the "O" in "OTP" for a zero. */
    @Test fun findsShortWordsThatStartWithACapitalLetter() = runBlocking {
        val lines = listOf("Transfer ke Ibu Rahma", "Kode OTP 112233", "Iwan dan Ida sudah lunas", "Isi pulsa, Itu saja", "Irma, Ika, Obat batuk")
        val sizes = listOf(24f, 33f, 44f)
        val drawing = Drawing(1080, 1500, Color.WHITE, Color.rgb(29, 33, 38))
        lines.flatMap { line -> sizes.map { line to it } }.forEachIndexed { i, (text, size) -> drawing.text(text, 60f, 100f + i * 92, size) }
        val page = bothWays(drawing.save("huruf-depan.png"))
        for (word in listOf("ibu", "otp", "iwan", "ida", "isi", "itu", "irma", "ika", "obat"))
            assertEquals("$word in\n${page.text}", sizes.size, Matcher.find(page, Query.parse(word)).size)
    }

    @Test fun imageWithoutTextGivesAnEmptyPage() = runBlocking {
        val page = ocr.read(Drawing(1080, 1200, Color.rgb(159, 198, 230), Color.BLACK).save("polos.png")).page
        assertEquals(emptyList<Line>(), page.lines)
        assertEquals("", page.text)
    }

    // ---- codes ----

    private fun assertCode(text: String, place: Box, code: Code) {
        assertEquals(text, code.text)
        val off = listOf(place.left - code.box.left, place.top - code.box.top, place.right - code.box.right, place.bottom - code.box.bottom)
        assertTrue("expected $place but the code was found at ${code.box}", off.all { abs(it) <= 12 })
    }

    @Test fun readsCodesAndKnowsWhereTheyAre() = runBlocking {
        val drawing = Drawing(1080, 2400, Color.rgb(20, 24, 31), Color.WHITE)
        drawing.text("Pindai untuk membayar", 90f, 300f, 46f)
        val shop = drawing.code(QRIS, 270, 500, 12)
        drawing.text("https://toko.example.com/bayar", 90f, 1500f, 46f)
        val network = drawing.code(WIFI, 700, 1600, 5)
        val page = bothWays(drawing.save("kode.png"))
        assertEquals(page.text, listOf("Pindai untuk membayar", "https://toko.example.com/bayar"), page.lines.map { it.text })
        val codes = page.codes!!.sortedBy { it.box.top }
        assertEquals("$codes", 2, codes.size)
        assertCode(QRIS_TEXT, shop, codes[0])
        assertCode(WIFI_TEXT, network, codes[1])
        assertEquals(QrContent(QrContent.What.PAYMENT, "KAFE SENJA", "KAFE SENJA"), QrContent.of(codes[0].text))
        assertEquals(QrContent(QrContent.What.WIFI, "kopi-hangat", "Kafe Senja"), QrContent.of(codes[1].text))
    }

    /** Long screenshots are looked through in strips, and a code can lie right where two of them meet. */
    @Test fun readsCodesAnywhereOnATallImage() = runBlocking {
        for (top in listOf(1000, 2200, 3400, 9600)) {
            val drawing = Drawing(1080, 10_000, Color.WHITE, Color.BLACK)
            drawing.text("Daftar menu bulan ini", 90f, if (top < 5000) 9000f else 200f, 46f)
            val place = drawing.code(WIFI, 366, top, 12)
            val page = ocr.read(drawing.save("kode-panjang.png"), thorough = false).page
            assertEquals("codes from $top on: ${page.codes}", 1, page.codes!!.size)
            assertCode(WIFI_TEXT, place, page.codes!!.single())
            assertEquals(listOf("Daftar menu bulan ini"), page.lines.map { it.text })
        }
    }

    // ---- twins ----

    /** With another status bar, the OCR may go through the same lines in another order. */
    @Test fun twinsHaveTheSameTextWhateverTheStatusBarSays() = runBlocking {
        suspend fun read(clock: String, battery: String, number: String): Page {
            val drawing = Drawing(1080, 2400, Color.WHITE, Color.rgb(29, 33, 38))
            drawing.text(clock, 60f, 66f, 40f)
            drawing.text(battery, 960f, 64f, 36f)
            drawing.text("Transfer berhasil", 336f, 423f, 50f)
            drawing.text("Rp350.000", 324f, 685f, 90f)
            listOf(
                "Penerima" to "TOKO LANGKAH", "Catatan" to "sepatu lari putih", "Waktu" to "14.02 WITA",
                "No. referensi" to number, "Biaya admin" to "Rp0",
            ).forEachIndexed { i, (label, value) ->
                drawing.text(label, 104f, 828f + i * 138, 40f)
                drawing.text(value, 660f, 828f + i * 138, 40f)
            }
            drawing.text("Bagikan bukti", 397f, 1650f, 44f)
            drawing.text("Selesai", 464f, 1826f, 44f)
            return ocr.read(drawing.save("kembar.png")).page
        }
        val first = read("14.02", "82%", "261220140298")
        Log.i(TAG, "Urutan baris menurut OCR: ${first.lines.map { it.text }}")
        for ((clock, battery) in listOf("15.07" to "", "9.41" to "7%", "" to "100%")) {
            val second = read(clock, battery, "261220140298")
            Log.i(TAG, "Dengan \"$clock\" dan \"$battery\" di atas: ${second.lines.map { it.text }}")
            assertEquals(Twins.key(first, 1), Twins.key(second, 2))
        }
        assertNotEquals(Twins.key(first, 1), Twins.key(read("14.02", "82%", "261220140299"), 1))
    }

    // ---- database ----

    private fun page(vararg lines: String) = Page(
        1080, 2400,
        lines.mapIndexed { i, text ->
            Line(text.split(" ").mapIndexed { n, w -> Word(w, Box(60 + n * 150, 100 + i * 90, 200 + n * 150, 150 + i * 90)) })
        },
    )

    private fun found(id: Long, taken: Long = id * 1000, modified: Long = 1) =
        Found(id, "Screenshot_$id.png", taken, modified, 1000, 1080, 2400)

    private fun ShotDb.save(id: Long, page: Page, vararg doubtful: Int) =
        save(Pending(id, 1, null), Draft(page, doubtful.associateWith { page.lines[it] }))

    private fun ShotDb.ids(text: String, range: DateRange? = null) = search(Query.parse(text), range).map { it.id }

    @Test fun databaseFollowsThePhone() = ShotDb(context, null).use { db ->
        assertTrue(db.sync(listOf(found(1), found(2), found(3))))
        assertFalse("nothing changed", db.sync(listOf(found(1), found(2), found(3))))
        assertEquals("newest first", 3L, db.next()?.id)

        db.save(3, page("Transfer berhasil", "Rp350.000", "No. referensi 123", "Penerima Budi"))
        db.save(2, page("Oke, sepatu lamanya jangan dibuang"))
        assertEquals(Progress(total = 3, done = 2, drafts = 0), db.progress())
        assertEquals(listOf(2L), db.ids("sepatu"))
        assertEquals("numbers without dots", listOf(3L), db.ids("350000"))
        assertEquals("every word has to be there", emptyList<Long>(), db.ids("sepatu budi"))
        assertEquals("unread ones are listed too", listOf(3L, 2L, 1L), db.ids(""))
        assertEquals(setOf(Kind.TRANSACTION), db.shot(3)!!.kinds)
        assertEquals("Oke, sepatu lamanya jangan dibuang", db.page(2)!!.text)

        assertTrue("a changed file is read again", db.sync(listOf(found(1), found(2, modified = 9), found(3))))
        assertNull(db.page(2))
        assertEquals(emptyList<Long>(), db.ids("sepatu"))

        assertTrue("a deleted file disappears with its text", db.sync(listOf(found(1), found(2, modified = 9))))
        assertNull(db.page(3))
        assertEquals(emptyList<Long>(), db.ids("350000"))
        db.save(3, page("terlambat"))
        assertEquals("saving a deleted one does nothing", emptyList<Long>(), db.ids("terlambat"))

        db.remove(listOf(1, 2))
        assertEquals(Progress(0, 0, 0), db.progress())
    }

    @Test fun brokenImageDoesNotBlockTheRest() = ShotDb(context, null).use { db ->
        db.sync(listOf(found(1), found(2)))
        db.fail(2)
        assertEquals("the healthy one goes first now", 1L, db.next()?.id)
        db.save(1, page("aman"))
        db.fail(2)
        db.fail(2)
        assertNull("given up after three tries", db.next())
        assertEquals(Progress(total = 2, done = 2, drafts = 0), db.progress())
    }

    @Test fun draftsCanBeSearchedAndAreCheckedWhenEverythingIsRead() = ShotDb(context, null).use { db ->
        val draft = Draft(page("Kode OTP 112233", "dari lbu Rahma"), mapOf(1 to page("dari lbu Rah ma").lines.single()))
        db.sync(listOf(found(1), found(2), found(3)))
        db.save(Pending(3, 1, null), draft)
        assertEquals(Progress(total = 3, done = 1, drafts = 1), db.progress())
        assertEquals(listOf(3L), db.ids("otp"))
        assertEquals("unread ones go first", 2L, db.next()!!.id)
        assertEquals("somebody is looking at it", 3L, db.next(wanted = 3)!!.id)
        db.save(2, page("aman"))
        db.save(1, page("aman"))

        val next = db.next()!!
        assertEquals(3L to draft, next.id to next.draft)
        db.save(next, Draft(page("Kode OTP 112233", "dari Ibu Rahma")))
        assertEquals(Progress(total = 3, done = 3, drafts = 0), db.progress())
        assertEquals(listOf(3L), db.ids("ibu"))
        assertNull(db.next())
    }

    @Test fun draftThatCannotBeCheckedKeepsItsText() = ShotDb(context, null).use { db ->
        db.sync(listOf(found(1)))
        db.save(1, page("masih ketemu"), 0)
        repeat(3) { db.fail(1) }
        assertNull(db.next())
        assertEquals(listOf(1L), db.ids("ketemu"))
        assertEquals(Progress(total = 1, done = 1, drafts = 0), db.progress())
    }

    @Test fun changedImageIsNotMixedUpWithItsOldDraft() = ShotDb(context, null).use { db ->
        db.sync(listOf(found(1)))
        db.save(1, page("yang lama"), 0)
        val old = db.next()!!
        db.sync(listOf(found(1, modified = 2)))
        db.save(old, Draft(page("yang lama")))
        assertEquals("the check of the old image came too late", emptyList<Long>(), db.ids("lama"))
        assertNull("read from the start", db.next()!!.draft)
    }

    @Test fun favouritesOutliveTheirScreenshot() = ShotDb(context, null).use { db ->
        db.sync(listOf(found(1), found(2), found(3)))
        db.star(listOf(1, 3), true)
        db.star(listOf(3), true)
        assertEquals(listOf(3L, 1L), db.search(Query.parse("")).filter { it.star }.map { it.id })
        db.star(listOf(3), false)
        assertFalse(db.shot(3)!!.star)
        // To the trash and back: gone for a while, and a favourite again.
        db.remove(listOf(1))
        assertNull(db.shot(1))
        db.sync(listOf(found(1), found(2), found(3)))
        assertTrue(db.shot(1)!!.star)
    }

    @Test fun handsOutEveryPageThatIsKnown() = ShotDb(context, null).use { db ->
        db.sync(listOf(found(1), found(2), found(3)))
        db.save(1, page("yang lama"))
        db.save(3, page("yang baru"), 0)
        val seen = ArrayList<Pair<Long, String>>()
        db.eachPage { shot, page -> seen += shot.id to page.text }
        assertEquals("newest first, without the unread one", listOf(3L to "yang baru", 1L to "yang lama"), seen)
    }

    /**
     * What older versions left on the phone. After the update nothing may be gone or read again. Only QR codes still have to be
     * looked for, because nobody did that before.
     */
    @Test fun updateKeepsWhatWasReadBefore() {
        for (version in 1..2) updateFrom(version)
    }

    private fun updateFrom(version: Int) {
        context.deleteDatabase(OLD)
        context.openOrCreateDatabase(OLD, Context.MODE_PRIVATE, null).use { db ->
            db.execSQL(
                """CREATE TABLE shot(
                    id INTEGER PRIMARY KEY, name TEXT NOT NULL, taken INTEGER NOT NULL, modified INTEGER NOT NULL,
                    size INTEGER NOT NULL, width INTEGER NOT NULL, height INTEGER NOT NULL,
                    state INTEGER NOT NULL DEFAULT 0, tries INTEGER NOT NULL DEFAULT 0,
                    kinds INTEGER NOT NULL DEFAULT 0)""",
            )
            db.execSQL("CREATE INDEX shot_taken ON shot(taken)")
            db.execSQL("CREATE INDEX shot_state ON shot(state)")
            db.execSQL("CREATE TABLE content(id INTEGER PRIMARY KEY REFERENCES shot(id) ON DELETE CASCADE, search TEXT NOT NULL)")
            db.execSQL("CREATE TABLE page(id INTEGER PRIMARY KEY REFERENCES shot(id) ON DELETE CASCADE, data BLOB NOT NULL)")
            for (id in 1..2) db.execSQL("INSERT INTO shot(id,name,taken,modified,size,width,height,state) VALUES($id,'a.png',$id,1,1,1080,2400,${2 - id})")
            db.execSQL("INSERT INTO content VALUES(1,'sepatu lama')")
            // They wrote the same bytes, only without the codes at the end.
            val before = PageCodec.encode(page("Sepatu lama")).let { it.copyOf(it.size - 4) }.also { it[0] = 1 }
            db.execSQL("INSERT INTO page VALUES(1,?)", arrayOf(before))
            if (version == 2) {
                db.execSQL("CREATE TABLE doubt(id INTEGER PRIMARY KEY REFERENCES shot(id) ON DELETE CASCADE, lines TEXT NOT NULL, data BLOB NOT NULL)")
                db.execSQL("INSERT INTO shot(id,name,taken,modified,size,width,height,state) VALUES(3,'c.png',0,1,1,1080,2400,3)")
                db.execSQL("INSERT INTO content VALUES(3,'sepatu lama')")
                db.execSQL("INSERT INTO page VALUES(3,?)", arrayOf(before))
                db.execSQL("INSERT INTO doubt VALUES(3,'0',?)", arrayOf(before))
            }
            db.version = version
        }
        ShotDb(context, OLD).use { db ->
            val read = version // one more in the newer database
            assertEquals(Progress(total = read + 1, done = read, drafts = read), db.progress())
            assertEquals(if (version == 1) listOf(1L) else listOf(1L, 3L), db.ids("sepatu"))
            assertEquals("Sepatu lama", db.page(1)!!.text)
            assertEquals("the unread one goes first", 2L, db.next()!!.id)
            db.save(2, page("baru"))
            assertFalse(db.shot(1)!!.star)
            db.star(listOf(1), true)
            assertTrue(db.shot(1)!!.star)

            val next = db.next()!!
            assertEquals(1L, next.id)
            assertEquals("the text is not read again", emptyMap<Int, Line>(), next.draft!!.doubtful)
            assertNull(next.draft!!.page.codes)
            db.save(next, Draft(next.draft!!.page.copy(codes = emptyList())))
            if (version == 2) {
                val doubtful = db.next()!!
                assertEquals(3L to setOf(0), doubtful.id to doubtful.draft!!.doubtful.keys)
                db.save(doubtful, Draft(page("Sepatu lama")))
            }
            assertNull(db.next())
            assertEquals(Progress(total = read + 1, done = read + 1, drafts = 0), db.progress())
        }
        context.deleteDatabase(OLD)
    }

    @Test fun dateFilterIncludesBothDays() = ShotDb(context, null).use { db ->
        val zone = ZoneId.systemDefault()
        val day = LocalDate.of(2026, 12, 20)
        fun at(d: LocalDate, hour: Int, minute: Int) = d.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
        db.sync(
            listOf(
                found(1, at(day.minusDays(1), 23, 59)), found(2, at(day, 0, 0)),
                found(3, at(day.plusDays(1), 23, 59)), found(4, at(day.plusDays(2), 0, 0)),
            ),
        )
        assertEquals(listOf(3L, 2L), db.ids("", DateRange(day, day.plusDays(1))))
        assertEquals(listOf(2L), db.ids("", DateRange(day, day)))
    }

    /** Ten thousand screenshots with about ninety words each, in a real file. */
    @Test fun searchStaysFastWithTenThousandScreenshots() {
        context.deleteDatabase(BIG)
        ShotDb(context, BIG).use { db ->
            val random = Random(7)
            val words = List(4000) { List(random.nextInt(2, 5)) { SYLLABLES[random.nextInt(SYLLABLES.size)] }.joinToString("") }
            db.sync(List(10_000) { found(it + 1L) })
            for (id in 1L..10_000L) {
                val lines = Array(18) { List(5) { words[random.nextInt(words.size)] }.joinToString(" ") }
                if (id % 500 == 0L) lines[4] = "catatan sepatu lari putih"
                db.save(id, page(*lines))
            }
            assertEquals(20, db.ids("sepatu").size)
            val rare = List(7) { measureTimeMillis { db.ids("sepatu") } }.sorted()[3]
            val two = List(7) { measureTimeMillis { db.ids("sepatu putih") } }.sorted()[3]
            val all = List(7) { measureTimeMillis { db.ids("") } }.sorted()[3]
            Log.i(TAG, "10.000 screenshot: satu kata $rare ms, dua kata $two ms, daftar lengkap $all ms")
            assertTrue("one word took $rare ms", rare < 400)
            assertTrue("two words took $two ms", two < 400)
            assertTrue("the full list took $all ms", all < 600)
        }
        context.deleteDatabase(BIG)
    }

    // ---- promises ----

    /** Libraries bring translations along. One with the name of a text of ours would be shown in its place, without a warning. */
    @Test fun noLibraryReplacesOurTexts() {
        fun speaking(language: String) = context.createConfigurationContext(Configuration().apply { setLocale(Locale.forLanguageTag(language)) })
        // Nobody translates into Esperanto, so there it is always the text from our own list.
        val ours = speaking("eo")
        val shown = speaking("id-ID")
        val ids = R.string::class.java.fields.map { it.getInt(null) }
        assertTrue("only ${ids.size} texts", ids.size > 100)
        for (id in ids) assertEquals(context.resources.getResourceEntryName(id), ours.getString(id), shown.getString(id))
    }

    @Test fun hasNoWayToTheInternet() {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        val asked = info.requestedPermissions.orEmpty().toList()
        Log.i(TAG, "Izin yang diminta: $asked")
        assertFalse(Manifest.permission.INTERNET in asked)
        assertFalse(Manifest.permission.ACCESS_NETWORK_STATE in asked)
        assertEquals(PackageManager.PERMISSION_DENIED, context.checkSelfPermission(Manifest.permission.INTERNET))
    }

    private companion object {
        const val TAG = "SSS-UJI"
        const val BIG = "besar.db"
        const val OLD = "lama.db"

        /** QR codes, row by row: a bit for each dot, the first one on the left. */
        const val WIFI_TEXT = "WIFI:T:WPA;S:Kafe Senja;P:kopi-hangat;;"
        const val WIFI =
            "1fd8577f 10531941 174e945d 175dae5d 1740b65d 10490a41 1fd5557f 00193e00 16e5144b 0f1ad356 1b68c85e 019de308 " +
                "15cb0c3c 1289f600 19514b3f 1a9da648 1277049d 01aaab01 15662cb0 00900da7 0f5fbff7 0018dd14 1fde9752 10580712 " +
                "174549f8 175f6fad 175c4025 1047251a 1fd6276e"
        const val QRIS_TEXT = "00020101021126430017ID.CO.EXAMPLE.WWW01180000000000000000005204581253033605802ID5910KAFE SENJA6006MANADO63040000"
        const val QRIS =
            "1fd58890517f 1059290a7241 174b2e7a125d 1753ac52435d 174d5bf4a75d 10411f19e041 1fd55555557f 00109d1fe100 16ea9ff5274b " +
                "1f01c5b8692b 1c4e1ba47e89 17851aea142a 05669e9242e4 1ca1f9e492c1 1fd42825ea10 042d4e65f915 137e693c9d04 062d1eb934b1 " +
                "1fc25f5c87ec 010fa12ba2e9 15f62bfd2dfe 1513f51e5114 0757a954715b 0d176b1e1512 17f727fa4ff8 0e27d06c9222 0ef8fb49e92a " +
                "08ab71b1ff04 035b0134937d 0fa173b9261a 03e5221e843e 0531fe54a088 1b5b88d3e82d 1b283ea069ef 015a40295f4d 0f080fea1e53 " +
                "134ce5fa49f8 0018f314ab1b 1fdcad51d550 105171197916 1742f1f4dbf6 175fea49b42d 175a181667a2 104b45d7a041 1fd670092748"
        val SYLLABLES = listOf("ka", "ri", "mu", "so", "ten", "da", "gi", "ber", "la", "nu", "pe", "jo", "sa", "tik", "wa", "ro", "ma", "ni", "be", "ku")
    }
}
