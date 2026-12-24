package com.ryhandd.searchscreenshot.e2e

import android.graphics.Rect
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Typing a word, and the marker over it on the images. */
@RunWith(AndroidJUnit4::class)
class SearchTest {

    @get:Rule val watch = Watch()

    private val shoes = Sample.entries.filter { it.shoes }

    @Before fun start() = Sss.ready()

    @Test fun findsWhatIsTyped() {
        // With real key presses, the way a keyboard does it.
        Sss.tap("search")
        Phone.sh("input text sepatu")
        Sss.summary("${shoes.size} screenshot cocok")
        eventually {
            assertEquals("Semua ${shoes.size}", Sss.words("kind_ALL"))
            assertEquals("Transaksi 1", Sss.words("kind_TRANSACTION"))
            assertEquals("Resi 1", Sss.words("kind_RECEIPT"))
            assertEquals("Chat 2", Sss.words("kind_CHAT"))
            assertEquals("Link 1", Sss.words("kind_LINK"))
        }

        Sss.type("SEPATU")
        Sss.summary("${shoes.size} screenshot cocok")
        Sss.type("putih sepatu") // both words, in any order
        Sss.summary("3 screenshot cocok")
        Sss.type("350000") // written as Rp350.000 on the images
        Sss.summary("2 screenshot cocok")
        Sss.type("nomor 261220140298x")
        eventually { assertTrue(Sss.words("empty"), "Tidak ketemu" in Sss.words("empty")) }

        Sss.tap("clear")
        Sss.summary("${Sample.entries.size} screenshot")
        assertTrue(Sss.has("gallery"))
    }

    @Test fun marksTheWordInEveryResult() {
        Sss.type("sepatu")
        Sss.summary("${shoes.size} screenshot cocok")
        // A new search starts at the top. The list may come a moment after the text, and the images do for sure.
        eventually { assertEquals("this is not the top of the list", shoes.first().name, markedResults().firstOrNull()) }
        val seen = LinkedHashSet<String>()
        repeat(8) {
            eventually { seen += markedResults().ifEmpty { throw AssertionError("no result is on the screen") } }
            if (seen.size < shoes.size) Sss.scroll("strips")
        }
        assertEquals(shoes.map { it.name }.toSet(), seen)
    }

    /** Checks every result that is completely on the screen. */
    private fun markedResults(): List<String> {
        val screen = Phone.picture()
        return Sss.all("strip").mapNotNull { strip ->
            val area = strip.visibleBounds
            val image = (area.width() * 0.31f).toInt()
            val sample = shoes.find { it.shownTime in strip.words() }
            if (sample == null || area.height() < image * 1.2f) return@mapNotNull null
            area.bottom = area.top + image
            val marker = screen.yellow(area)
            assertTrue("no marker on ${sample.name}", marker.count > 150)
            assertTrue("the marker covers all of ${sample.name}", marker.share < 0.25f)
            sample.name
        }
    }

    @Test fun marksTheRightSpotOnTheScreenshot() {
        Sss.type("sepatu")
        Sss.summary("${shoes.size} screenshot cocok")
        eventually { assertTrue(Sss.words("strip"), Sample.BANK.shownTime in Sss.words("strip")) } // newest first
        Sss.tap("strip")
        eventually(15) { assertEquals("1 cocok: sepatu", Sss.words("status")) }

        eventually {
            val word = Sss.onScreen(SHOES_ON_BANK)
            val marker = Phone.picture().yellow(Sss.find("picture").visibleBounds)
            assertTrue("the word at $word is not covered", Phone.picture().yellow(word).share > 0.35f)
            val beside = (word.height() * 0.4f).toInt()
            val above = (word.height() * 0.7f).toInt()
            val allowed = Rect(word.left - beside, word.top - above, word.right + beside, word.bottom + above)
            assertTrue("the marker is at ${marker.box}, the word at $word", allowed.contains(marker.box))
            assertTrue("only ${marker.box} of the word at $word is covered", marker.box.left <= word.left + 1 && marker.box.right >= word.right - 1)
        }
        Phone.keep("detail-sorotan")
    }

