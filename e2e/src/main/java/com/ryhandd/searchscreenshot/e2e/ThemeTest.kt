package com.ryhandd.searchscreenshot.e2e

import android.content.res.Resources
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalDate
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Light or dark: like the phone, or always the one that was chosen. */
@RunWith(AndroidJUnit4::class)
class ThemeTest {

    @get:Rule val watch = Watch()

    @Before fun start() = Sss.ready()

    @Test fun followsThePhone() {
        Sss.tap("settings")
        eventually { assertTrue("a fresh app does not follow the phone", Sss.find("theme_PHONE").isChecked) }
        looks(dark = false)
        Phone.keep("tema-1-ikut-hp")
        phone(dark = true)
        looks(dark = true)
        phone(dark = false)
        looks(dark = false)
    }

    @Test fun darkOnALightPhone() {
        Sss.tap("settings")
        choose("DARK")
        looks(dark = true)
        Phone.keep("tema-2-gelap-di-hp-terang")

        // The sheet and the calendar are windows of their own. The calendar has to speak Indonesian as before.
        Phone.device.pressBack()
        Sss.tap("period")
        eventually { assertTrue("the sheet is light", isDark(Sss.find("period_custom").visibleBounds)) }
        Phone.keep("tema-3-gelap-tanggal")
        Sss.tap("period_custom")
        eventually { assertTrue("the calendar is light", isDark(Sss.day(LocalDate.now()).visibleBounds)) }
        Phone.keep("tema-4-gelap-kalender")
        Sss.tapText("Batal")

        // It is remembered, until the phone is allowed to decide again.
        Sss.loseProcess()
        Sss.start()
        Sss.tap("settings")
        looks(dark = true)
        choose("PHONE")
        looks(dark = false)
    }

    @Test fun lightOnADarkPhone() {
        phone(dark = true)
        Sss.tap("settings")
        looks(dark = true)
        choose("LIGHT")
        looks(dark = false)
        Phone.keep("tema-5-terang-di-hp-gelap")

        // What happens to the phone in the meantime makes no difference.
        phone(dark = false)
        phone(dark = true)
        SystemClock.sleep(1500)
        looks(dark = false)
    }

    /** No white flash at night: what Android shows while the app starts has the chosen colour too. */
    @Test fun startsInTheChosenColour() {
        assumeTrue("Android can be told since version 12", Build.VERSION.SDK_INT >= 31)
        for (dark in listOf(true, false)) {
            phone(dark = !dark)
            Sss.tap("settings")
            choose(if (dark) "DARK" else "LIGHT")
            looks(dark)
            val name = if (dark) "tema-6-pembuka-gelap" else "tema-7-pembuka-terang"
            val seen = coloursOfAStart(name)
            val list = seen.joinToString { hex(it) }
            assertTrue("the start was not seen, only $list", seen.any { near(it, paper(dark)) })
            assertFalse("the start flashes: $list", seen.any { near(it, paper(!dark)) })
        }
    }

    private fun phone(dark: Boolean) {
        Phone.sh("cmd uimode night ${if (dark) "yes" else "no"}")
    }

    private fun choose(theme: String) {
        Sss.tap("theme_$theme")
        eventually { assertTrue("$theme is not chosen", Sss.find("theme_$theme").isChecked) }
    }

    /** The settings, down to the parts that Android draws over them: the clock, and what lies behind its buttons. */
    private fun looks(dark: Boolean) = eventually {
        val screen = Phone.picture()
        val w = screen.width
        val h = screen.height
        val paper = screen.mainColour(Rect(0, h / 5, 8, h * 4 / 5)).first
        assertTrue("the app is ${hex(paper)}", near(paper, paper(dark)))
        val behindTheButtons = screen.mainColour(Rect(0, h - 40, w, h)).first
        assertEquals("behind the buttons of Android it is ${hex(behindTheButtons)}", dark, Color.luminance(behindTheButtons) < 0.5f)
        var clock = 0
        for (y in 0 until statusBar) for (x in 0 until w / 2) {
            if (abs(Color.luminance(screen.getPixel(x, y)) - Color.luminance(paper)) > 0.4f) clock++
        }
        assertTrue("the clock cannot be read, only $clock pixels stand out", clock > 60)
    }

    private fun isDark(where: Rect) = Color.luminance(Phone.picture().mainColour(where).first) < 0.5f

    /** Every colour that filled the screen while the app was starting. */
    private fun coloursOfAStart(name: String): List<Int> {
        Phone.sh("am force-stop ${Sss.ID}")
        SystemClock.sleep(1500)
        Phone.sh("am start -n ${Sss.ID}/.ui.MainActivity >/dev/null 2>&1 &")
        val seen = ArrayList<Int>()
        val end = SystemClock.uptimeMillis() + 5000
        while (SystemClock.uptimeMillis() < end) {
            val screen = Phone.pictureRightNow() ?: continue
            val (colour, share) = screen.mainColour()
            if (share < 0.8f || seen.any { near(it, colour) }) continue
            seen += colour
            Phone.keep("$name-${seen.size}", screen)
        }
        return seen
    }

    private companion object {
        fun paper(dark: Boolean) = if (dark) 0xFF14171C.toInt() else 0xFFF7F9FB.toInt()

        fun near(a: Int, b: Int) =
            abs(Color.red(a) - Color.red(b)) <= 3 && abs(Color.green(a) - Color.green(b)) <= 3 && abs(Color.blue(a) - Color.blue(b)) <= 3

        fun hex(colour: Int) = "#%06X".format(colour and 0xFFFFFF)

        val statusBar = Resources.getSystem().run { getDimensionPixelSize(getIdentifier("status_bar_height", "dimen", "android")) }
    }
}
