package com.ryhandd.searchscreenshot.e2e

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A picture that another app shares. Its text can be used right away, and nothing of it is kept. */
@RunWith(AndroidJUnit4::class)
class ReceiveTest {

    @get:Rule val watch = Watch()

    private val device = Phone.device
    private val note = Drawing("Rekening BCA 1234567890", "a.n. Toko Pelangi", "https://toko.example.com/nota")

    private fun assertRead() {
        eventually(30) { assertEquals("Ketuk baris teks untuk menyalin sebagian saja.", Sss.words("status")) }
        assertTrue(device.hasObject(By.text("Teks di gambar")))
    }

    private fun onScreen(line: Int) = Sss.onScreen(note.line(line), Drawing.WIDTH, Drawing.HEIGHT)

    @Test fun showsTheTextOfASharedPicture() {
        Sss.ready()
        val picture = note.bitmap.png()
        SenderActivity.send(picture, ask = true)
        Phone.chooseApp(Phone.SHARE_WITH_SSS)
        assertRead()
        Phone.keep("terima-1")
        for (tag in listOf("delete", "star", "gallery")) assertFalse("\"$tag\" makes no sense here", Sss.has(tag))

        val number = Sss.find("number")
        assertEquals("Nomor rekening 1234567890", number.words())
        number.click()
        assertEquals("1234567890", Phone.clipboard())
        onScreen(1).let { device.click(it.centerX(), it.centerY()) }
        eventually { assertTrue(Sss.words("status"), Sss.words("status").startsWith("1 baris dipilih")) }
        Sss.tap("copy")
        assertEquals("a.n. Toko Pelangi", Phone.clipboard())
        Inbox.link = null
        Sss.tap("link")
        eventually { assertEquals("https://toko.example.com/nota", Inbox.link) }

        // It can go on to yet another app, just as it came.
        assertArrayEquals(picture, Phone.receive { Sss.tap("share") }.pictures.single())

        Sss.tap("cover")
        onScreen(0).let { device.click(it.centerX(), it.centerY()) }
        eventually { assertEquals("1 bagian ditutup di salinan yang dibagikan.", Sss.words("cover_status")) }
        eventually {
            val shown = Phone.picture().brightest(onScreen(0).apply { inset(6, 6) })
            assertTrue("the account number can still be read on the screen: $shown", shown < 12)
        }
        Phone.keep("terima-2-sensor")
        val copy = Phone.receive { Sss.tap("cover_share") }.pictures.single().bitmap()
        assertEquals("the account number can still be read", 0, copy.brightest(note.line(0)))
        val around = note.line(0).apply { inset(-30, -30) }
        assertEquals("other parts were changed as well", 0, copy.difference(note.bitmap, listOf(around)).first)

        // Back to where the picture came from: first out of the covering, then out of the app.
        device.pressBack()
        eventually { assertFalse(Sss.has("cover_status")) }
        device.pressBack()
        eventually { assertTrue(device.hasObject(By.text(SenderActivity.PAGE))) }
        assertFalse("the text was kept", Sss.hasRead("pelangi"))
        Sss.start()
        Sss.summary("${Sample.entries.size} screenshot")
    }

    /** Whoever only wants this does not have to show the app all photos. */
    @Test fun needsNoPermission() {
        Sss.forgetEverything()
        SenderActivity.send(note.bitmap.png())
        assertRead()
        assertFalse(Sss.has("welcome"))
        assertTrue("Pelangi" in Sss.find("picture").spoken())
        assertFalse(Sss.hasRead("pelangi"))
    }

    @Test fun readsACodeWithoutAnyText() {
        // Cut out of the picture of the café, with a bit of white around it.
        val code = Bitmap.createBitmap(Sample.CAFE.bytes().bitmap(), 293, 686, 495, 495)
        SenderActivity.send(code.png())
        eventually(30) { assertEquals("Hanya ada kode QR di gambar ini.", Sss.words("status")) }
        assertEquals("WiFi Kafe Senja kopi-hangat", Sss.words("code"))
        assertFalse("there is no text to copy", Sss.find("copy").isEnabled)
        assertTrue(Sss.find("cover").isEnabled)
    }

    @Test fun saysWhenAPictureIsBroken() {
        SenderActivity.send("bukan gambar".toByteArray())
        eventually(20) { assertTrue(device.hasObject(By.text("Gambar ini tidak bisa dibuka."))) }
        assertEquals("Coba bagikan lagi dari aplikasi asalnya.", Sss.words("status"))
        for (tag in listOf("copy", "link", "cover", "share")) assertFalse(tag, Sss.find(tag).isEnabled)
        Phone.keep("terima-3-rusak")
    }
}
