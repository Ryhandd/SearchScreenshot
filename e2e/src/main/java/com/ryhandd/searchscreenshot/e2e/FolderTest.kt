package com.ryhandd.searchscreenshot.e2e

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Pictures from WhatsApp and from the download folder, which are only read when somebody asks for it. */
@RunWith(AndroidJUnit4::class)
class FolderTest {

    @get:Rule val watch = Watch()

    private val shots = Sample.entries.size

    @Before fun start() = Sss.ready()

    private fun switch(folder: String, on: Boolean) {
        Sss.reach("folder_$folder").click()
        eventually { assertEquals(on, Sss.find("folder_$folder").isChecked) }
    }

    private fun assertFound(word: String, summary: String) {
        Sss.type(word)
        Sss.summary(summary)
        Sss.tap("clear")
    }

    @Test fun readsTheFoldersThatAreTurnedOn() {
        Phone.place("$WHATSAPP/IMG-20261220-WA0007.jpg", Drawing("Undangan makan malam", "Restoran Pelangi").bitmap.jpeg())
        Phone.place("Download/brosur.png", Drawing("Brosur perumahan", "Cluster Cemara").bitmap.png())
        // The app hears of them, but they are none of its business.
        SystemClock.sleep(3000)
        Sss.summary("$shots screenshot")
        assertFound("pelangi", "0 screenshot cocok")

        Sss.tap("settings")
        switch("WHATSAPP", true)
        eventually(30) { assertEquals("Gambar yang sudah dibaca ${shots + 1} dari ${shots + 1}", Sss.words("index")) }
        Phone.keep("folder-1-pengaturan")
        Phone.device.pressBack()
        Sss.summary("${shots + 1} gambar")
        assertFound("pelangi", "1 gambar cocok")
        assertFound("cemara", "0 gambar cocok")
        Phone.keep("folder-2-galeri")

        Sss.tap("settings")
        switch("DOWNLOAD", true)
        Phone.device.pressBack()
        Sss.summary("${shots + 2} gambar", 30)
        assertFound("cemara", "1 gambar cocok")

        // From now on new ones are read by themselves, also after Android ended the app.
        Sss.loseProcess()
        Sss.start()
        Sss.summary("${shots + 2} gambar", 30)
        Phone.place("Download/jadwal kapal.png", Drawing("Jadwal kapal cepat", "Pelabuhan Mutiara").bitmap.png())
        Sss.summary("${shots + 3} gambar", 30)
        assertFound("mutiara", "1 gambar cocok")

        // Turned off, nothing of them is left. The pictures themselves are.
        Sss.tap("settings")
        switch("WHATSAPP", false)
        switch("DOWNLOAD", false)
        eventually(20) { assertEquals("Screenshot yang sudah dibaca $shots dari $shots", Sss.words("index")) }
        Phone.device.pressBack()
        Sss.summary("$shots screenshot")
        for (word in listOf("pelangi", "cemara", "mutiara")) assertFound(word, "0 screenshot cocok")
        assertTrue("a picture is gone", Phone.sh("ls /data/media/0/Download").lines().containsAll(listOf("brosur.png", "jadwal kapal.png")))
    }

    private companion object {
        /** Where WhatsApp keeps what it received since Android 11. */
        const val WHATSAPP = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images"
    }
}
