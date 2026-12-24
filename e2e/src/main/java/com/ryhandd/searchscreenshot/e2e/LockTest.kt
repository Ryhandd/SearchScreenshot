package com.ryhandd.searchscreenshot.e2e

import android.content.pm.PackageManager
import android.graphics.Color
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import java.util.regex.Pattern
import kotlin.math.abs
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The lock, with the PIN of the phone and with a finger on the emulator's sensor. */
@RunWith(AndroidJUnit4::class)
class LockTest {

    @get:Rule val watch = Watch()

    private val device = Phone.device

    @Before fun start() = Sss.ready()

    private fun setPhonePin() {
        Phone.sh("locksettings set-pin ${Phone.PIN}")
    }

    private fun lockIsOn() = Sss.find("lock_switch").isChecked

    private fun assertNothingElseIsVisible() {
        for (tag in listOf("search", "gallery", "thumbnail", "strips", "summary", "picture", "settings_screen")) {
            assertFalse("\"$tag\" can be seen while the app is locked", Sss.has(tag))
        }
    }

    @Test fun needsAScreenLockOnThePhoneFirst() {
        Sss.tap("settings")
        eventually { assertTrue(Sss.words("lock_switch"), "Pasang kunci layar di HP dulu" in Sss.words("lock_switch")) }
        assertFalse(lockIsOn())
    }

    @Test fun locksWithThePin() {
        setPhonePin()
        Sss.tap("settings")

        // A cancelled prompt leaves the lock off.
        Sss.tap("lock_switch")
        Phone.cancelPrompt(ON)
        eventually { assertFalse(lockIsOn()) }
        Sss.tap("lock_switch")
        Phone.enterPin(ON)
        eventually { assertTrue("the lock is still off", lockIsOn()) }
        Phone.keep("kunci-1-pengaturan")

        // Leaving the app locks it. Coming back asks by itself, and only once.
        Sss.leave()
        Sss.start()
        Phone.waitForPrompt(OPEN)
        Phone.keep("kunci-2-diminta")
        Phone.cancelPrompt(OPEN)
        eventually { assertTrue(Sss.has("locked")) }
        SystemClock.sleep(1500)
        assertFalse("a cancelled prompt came straight back", device.hasObject(By.text(OPEN)))
        assertNothingElseIsVisible()
        Phone.keep("kunci-3-terkunci")

        Sss.tap("unlock")
        Phone.enterPin(OPEN)
        eventually { assertTrue("the app did not open", Sss.has("settings_screen")) }
        device.pressBack()
        Sss.summary("${Sample.entries.size} screenshot")

        // The list of recent apps must not give the content away either.
        assertFalse("recent apps show the content of the locked app", contentInRecentApps("kunci-4-aplikasi-terakhir"))

        // A new process starts locked.
        Sss.loseProcess()
        Sss.start()
        Phone.cancelPrompt(OPEN)
        eventually { assertTrue(Sss.has("locked")) }
        assertNothingElseIsVisible()
        Sss.tap("unlock")
        Phone.enterPin(OPEN)

        // Turning it off needs the PIN as well.
        Sss.summary("${Sample.entries.size} screenshot", 20)
        Sss.tap("settings")
        Sss.tap("lock_switch")
        Phone.cancelPrompt(OFF)
        eventually { assertTrue("the lock went off without the PIN", lockIsOn()) }
        Sss.tap("lock_switch")
        Phone.enterPin(OFF)
        eventually { assertFalse("the lock is still on", lockIsOn()) }
        Sss.leave()
        Sss.start()
        eventually { assertTrue(Sss.has("settings_screen")) }
        assertFalse(Sss.has("locked"))

        // Without the lock the content is there, so looking for it above meant something.
        device.pressBack()
        Sss.summary("${Sample.entries.size} screenshot")
        assertTrue("the check of the recent apps does not work", contentInRecentApps("kunci-6-aplikasi-terakhir-tanpa-kunci"))
    }

