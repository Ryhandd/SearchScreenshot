package com.ryhandd.searchscreenshot.e2e

import android.graphics.Color
import android.graphics.Paint
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiObject2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Finds what can go: several screenshots of the same thing, and old ones. */
@RunWith(AndroidJUnit4::class)
class CleanupTest {

    @get:Rule val watch = Watch()

    private val device = Phone.device

    @Before fun start() = Sss.ready()

    private fun open() {
        Sss.tap("settings")
        Sss.reach("open_cleanup").click()
        eventually(60) {
            assertTrue(Sss.has("cleanup"))
            assertFalse("still looking for twins", Sss.has("cleanup_busy"))
        }
    }

    private fun shown(time: String): UiObject2 =
        Sss.all("thumbnail").find { time in it.spoken() } ?: throw AssertionError("nothing from $time is on the screen")

    private fun groups() = Sss.all("cleanup_group").map { it.words() }

    private fun assertButton(start: String, enabled: Boolean) = eventually {
        assertTrue(Sss.words("cleanup_delete"), Sss.words("cleanup_delete").startsWith(start))
        assertEquals(enabled, Sss.find("cleanup_delete").isEnabled)
    }

    /** The same screen an hour later: other numbers in the status bar, and nothing else. */
    private fun later(picture: ByteArray) = picture.changed {
        drawRect(0f, 0f, 1080f, 96f, Paint().apply { color = Color.WHITE })
        drawText("15.07", 60f, 66f, Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 42f })
    }

    /** The same page with another sum on it, which is no twin at all. */
    private fun other(picture: ByteArray) = picture.changed {
        drawRect(300f, 580f, 800f, 700f, Paint().apply { color = Color.WHITE })
        drawText("Rp975.000", 324f, 675f, Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 90f })
    }

    @Test fun findsTwinsAndKeepsOne() {
        val older = Sample.BANK.again(4)
        val oldest = Sample.BANK.again(9, later(Sample.BANK.bytes()))
        Sample.BANK.again(11, other(Sample.BANK.bytes()))
        Sss.waitUntilRead(Sample.entries.size + 3)
        open()
        eventually { assertEquals(listOf("3 gambar sama"), groups()) }
        assertEquals("something else is shown", 3, Sss.all("thumbnail").size)
        assertFalse(shown(Sample.BANK.fullTime).isChecked)
        assertTrue(shown(older).isChecked)
        assertTrue(shown(oldest).isChecked)
        assertTrue("it does not say which one stays", device.hasObject(By.text("Disimpan")))
        assertButton("Hapus 2 (", true)
        Phone.keep("bersih-1-kembar")

        Sss.tap("cleanup_delete")
        Phone.confirm(true)
        eventually { assertTrue(Sss.words("cleanup_nothing"), Sss.words("cleanup_nothing").startsWith("Tidak ada yang kembar")) }
        assertTrue(device.hasObject(By.text("2 gambar dipindah ke sampah")))
        assertButton("Belum ada yang dipilih", false)
        assertEquals(2, Phone.inTrash())
        Phone.keep("bersih-2-kembar-beres")
        Sss.tapText("Urungkan")
        Phone.confirm(true)
        eventually(40) { assertEquals(listOf("3 gambar sama"), groups()) }
        assertEquals(0, Phone.inTrash())

        device.pressBack()
        eventually { assertTrue(Sss.has("settings_screen")) }
        device.pressBack()
        Sss.waitUntilRead(Sample.entries.size + 3)
        // The one with another sum never was among them.
        Sss.type("975.000")
        Sss.summary("1 screenshot cocok")
    }

    @Test fun aFavouriteIsTheOneThatStays() {
        val older = Sample.BANK.again(4)
        Sss.waitUntilRead(Sample.entries.size + 1)
        eventually { shown(older) }.longClick()
        eventually { assertTrue(Sss.has("selected")) }
        Sss.tap("star")
        eventually { assertTrue(shown(older).spoken(), shown(older).spoken().endsWith(", Favorit")) }
        open()
        eventually { assertEquals(listOf("2 gambar sama"), groups()) }
        assertFalse("the favourite would be deleted", shown(older).isChecked)
        assertTrue(shown(Sample.BANK.fullTime).isChecked)

        // Nobody has to agree with that.
        shown(older).click()
        shown(Sample.BANK.fullTime).click()
        eventually {
            assertTrue(shown(older).isChecked)
            assertFalse(shown(Sample.BANK.fullTime).isChecked)
        }
        assertButton("Hapus 1 (${(Sample.BANK.bytes().size + 999) / 1000} KB)", true)
    }

    @Test fun findsOldOnes() {
        val spring = Sample.NOTES.again(250)
        Sample.TIMETABLE.again(120)
        Sss.waitUntilRead(Sample.entries.size + 2)
        open()
        Sss.tap("cleanup_OLD")
        eventually { assertTrue(Sss.find("cleanup_6").isChecked) }
        eventually { assertEquals("2 gambar lebih lama dari itu, di luar favorit.", Sss.words("cleanup_count")) }
        assertButton("Belum ada yang dipilih", false)
        Sss.tap("cleanup_12")
        eventually { assertEquals("1 gambar lebih lama dari itu, di luar favorit.", Sss.words("cleanup_count")) }
        eventually { shown(Sample.TERMS.fullTime) }.click()
        assertButton("Hapus 1 (", true)
        Sss.tap("cleanup_3")
        eventually { assertEquals("3 gambar lebih lama dari itu, di luar favorit.", Sss.words("cleanup_count")) }

        // One can be looked at before it goes, and what was picked stays picked.
        eventually { shown(spring) }.click()
        assertButton("Hapus 2 (", true)
        shown(spring).longClick()
        eventually { assertTrue("the old one is not open", device.hasObject(By.text(spring)) && Sss.has("picture")) }
        device.pressBack()
        assertButton("Hapus 2 (", true)
        eventually { assertTrue(shown(spring).isChecked) }
        Phone.keep("bersih-3-lama")

        Sss.tap("cleanup_all")
        assertButton("Hapus 3 (", true)
        Sss.tap("cleanup_all")
        assertButton("Belum ada yang dipilih", false)
        Sss.tap("cleanup_all")
        assertButton("Hapus 3 (", true)
        Sss.tap("cleanup_delete")
        Phone.confirm(true)
        eventually { assertTrue(Sss.words("cleanup_nothing"), Sss.words("cleanup_nothing").startsWith("Belum ada yang selama itu")) }
        assertEquals(3, Phone.inTrash())
        Sss.tapText("Urungkan")
        Phone.confirm(true)
        eventually(40) { assertEquals("3 gambar lebih lama dari itu, di luar favorit.", Sss.words("cleanup_count")) }
        assertEquals(0, Phone.inTrash())
    }
}
