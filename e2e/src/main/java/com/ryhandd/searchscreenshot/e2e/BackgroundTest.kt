package com.ryhandd.searchscreenshot.e2e

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.random.Random
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** New screenshots, taken with Android's own screenshot key while the app is closed. */
@RunWith(AndroidJUnit4::class)
class BackgroundTest {

    @get:Rule val watch = Watch()

    @Test fun readsNewScreenshotsWhileTheAppIsClosed() {
        Sss.ready()
        assertTrue("looking into the database does not work", Sss.hasRead(Sample.BANK.unique))
        Sss.loseProcess()
        takeScreenshotAndWait()
    }

    /** The app that is already open shows a new screenshot by itself. */
    @Test fun showsNewScreenshotsWhileTheAppIsOpen() {
        Sss.ready()
        Phone.sh("input keyevent SYSRQ")
        Sss.summary("${Sample.entries.size + 1} screenshot", 30)
    }

    private fun takeScreenshotAndWait() {
        val code = randomCode()
        Phone.sh("am start -W -n ${Phone.context.packageName}/.PageActivity --es text 'Kode booking $code'")
        SystemClock.sleep(1500)
        assertFalse(Sss.hasRead(code.lowercase()))
        assertFalse("nobody may have opened the app for this test", Sss.isOpen())
        Phone.sh("input keyevent SYSRQ")
        eventually(120) { assertTrue("the new screenshot was not read in the background", Sss.hasRead(code.lowercase())) }

        Phone.device.pressHome()
        Sss.start()
        Sss.type(code)
        Sss.summary("1 screenshot cocok")
        // The picture comes a moment after the text.
        eventually(20) {
            val marker = Phone.picture().yellow(Sss.find("strip").visibleBounds)
            assertTrue("the word is not marked in the new screenshot", marker.count > 150)
        }
        Phone.keep("latar-belakang")
    }

    /** CI runs this one by itself, right after it restarted the emulator and without opening the app in between. */
    @Test fun keepsWatchingAfterARestartOfThePhone() {
        assumeTrue("only makes sense right after a restart", Phone.sh("getprop debug.sss.restarted") == "1")
        // The wake-up call after a start reaches the apps one after the other.
        eventually(120) {
            val jobs = Phone.sh("dumpsys jobscheduler ${Sss.ID}")
            assertTrue("nothing is waiting for new screenshots", "${Sss.ID}/.scan.ScanJob" in jobs)
        }
        // Nothing of the app has to be alive. Android may wake it again at any time, because it goes through all photos after a start.
        Phone.sh("am kill ${Sss.ID}; sleep 1; pid=$(pidof ${Sss.ID}) && kill -9 \$pid")
        takeScreenshotAndWait()
    }

    private companion object {
        /** Letters that cannot be mistaken for each other. */
        fun randomCode() = List(7) { "BDEHKMNPRTX"[Random.nextInt(11)] }.joinToString("")
    }
}
