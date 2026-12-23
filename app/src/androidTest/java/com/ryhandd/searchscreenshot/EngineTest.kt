package com.ryhandd.searchscreenshot

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ryhandd.searchscreenshot.core.Box
import com.ryhandd.searchscreenshot.core.DateRange
import com.ryhandd.searchscreenshot.core.Kind
import com.ryhandd.searchscreenshot.core.Line
import com.ryhandd.searchscreenshot.core.Matcher
import com.ryhandd.searchscreenshot.core.Page
import com.ryhandd.searchscreenshot.core.Query
import com.ryhandd.searchscreenshot.core.Word
import com.ryhandd.searchscreenshot.data.Found
import com.ryhandd.searchscreenshot.data.ShotDb
import com.ryhandd.searchscreenshot.scan.Ocr
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.random.Random
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

        fun save(name: String): Uri {
            val file = File(context.cacheDir, name)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            return Uri.fromFile(file)
        }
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
        val page = ocr.read(drawing.save("terang.png"))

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
        val page = ocr.read(drawing.save("gelap.png"))
        assertNear(expected, Matcher.find(page, Query.parse("sepatu")).single())
    }

    /** Scrolling screenshots are read in strips. Nothing may be lost or doubled where two strips meet. */
    @Test fun readsEveryLineOfATallImageExactlyOnce() = runBlocking {
        val first = 101
        val count = 145
        val drawing = Drawing(1080, 12_000, Color.WHITE, Color.BLACK)
        for (i in 0 until count) drawing.text("Baris nomor ${first + i} sudah dibaca", 80f, 100f + i * 82f, 44f)
        val page = ocr.read(drawing.save("panjang.png"))

        assertEquals(12_000, page.height)
        val texts = page.lines.map { it.text }
        val wrong = (0 until count).filter { i -> texts.count { "nomor ${first + i} sudah" in it } != 1 }
        assertTrue("lines that are not there exactly once: ${wrong.map { it + first }}", wrong.isEmpty())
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
            assertEquals(lines.joinToString("\n") { it.second }, ocr.read(drawing.save("huruf.png")).text)
        }
    }

    /** The capital "I" in "Ibu" is taken for a small "l" more often than not, and the "O" in "OTP" for a zero. */
    @Test fun findsShortWordsThatStartWithACapitalLetter() = runBlocking {
        val lines = listOf("Transfer ke Ibu Rahma", "Kode OTP 112233", "Iwan dan Ida sudah lunas", "Isi pulsa, Itu saja", "Irma, Ika, Obat batuk")
        val sizes = listOf(24f, 33f, 44f)
        val drawing = Drawing(1080, 1500, Color.WHITE, Color.rgb(29, 33, 38))
        lines.flatMap { line -> sizes.map { line to it } }.forEachIndexed { i, (text, size) -> drawing.text(text, 60f, 100f + i * 92, size) }
        val page = ocr.read(drawing.save("huruf-depan.png"))
        for (word in listOf("ibu", "otp", "iwan", "ida", "isi", "itu", "irma", "ika", "obat"))
            assertEquals("$word in\n${page.text}", sizes.size, Matcher.find(page, Query.parse(word)).size)
    }

    @Test fun imageWithoutTextGivesAnEmptyPage() = runBlocking {
        val page = ocr.read(Drawing(1080, 1200, Color.rgb(159, 198, 230), Color.BLACK).save("polos.png"))
        assertEquals(emptyList<Line>(), page.lines)
        assertEquals("", page.text)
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

    private fun ShotDb.ids(text: String, range: DateRange? = null) = search(Query.parse(text), range).map { it.id }

    @Test fun databaseFollowsThePhone() = ShotDb(context, null).use { db ->
        assertTrue(db.sync(listOf(found(1), found(2), found(3))))
        assertFalse("nothing changed", db.sync(listOf(found(1), found(2), found(3))))
        assertEquals("newest first", 3L, db.nextWaiting())

        db.save(3, page("Transfer berhasil", "Rp350.000", "No. referensi 123", "Penerima Budi"))
        db.save(2, page("Oke, sepatu lamanya jangan dibuang"))
        assertEquals(3 to 2, db.progress())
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
        assertEquals(0 to 0, db.progress())
    }

    @Test fun brokenImageDoesNotBlockTheRest() = ShotDb(context, null).use { db ->
        db.sync(listOf(found(1), found(2)))
        db.fail(2)
        assertEquals("the healthy one goes first now", 1L, db.nextWaiting())
        db.save(1, page("aman"))
        db.fail(2)
        db.fail(2)
        assertNull("given up after three tries", db.nextWaiting())
        assertEquals(2 to 2, db.progress())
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
        val SYLLABLES = listOf("ka", "ri", "mu", "so", "ten", "da", "gi", "ber", "la", "nu", "pe", "jo", "sa", "tik", "wa", "ro", "ma", "ni", "be", "ku")
    }
}
