package com.ryhandd.searchscreenshot.e2e

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import java.util.regex.Pattern
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** From a fresh install to the first search, and what happens when only part of the photos may be read. */
@RunWith(AndroidJUnit4::class)
class FirstStartTest {

    @get:Rule val watch = Watch()

    @Test fun asksForAccessAndReadsEverythingByItself() {
        Sample.install()
        Sss.forgetEverything()
        Sss.start()
        eventually { assertTrue(Sss.words("welcome"), "Izinkan akses foto" in Sss.words("welcome")) }
        assertFalse(Sss.has("search"))
        Phone.keep("mulai-1-selamat-datang")

        Sss.tap("allow")
        Phone.permission(allow = false)
        eventually { assertTrue(Sss.words("welcome"), "Tanpa akses foto, tidak ada screenshot" in Sss.words("welcome")) }

        Sss.tap("allow")
        Phone.permission(allow = true)
        Sss.summary("${Sample.entries.size} screenshot", 60)
        Phone.keep("mulai-2-membaca")
        Sss.waitUntilRead()

        Sss.type("sepatu")
        Sss.summary("${Sample.entries.count { it.shoes }} screenshot cocok")
    }

    @Test fun worksWithSomeOfThePhotos() {
        assumeTrue("Android 14 brought this choice", Build.VERSION.SDK_INT >= 34)
        Sample.install()
        Sss.forgetEverything()
        Phone.sh("pm grant ${Sss.ID} android.permission.READ_MEDIA_VISUAL_USER_SELECTED")
        Sss.start()
        val notice = By.text("Hanya sebagian foto yang boleh dibaca.")
        eventually { assertTrue("no notice about partial access", Phone.device.hasObject(notice)) }
        Phone.keep("sebagian-1-belum-ada")

        // Two photos chosen in Android's own picker.
        Sss.tapText("Ubah")
        eventually(20) {
            (Phone.device.findObject(By.res(Pattern.compile(".*:id/permission_allow_selected_button")))
                ?: throw AssertionError("no choice for some photos")).click()
        }
        val photo = By.desc(Pattern.compile("(Photo|Foto) .*"))
        eventually(30) { assertTrue("the picker shows no photos", Phone.device.findObjects(photo).size >= 2) }
        Phone.device.findObjects(photo).take(2).forEach { it.click() }
        Phone.keep("sebagian-2-pemilih-android")
        eventually(15) {
            (Phone.device.findObject(By.text(Pattern.compile("(?i)(add|allow|done|tambahkan|izinkan|selesai).*")))
                ?: throw AssertionError("the picker has no button to finish")).click()
        }
        Sss.summary("2 screenshot", 30)
        assertTrue(Phone.device.hasObject(notice))

        // And all of them after all.
        Sss.tapText("Ubah")
        Phone.permission(allow = true)
        Sss.waitUntilRead()
        assertFalse(Phone.device.hasObject(notice))
    }

    @Test fun settingsTellTheTruth() {
        Sss.ready()
        Sss.tap("settings")
        val n = Sample.entries.size
        eventually {
            assertEquals("Screenshot yang sudah dibaca $n dari $n", Sss.words("index"))
            assertEquals("Akses foto Semua foto. Yang dibaca hanya screenshot.", Sss.words("access"))
            assertTrue("tidak punya izin internet" in Sss.words("offline"))
        }
        val about = Phone.sh("dumpsys package ${Sss.ID}").lines().map { it.trim() }
        val version = about.first { it.startsWith("versionName=") }.substringAfter("=")
        assertTrue(Sss.words("source"), Sss.words("source").startsWith("Versi $version"))
        val permissions = about.filter { it.startsWith("android.permission.") }
        assertTrue("the permissions are not listed", permissions.any { Phone.photoPermission in it })
        assertFalse("$permissions", permissions.any { "INTERNET" in it || "ACCESS_NETWORK_STATE" in it })

        Inbox.link = null
        Sss.tap("source")
        eventually { assertEquals("https://github.com/Ryhandd/SearchScreenshot", Inbox.link) }
    }
}
