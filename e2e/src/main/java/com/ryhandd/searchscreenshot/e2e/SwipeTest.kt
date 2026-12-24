package com.ryhandd.searchscreenshot.e2e

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** From one open screenshot to the next with a swipe. */
@RunWith(AndroidJUnit4::class)
class SwipeTest {

    @get:Rule val watch = Watch()

    private val device = Phone.device

    @Before fun start() = Sss.ready()

    /** Keeps away from the edges, where the same movement means "back" to Android. */
    private fun swipe(forward: Boolean) {
        val height = Sss.find("picture").visibleCenter.y
        val left = device.displayWidth / 6
        val right = device.displayWidth * 5 / 6
        if (forward) Phone.flick(right, left, height) else Phone.flick(left, right, height)
        device.waitForIdle()
    }

    /** Swipes until the next one is there. The first swipes may only move the picture, or come before the list is ready. */
    private fun swipeUntil(sample: Sample) {
        eventually(30) {
            swipe(forward = true)
            eventually(3) { assertTrue("${sample.name} does not come", device.hasObject(By.text(sample.fullTime))) }
        }
        assertOpen(sample)
    }

    private fun open(sample: Sample) {
        eventually { Sss.thumbnail(sample) }.click()
        assertOpen(sample)
    }

    private fun assertOpen(sample: Sample) = eventually {
        assertTrue("${sample.name} is not open", device.hasObject(By.text(sample.fullTime)))
        assertTrue(Sss.find("picture").spoken(), sample.unique in Sss.find("picture").spoken().lowercase())
    }

    @Test fun neighboursAreASwipeAway() {
        open(Sample.BANK)
        swipe(forward = false)
        SystemClock.sleep(700)
        assertOpen(Sample.BANK) // there is nothing newer
        swipe(forward = true)
        assertOpen(Sample.CHAT)
        SystemClock.sleep(500)
        Phone.keep("geser-1-berikutnya")
        // Whatever is done now is done with this one.
        Sss.tap("copy")
        assertTrue(Phone.clipboard(), "dibuang" in Phone.clipboard())
        swipe(forward = true)
        assertOpen(Sample.NIGHT)
        swipe(forward = false)
        assertOpen(Sample.CHAT)
        device.pressBack()
        Sss.summary("${Sample.entries.size} screenshot")
        assertTrue(Sss.has("gallery"))
    }

    @Test fun onlyLeadsToOtherResults() {
        Sss.type("sepatu")
        Sss.tap("kind_CHAT")
        Sss.summary("2 screenshot cocok")
        Sss.tap("strip")
        for (sample in listOf(Sample.CHAT, Sample.NIGHT)) {
            assertOpen(sample)
            eventually { assertEquals("1 cocok: sepatu", Sss.words("status")) }
            eventually { assertTrue("no marker on ${sample.name}", Phone.picture().yellow(Sss.find("picture").visibleBounds).count > 400) }
            swipe(forward = true)
        }
        SystemClock.sleep(700)
        assertOpen(Sample.NIGHT) // that was the last one
    }

    /** Close up, the finger moves the picture. Only at its edge it goes on to the next one. */
    @Test fun aZoomedPictureMovesFirst() {
        open(Sample.BANK)
        val middle = Sss.find("picture").visibleCenter
        device.click(middle.x, middle.y)
        SystemClock.sleep(100)
        device.click(middle.x, middle.y)
        SystemClock.sleep(1000)
        // Without the clock, which goes on all the time.
        val area = Sss.find("picture").visibleBounds
        fun picture() = Phone.picture().let { Bitmap.createBitmap(it, area.left, area.top, area.width(), area.height()) }
        val before = picture()
        Phone.flick(middle.x + 60, middle.x - 60, middle.y)
        SystemClock.sleep(1000)
        assertOpen(Sample.BANK)
        assertFalse("the picture did not move", before.sameAs(picture()))
        Phone.keep("geser-2-diperbesar")
        swipeUntil(Sample.CHAT)
    }

    @Test fun goesOnWhereAndroidEndedTheApp() {
        open(Sample.BANK)
        swipe(forward = true)
        assertOpen(Sample.CHAT)
        Sss.loseProcess()
        Sss.start()
        assertOpen(Sample.CHAT)
        // The list has to be put together again first.
        swipeUntil(Sample.NIGHT)
        swipe(forward = false)
        assertOpen(Sample.CHAT)
        swipe(forward = false)
        assertOpen(Sample.BANK)
    }
}
