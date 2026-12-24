package com.ryhandd.searchscreenshot.e2e

import android.graphics.Bitmap
import android.graphics.Rect
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Lines that are black in the copy that is shared, while the screenshot itself stays as it is. */
@RunWith(AndroidJUnit4::class)
class CoverTest {

    @get:Rule val watch = Watch()

    private val device = Phone.device

    @Before fun start() = Sss.ready()

    private fun tapOn(spot: Rect) = Sss.onScreen(spot).let { device.click(it.centerX(), it.centerY()) }

    private fun status(expected: String) = eventually { assertEquals(expected, Sss.words("cover_status")) }

    /** On the screen as well, before anything is sent. */
    private fun assertBlackOnTheScreen(spot: Rect) = eventually {
        val shown = Phone.picture().brightest(Sss.onScreen(spot))
        assertTrue("something of $spot can still be seen: $shown", shown < 12)
    }

    @Test fun sharesACopyWithBlackLines() {
        Sss.open(Sample.BANK)
        Sss.tap("cover")
        status("Ketuk baris yang mau ditutup. Aslinya tidak berubah.")
        assertFalse(Sss.find("cover_share").isEnabled)
        tapOn(NOTE)
        status("1 bagian ditutup di salinan yang dibagikan.")
        tapOn(REFERENCE)
        status("2 bagian ditutup di salinan yang dibagikan.")
        tapOn(AMOUNT)
        status("3 bagian ditutup di salinan yang dibagikan.")
        tapOn(AMOUNT) // not that one after all
        status("2 bagian ditutup di salinan yang dibagikan.")
        assertBlackOnTheScreen(NOTE)
        assertBlackOnTheScreen(REFERENCE)
        Phone.keep("sensor-1")

        val shared = Phone.receive { Sss.tap("cover_share") }
        assertTrue("the receiver may not read the copy", shared.allowed)
        val copy = shared.pictures.single().bitmap()
        assertCovered(copy, Sample.BANK.bytes().bitmap(), listOf(NOTE, REFERENCE), exactly = true)
        assertArrayEquals("the screenshot itself was changed", Sample.BANK.bytes(), Sample.BANK.stored())
        keep(copy, "sensor-2-salinan")

        // Back in the app everything is still there, in case another app is wanted as well.
        status("2 bagian ditutup di salinan yang dibagikan.")
        Sss.tap("cover_cancel")
        eventually { assertTrue(Sss.has("copy")) }
        assertTrue("the black does not go away", Phone.picture().brightest(Sss.onScreen(NOTE)) > 100)
    }

    /** Fast fingers: one line right after the other is not a double tap, which would only zoom in. */
    @Test fun everyQuickTapCounts() {
        Sss.open(Sample.BANK)
        Sss.tap("cover")
        status("Ketuk baris yang mau ditutup. Aslinya tidak berubah.")
        val lines = listOf(NOTE, REFERENCE, AMOUNT)
        for (place in lines.map { Sss.onScreen(it) }) device.click(place.centerX(), place.centerY())
        status("3 bagian ditutup di salinan yang dibagikan.")
        lines.forEach(::assertBlackOnTheScreen)
    }

    @Test fun coversPickedLinesOfAPhotoFile() {
        Sss.open(Sample.CHAT)
        tapOn(REPLY)
        eventually { assertTrue(Sss.words("status"), Sss.words("status").startsWith("1 baris dipilih")) }
        Sss.tap("cover")
        status("1 bagian ditutup di salinan yang dibagikan.")
        assertBlackOnTheScreen(REPLY)
        val shared = Phone.receive { Sss.tap("cover_share") }.pictures.single()
        assertEquals("a JPEG stays one", listOf(0xFF, 0xD8), shared.take(2).map { it.toInt() and 0xFF })
        assertCovered(shared.bitmap(), Sample.CHAT.bytes().bitmap(), listOf(REPLY), exactly = false)

        // Going back ends the covering, and does not leave the screenshot.
        device.pressBack()
        eventually { assertFalse(Sss.has("cover_status")) }
        assertTrue(Sss.has("picture"))
    }

    @Test fun coversACode() {
        Sss.open(Sample.CAFE)
        Sss.tap("cover")
        status("Ketuk baris yang mau ditutup. Aslinya tidak berubah.")
        tapOn(WIFI)
        status("1 bagian ditutup di salinan yang dibagikan.")
        assertBlackOnTheScreen(WIFI)
        Phone.keep("sensor-3-kode")
        val copy = Phone.receive { Sss.tap("cover_share") }.pictures.single().bitmap()
        assertCovered(copy, Sample.CAFE.bytes().bitmap(), listOf(WIFI), exactly = true)
    }

    /** Black where it should be, and everywhere else like before. JPEG never gives [exactly] the same picture back. */
    private fun assertCovered(copy: Bitmap, original: Bitmap, parts: List<Rect>, exactly: Boolean) {
        for (part in parts) {
            // The colours of JPEG run a bit at an edge.
            val inside = Rect(part).apply { if (!exactly) inset(8, 8) }
            val brightest = copy.brightest(inside)
            assertTrue("something of $part is left: $brightest", brightest <= if (exactly) 0 else 24)
        }
        val around = parts.map { Rect(it).apply { inset(-30, -30) } }
        val (most, average) = copy.difference(original, around)
        if (exactly) assertEquals("other parts were changed as well", 0, most)
        else assertTrue("other parts were changed as well: $average", average < 2f)
    }

    private fun keep(picture: Bitmap, name: String) = Phone.keep(name, picture)

    private companion object {
        /** On `contoh/transfer.png` and `contoh/chat.jpg`, measured in their pixels. */
        val AMOUNT = Rect(324, 595, 758, 685)
        val NOTE = Rect(659, 932, 975, 975)
        val REFERENCE = Rect(676, 1210, 976, 1242)
        val REPLY = Rect(82, 334, 715, 387)
        val WIFI = CopyTest.WIFI
    }
}