    @Test fun marksLightTextOnDark() {
        Sss.open(Sample.NIGHT)
        eventually {
            val screen = Phone.picture()
            val marker = screen.yellow(Sss.find("picture").visibleBounds)
            assertTrue("no marker on the dark screenshot", marker.count > 400)
            // Dark letters on yellow: enough yellow to see it, enough dark to read it.
            assertTrue("yellow ${screen.yellow(marker.box).share}", screen.yellow(marker.box).share in 0.4f..0.95f)
        }
        Phone.keep("detail-sorotan-gelap")
    }

    @Test fun jumpsBetweenMatchesOfALongScreenshot() {
        Sss.type("promo")
        Sss.summary("1 screenshot cocok")
        Sss.tap("strip")
        eventually(15) { assertEquals("1/18", Sss.words("position")) }
        assertTrue(Sss.words("status"), Sss.words("status").startsWith("18 cocok: promo"))
        Sss.tap("next")
        eventually { assertEquals("2/18", Sss.words("position")) }
        Sss.tap("previous")
        Sss.tap("previous")
        eventually { assertEquals("18/18", Sss.words("position")) }
        eventually { assertTrue(Phone.picture().yellow(Sss.find("picture").visibleBounds).count > 100) }
        Phone.keep("detail-panjang-terakhir")
    }

    @Test fun opensALongScreenshotAtTheMatch() {
        Sss.open(Sample.TERMS) // the word is at the very end of 9600 pixels
        eventually { assertTrue("the match is out of view", Phone.picture().yellow(Sss.find("picture").visibleBounds).count > 400) }
        Phone.keep("detail-panjang")
    }

    @Test fun zoomKeepsTheMarkerOnTheWord() {
        Sss.open(Sample.BANK)
        fun marker() = Phone.picture().yellow(Sss.find("picture").visibleBounds).box
        val before = eventually { marker().also { assertTrue(it.width() > 40) } }
        val x = before.centerX()
        val y = before.centerY()

        // A double tap zooms in on the spot under the finger.
        Phone.device.click(x, y)
        SystemClock.sleep(100) // without a pause, both count as one tap
        Phone.device.click(x, y)
        eventually {
            val near = marker()
            assertTrue("before $before, after $near", near.height() > before.height() * 1.8f && near.contains(x, y))
        }
        Phone.keep("detail-zoom")

        // Pinching all the way out leads back to the whole screenshot.
        eventually(20) {
            Sss.find("picture").pinchClose(0.9f)
            val after = marker()
            val moved = listOf(after.left - before.left, after.top - before.top, after.right - before.right, after.bottom - before.bottom)
            assertTrue("before $before, after $after", moved.all { it in -4..4 })
        }
    }

    @Test fun keepsTheSearchWhenAndroidEndsTheApp() {
        Sss.open(Sample.BANK)
        Sss.loseProcess()
        Sss.start()
        eventually(20) { assertTrue(Sss.words("status").startsWith("1 cocok: langkah")) }
        Phone.device.pressBack()
        Sss.summary("1 screenshot cocok")
        assertEquals("langkah", Sss.find("search").text)
    }

    @Test fun backLeavesTheSearchFirst() {
        Sss.type("sepatu")
        Sss.summary("${shoes.size} screenshot cocok")
        Sss.tap("kind_CHAT")
        Sss.summary("2 screenshot cocok")
        Phone.device.pressBack()
        Sss.summary("${Sample.entries.size} screenshot")
        assertFalse(Sss.has("strips"))
        Phone.device.pressBack()
        eventually { assertFalse("the app is still in front", Sss.has("search")) }
    }

    private companion object {
        /** The word "sepatu" on `contoh/transfer.png`, measured in its pixels. */
        val SHOES_ON_BANK = Rect(659, 932, 791, 975)
    }
}
