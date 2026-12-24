package com.ryhandd.searchscreenshot.e2e

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * From the version that people have to this one. CI installs the last release for the first test, puts this version on top of
 * it, and goes on with the second one. That release may be any, so the first test only touches what all of them have.
 */
@RunWith(AndroidJUnit4::class)
class UpdateTest {

    @get:Rule val watch = Watch()

    private val shots = Sample.entries.size

    /** What every version can read. The word of the café is in a QR code, and the picture has no text at all. */
    private val known = Sample.entries - Sample.CAFE - Sample.PICTURE

    private fun assertFound(sample: Sample) {
        Sss.type(sample.unique)
        Sss.summary("1 screenshot cocok")
        eventually { assertTrue("${sample.name} is not the result", sample.shownTime in Sss.words("strip")) }
    }

    @Test fun lastReleaseIsInUse() {
        Sss.ready()
        known.forEach(::assertFound)
        Sss.tap("clear")
        Sss.summary("$shots screenshot")
        Phone.keep("update-1-sebelum")

        Phone.sh("locksettings set-pin ${Phone.PIN}")
        Sss.tap("settings")
        Sss.tap("lock_switch")
        Phone.enterPin("Nyalakan kunci aplikasi")
        eventually { assertTrue("the lock is still off", Sss.find("lock_switch").isChecked) }
        Sss.leave()
    }

    @Test fun thisVersionGoesOnFromThere() {
        // It looks for the QR codes and watches for new screenshots by itself, before anybody opens it.
        eventually(180) { assertTrue("nothing happened after the update", Sss.hasRead(Sample.CAFE.unique)) }
        val word = Sss.newWord()
        Phone.takeScreenshotOf("Kode booking $word")
        eventually(120) { assertTrue("the new screenshot was not read", Sss.hasRead(word.lowercase())) }
        assertFalse("nobody may have opened the app for this", Sss.isOpen())

        // It is still locked, and asks for the PIN.
        Phone.device.pressHome()
        Sss.start()
        Phone.enterPin("Buka SearchScreenshot")

        // Everything that was read before is there, and what is new as well.
        Sss.waitUntilRead(shots + 1)
        Phone.keep("update-2-sesudah")
        (known + Sample.CAFE).forEach(::assertFound)
        Sss.type(word)
        Sss.summary("1 screenshot cocok")
        Sss.tap("clear")

        Sss.tap("settings")
        eventually { assertTrue("the lock is off", Sss.find("lock_switch").isChecked) }
        assertTrue("the lock waits now", Sss.find("lock_delay_0").isChecked)
        assertTrue("the theme is another one", Sss.find("theme_PHONE").isChecked)
        assertEquals("Screenshot yang sudah dibaca ${shots + 1} dari ${shots + 1}", Sss.reach("index").words())
        Phone.keep("update-3-pengaturan")
    }
}
