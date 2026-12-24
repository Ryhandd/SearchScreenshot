package com.ryhandd.searchscreenshot.e2e

import android.graphics.Rect
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.UiObject2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** What an open screenshot offers by itself: the numbers that matter, and what is in its QR codes. */
@RunWith(AndroidJUnit4::class)
class CopyTest {

    @get:Rule val watch = Watch()

    @Before fun start() = Sss.ready()

    private fun chip(tag: String, words: String): UiObject2 = eventually {
        Sss.all(tag).find { it.words() == words } ?: throw AssertionError("no \"$words\" in ${Sss.all(tag).map { it.words() }}")
    }

    @Test fun copiesTheNumberThatMatters() {
        Sss.open(Sample.PARCEL)
        val parcel = chip("number", "Nomor resi LX4471920385")
        Phone.keep("nomor-1-resi")
        parcel.click()
        assertEquals("LX4471920385", Phone.clipboard())
        Phone.device.pressBack()

        Sss.open(Sample.BANK)
        // The fee is there too, but nobody wants to copy that.
        val amount = chip("number", "Jumlah Rp350.000")
        assertEquals(1, Sss.all("number").size)
        amount.click()
        assertEquals("the way a form accepts it", "350000", Phone.clipboard())
    }

    @Test fun findsAndOpensWhatIsInACode() {
        Sss.open(Sample.CAFE) // the word is nowhere else on it
        eventually {
            val screen = Phone.picture()
            assertTrue("the code is not marked", screen.yellow(Sss.onScreen(MENU)).share > 0.25f)
            assertTrue("the other one is marked", screen.yellow(Sss.onScreen(WIFI)).share < 0.01f)
        }
        Phone.keep("kode-1-sorotan")
        chip("code", "Link di kode QR https://menu.example.com/arabika")
        Inbox.link = null
        Sss.tap("link")
        eventually { assertEquals("https://menu.example.com/arabika", Inbox.link) }
    }

    @Test fun copiesThePasswordOfANetwork() {
        Sss.open(Sample.CAFE)
        chip("code", "WiFi Kafe Senja kopi-hangat").click()
        assertEquals("kopi-hangat", Phone.clipboard())
        if (Build.VERSION.SDK_INT >= 33) assertTrue("Android shows the password", Inbox.secret)
    }

    companion object {
        /** The codes on `contoh/kafe.png`, measured in its pixels. */
        val WIFI = Rect(323, 716, 758, 1151)
        val MENU = Rect(323, 1588, 758, 2023)
    }
}
