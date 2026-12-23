package com.ryhandd.searchscreenshot.e2e

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.Direction
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Walks through every screen and keeps pictures of them, for the README and for a look at the design. */
@RunWith(AndroidJUnit4::class)
class LooksTest {

    @get:Rule val watch = Watch()

    @Test fun light() {
        Sss.ready()
        walk("terang")
    }

    @Test fun dark() {
        Sss.ready()
        Phone.sh("cmd uimode night yes")
        walk("gelap")
    }

    @Test fun largeText() {
        Sss.ready()
        Phone.sh("settings put system font_scale 1.5")
        walk("huruf-besar")
    }

    /** 720 by 1612 pixels, like many affordable phones. */
    @Test fun smallScreen() {
        Sss.ready()
        try {
            Phone.sh("wm size 720x1612; wm density 320")
            SystemClock.sleep(3000)
            walk("layar-kecil")
        } finally {
            Phone.sh("wm size reset; wm density reset")
            SystemClock.sleep(2000)
        }
    }

    /** Turning the phone keeps the search, and the wide screen is put to use. */
    @Test fun landscape() {
        Sss.ready()
        Sss.type("sepatu")
        Sss.summary(SHOES)
        Phone.sh("settings put system user_rotation 1")
        SystemClock.sleep(2500)
        Sss.summary(SHOES)
        Phone.keep("lanskap-1-hasil")
        assertTrue("two columns fit here", Sss.all("strip").map { it.visibleBounds.left }.distinct().size >= 2)
        Sss.tap("strip")
        eventually(15) { assertTrue(Sss.words("status").startsWith("1 cocok")) }
        SystemClock.sleep(800)
        Phone.keep("lanskap-2-detail")
    }

    private fun walk(name: String) {
        cleanStatusBar()
        SystemClock.sleep(1500)
        Sss.summary("${Sample.entries.size} screenshot")
        SystemClock.sleep(1500) // thumbnails
        Phone.keep("$name-1-galeri")
        Sss.find("gallery").fling(Direction.DOWN)
        SystemClock.sleep(1500)
        Phone.keep("$name-1-galeri-akhir")
        Sss.find("gallery").fling(Direction.UP)

        Sss.type("sepatu")
        Sss.summary(SHOES)
        SystemClock.sleep(1500)
        Phone.keep("$name-2-hasil")

        Sss.tap("strip")
        eventually(15) { assertTrue(Sss.words("status").startsWith("1 cocok")) }
        SystemClock.sleep(1000)
        Phone.keep("$name-3-detail")
        Phone.device.pressBack()

        Sss.tap("period")
        eventually { assertTrue(Sss.has("period_custom")) }
        SystemClock.sleep(600)
        Phone.keep("$name-4-tanggal")
        Sss.tap("period_custom")
        SystemClock.sleep(1000)
        Phone.keep("$name-5-kalender")
        Sss.tapText("Batal")

        Sss.type("zebra")
        eventually { assertTrue(Sss.has("empty")) }
        Phone.keep("$name-6-tidak-ketemu")
        Sss.tap("clear")

        Sss.tap("settings")
        eventually { assertTrue(Sss.has("offline")) }
        SystemClock.sleep(500)
        Phone.keep("$name-7-pengaturan")
        Phone.sh("am broadcast -a com.android.systemui.demo -e command exit")
    }

    /** Android's demo mode: a full battery, two o'clock and no notifications. */
    private fun cleanStatusBar() {
        val demo = "am broadcast -a com.android.systemui.demo -e command"
        Phone.sh(
            """
            settings put global sysui_demo_allowed 1
            $demo enter
            $demo clock -e hhmm 1402
            $demo battery -e level 100 -e plugged false
            $demo network -e wifi hide -e mobile hide -e airplane show
            $demo notifications -e visible false
            """.trimIndent(),
        )
    }

    private companion object {
        val SHOES = "${Sample.entries.count { it.shoes }} screenshot cocok"
    }
}
