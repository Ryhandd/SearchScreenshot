package com.ryhandd.searchscreenshot.e2e

import android.content.ContentResolver
import android.graphics.Rect
import android.os.Bundle
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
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
        eventually {
            val picture = Sss.all("thumbnail").find { Sample.PICTURE.fullTime in it.contentDescription.orEmpty() }
            if (picture == null) Sss.find("gallery").scroll(Direction.DOWN, 0.5f)
            (picture ?: throw AssertionError("the picture is not in the gallery")).click()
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
        Inbox.shared = null
        Sss.tap("share")
        eventually(30) {
            val target = device.findObject(By.text("Uji Terima"))
            if (target == null) {
                // The list of apps can be longer than the screen.
                device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight / 3, 20)
                throw AssertionError("the receiving app is not offered")
            }
            target.click()
        }
        val shared = eventually(15) { Inbox.shared ?: throw AssertionError("nothing arrived") }
        assertEquals("image/*", shared.type)
        assertTrue("the receiver has no permission of its own to read it", shared.allowed)
        assertArrayEquals(Sample.BANK.bytes(), shared.bytes)
    }

    // ---- trash ----

    private fun inTrash(): Int {
        val query = Bundle().apply {
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION, null)
        }
        return Phone.context.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf("_id"), query, null)!!.use { it.count }
    }

    @Test fun movesToTheTrashAndBack() {
        Sss.open(Sample.TIMETABLE)
        assertEquals(0, inTrash())

        // Saying no changes nothing.
        Sss.tap("delete")
        Phone.confirm(false)
        eventually { assertTrue(Sss.has("picture")) }
        assertEquals(0, inTrash())

        Sss.tap("delete")
        Phone.keep("sampah-konfirmasi-android")
        Phone.confirm(true)
        Sss.summary("0 screenshot cocok")
        eventually { assertTrue(device.hasObject(By.text("Dipindah ke sampah"))) }
        Phone.keep("sampah-urungkan")
        assertEquals("the file has to be in Android's trash, not gone", 1, inTrash())

        Sss.tapText("Urungkan")
        Phone.confirm(true)
        Sss.summary("1 screenshot cocok", 40)
        assertEquals(0, inTrash())
        Sss.tap("clear")
        Sss.summary("${Sample.entries.size} screenshot")
    }

    @Test fun noticesWhatOtherAppsDelete() {
        Sss.open(Sample.TIMETABLE)
        val name = Phone.sh("content query --uri content://media/external/images/media --projection _id:_display_name | grep $TIMETABLE_TIME")
        val id = Regex("_id=(\\d+)").find(name)!!.groupValues[1]
        Phone.sh("content delete --uri content://media/external/images/media/$id")
        device.pressBack()
        Sss.summary("0 screenshot cocok")
    }

    private companion object {
        /** "sepatu lari putih" on `contoh/transfer.png`, measured in its pixels. */
        val NOTE_ON_BANK = Rect(660, 936, 975, 975)
        const val TIMETABLE_TIME = "071500"
    }
}
