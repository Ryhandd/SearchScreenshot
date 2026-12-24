package com.ryhandd.searchscreenshot.e2e

import android.graphics.Rect
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** What can be done with an open screenshot: copy, open a link, share, move to the trash. */
@RunWith(AndroidJUnit4::class)
class DetailTest {

    @get:Rule val watch = Watch()

    private val device = Phone.device

    @Before fun start() = Sss.ready()

    // ---- copy ----

    @Test fun copiesTheWholeText() {
        Sss.open(Sample.BANK)
        Sss.tap("copy")
        val text = Phone.clipboard()
        for (row in listOf("Transfer berhasil", "Rp350.000", "Penerima TOKO LANGKAH", "Catatan sepatu lari putih", "No. referensi 261220140298")) {
            assertTrue("\"$row\" is missing in:\n$text", row in text.lines())
        }
    }

    @Test fun copiesOnlyThePickedLine() {
        Sss.open(Sample.BANK)
        val note = Sss.onScreen(NOTE_ON_BANK)
        device.click(note.centerX(), note.centerY())
        eventually { assertTrue(Sss.words("status"), Sss.words("status").startsWith("1 baris dipilih")) }
        Phone.keep("detail-baris-dipilih")
        Sss.tap("copy")
        assertEquals("sepatu lari putih", Phone.clipboard())
    }

    // ---- links ----

    @Test fun opensTheOnlyLinkRightAway() {
        Sss.open(Sample.SHOP)
        Inbox.link = null
        Sss.tap("link")
        eventually { assertEquals("https://toko.example.com/sepatu-lari", Inbox.link) }
    }

    @Test fun letsMeChooseBetweenLinks() {
        Sss.open(Sample.SEMINAR)
        Inbox.link = null
        Sss.tap("link")
        val links = eventually { Sss.all("link_choice").map { it.words() }.also { assertEquals(3, it.size) } }
        assertEquals(listOf("daftar.example.com/seminar-ui", "materi.example.org/ui-dasar", "grup.example.net/gabung"), links)
        Phone.keep("detail-pilih-link")
        Sss.all("link_choice")[1].click()
        eventually { assertEquals("https://materi.example.org/ui-dasar", Inbox.link) }
    }

    @Test fun offersNothingUselessForAPictureWithoutText() {
        var swipes = 0
        eventually(30) {
            // What only peeks out at the bottom lies under the buttons of Android, so most of it has to be visible.
            val picture = Sss.all("thumbnail").find { Sample.PICTURE.fullTime in it.spoken() && it.visibleBounds.run { height() > width() } }
            if (picture == null) {
                val shown = Sss.shown()
                Sss.scroll("gallery", down = swipes++ / 4 % 2 == 0)
                throw AssertionError("the picture is not among $shown")
            }
            picture.click()
        }
        eventually(15) { assertEquals("Tidak ada teks di gambar ini.", Sss.words("status")) }
        assertFalse(Sss.find("copy").isEnabled)
        assertFalse(Sss.find("link").isEnabled)
        assertTrue(Sss.find("share").isEnabled)
        assertTrue(Sss.find("delete").isEnabled)
    }

    // ---- share ----

    @Test fun sharesTheImageItself() {
        Sss.open(Sample.BANK)
        val shared = Phone.receive { Sss.tap("share") }
        assertEquals("image/*", shared.type)
        assertTrue("the receiver has no permission of its own to read it", shared.allowed)
        assertArrayEquals(Sample.BANK.bytes(), shared.pictures.single())
    }

    // ---- trash ----

    @Test fun movesToTheTrashAndBack() {
        Sss.open(Sample.TIMETABLE)
        assertEquals(0, Phone.inTrash())

        // Saying no changes nothing.
        Sss.tap("delete")
        Phone.confirm(false)
        eventually { assertTrue(Sss.has("picture")) }
        assertEquals(0, Phone.inTrash())

        Sss.tap("delete")
        Phone.waitForConfirmation()
        Phone.keep("sampah-konfirmasi-android")
        Phone.confirm(true)
        Sss.summary("0 screenshot cocok")
        eventually { assertTrue(device.hasObject(By.text("Dipindah ke sampah"))) }
        Phone.keep("sampah-urungkan")
        assertEquals("the file has to be in Android's trash, not gone", 1, Phone.inTrash())

        Sss.tapText("Urungkan")
        Phone.confirm(true)
        Sss.summary("1 screenshot cocok", 40)
        assertEquals(0, Phone.inTrash())
        Sss.tap("clear")
        Sss.summary("${Sample.entries.size} screenshot")
    }

    @Test fun noticesWhatOtherAppsDelete() {
        Sss.open(Sample.TIMETABLE)
        Sample.TIMETABLE.delete()
        device.pressBack()
        Sss.summary("0 screenshot cocok")
    }

    private companion object {
        /** "sepatu lari putih" on `contoh/transfer.png`, measured in its pixels. */
        val NOTE_ON_BANK = Rect(659, 932, 975, 975)
    }
}