    /** Whoever only answers a message in between does not want to show a finger every time. */
    @Test fun staysOpenForAsLongAsWanted() {
        setPhonePin()
        Sss.tap("settings")
        assertFalse("there is nothing to put off yet", Sss.has("lock_delay_0"))
        Sss.tap("lock_switch")
        Phone.enterPin(ON)
        eventually { assertTrue("at first it has to lock right away", Sss.find("lock_delay_0").isChecked) }
        Sss.tap("lock_delay_60")
        eventually { assertTrue(Sss.find("lock_delay_60").isChecked) }
        Phone.keep("kunci-7-jeda")
        Phone.onASmallScreen {
            Sss.reach("lock_delay_900")
            Phone.keep("kunci-7-jeda-layar-kecil")
        }
        Sss.leave()
        Sss.start()
        eventually { assertTrue("it locked long before the minute was over", Sss.has("settings_screen")) }
        // The list of recent apps shows nothing all the same.
        device.pressBack()
        Sss.summary("${Sample.entries.size} screenshot")
        assertFalse("recent apps show the content of the app", contentInRecentApps("kunci-8-aplikasi-terakhir-dengan-jeda"))

        // A minute is long for a test. From here on it is ten seconds. A new process always starts locked.
        Sss.loseProcess()
        Sss.change("lock", "value=\"60\"", "value=\"10\"")
        Sss.start()
        Phone.enterPin(OPEN)
        Sss.summary("${Sample.entries.size} screenshot", 20)
        Sss.leave()
        Sss.start()
        eventually { assertTrue("it locked too early", Sss.has("gallery")) }
        Sss.leave()
        SystemClock.sleep(10_000)
        Sss.start()
        Phone.cancelPrompt(OPEN)
        eventually { assertTrue("it is still open", Sss.has("locked")) }
        assertNothingElseIsVisible()

        // Reading a picture from another app works without a finger, because nothing of this one can be seen there.
        SenderActivity.send(Drawing("Kode pesanan Pelangi").bitmap.png())
        eventually(20) { assertTrue("Pelangi" in Sss.find("picture").spoken()) }
        for (tag in listOf("search", "gallery", "thumbnail", "strips", "summary", "settings_screen", "neighbour")) assertFalse(tag, Sss.has(tag))
    }

    /** Opens the recent apps from the home screen and looks for the blue of the newest screenshot in the gallery. */
    private fun contentInRecentApps(name: String): Boolean {
        SystemClock.sleep(1500) // the pictures in the gallery
        Sss.leave()
        device.pressRecentApps()
        SystemClock.sleep(3000)
        Phone.keep(name)
        val screen = Phone.picture()
        val pixels = IntArray(screen.width * screen.height)
        screen.getPixels(pixels, 0, screen.width, 0, 0, screen.width, screen.height)
        val blue = pixels.count { abs(Color.red(it) - 0x1A) < 14 && abs(Color.green(it) - 0x56) < 14 && abs(Color.blue(it) - 0xC4) < 20 }
        device.pressHome()
        return blue > 1500
    }

    @Test fun locksWithAFingerprint() {
        assumeTrue("no sensor", Phone.context.packageManager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT))
        setPhonePin()
        enrolFinger()
        Sss.start()
        Sss.tap("settings")
        Sss.tap("lock_switch")
        Phone.waitForPrompt(ON)
        touchUntil("the lock is still off") { !device.hasObject(By.text(ON)) && lockIsOn() }

        Sss.leave()
        Sss.start()
        Phone.waitForPrompt(OPEN)
        Phone.keep("kunci-5-sidik-jari")
        // Somebody else's finger does not open it.
        Phone.finger(STRANGER)
        SystemClock.sleep(3000)
        assertFalse("a strange finger opened the app", Sss.has("settings_screen"))
        assertTrue(device.hasObject(By.text(OPEN)))

        touchUntil("the finger did not open the app") { Sss.has("settings_screen") }
        assertFalse(Sss.has("locked"))
    }

    private fun touchUntil(problem: String, done: () -> Boolean) = eventually(30) {
        if (!done()) {
            Phone.finger(MINE)
            SystemClock.sleep(2000)
            assertTrue(problem, done())
        }
    }

    /** Walks through Android's own screens for adding a fingerprint. They differ between versions. */
    private fun enrolFinger() {
        fun enrolled() = Regex("\"count\":([1-9])").containsMatchIn(Phone.sh("dumpsys fingerprint"))
        if (enrolled()) return
        Phone.sh("am start -W -a android.settings.FINGERPRINT_ENROLL")
        val forward = By.text(Pattern.compile("(?i)(more|i agree|agree|next|start|got it|continue|ok)")).enabled(true)
        eventually(150) {
            val pin = device.findObject(By.pkg("com.android.settings").clazz("android.widget.EditText"))
            val button = device.findObject(forward)
            when {
                enrolled() -> return@eventually
                pin != null -> Phone.sh("input text ${Phone.PIN}; input keyevent ENTER")
                button != null -> button.click()
                else -> Phone.finger(MINE)
            }
            SystemClock.sleep(1800)
            assertTrue("Android did not take the fingerprint", enrolled())
        }
        Phone.keep("kunci-0-sidik-jari-terdaftar")
        device.pressHome()
    }

    private companion object {
        const val ON = "Nyalakan kunci aplikasi"
        const val OFF = "Matikan kunci aplikasi"
        const val OPEN = "Buka SearchScreenshot"
        const val MINE = 1
        const val STRANGER = 2
    }
}
