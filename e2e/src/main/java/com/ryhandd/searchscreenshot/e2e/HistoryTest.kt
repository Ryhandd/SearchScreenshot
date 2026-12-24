package com.ryhandd.searchscreenshot.e2e

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Earlier searches, which are offered as soon as somebody taps the empty search field. */
@RunWith(AndroidJUnit4::class)
class HistoryTest {

    @get:Rule val watch = Watch()

    @Before fun start() = Sss.ready()

    private fun assertOffered(vararg searches: String) {
        Sss.tap("search")
        eventually { assertEquals(searches.toList(), Sss.all("history_entry").map { it.words() }) }
    }

    @Test fun offersEarlierSearchesAgain() {
        // Nobody searched for anything yet, so the screenshots stay where they are.
        Sss.tap("search")
        SystemClock.sleep(1000)
        assertFalse(Sss.has("history"))
        assertTrue(Sss.has("gallery"))

        // The search key of the keyboard, and opening what was found, both mean that a search was a good one.
        Phone.sh("input text kembalian")
        Sss.summary("1 screenshot cocok")
        Phone.sh("input keyevent ENTER")
        SystemClock.sleep(500)
        Sss.open(Sample.NOTES)
        Phone.device.pressBack()
        // This one led nowhere.
        Sss.type("zebra")
        eventually { assertTrue(Sss.has("empty")) }
        Sss.tap("clear")
        assertOffered("futsal", "kembalian")
        Phone.keep("riwayat")

        // Whoever does not want any of them gets the list back.
        Phone.device.pressBack()
        eventually { assertFalse(Sss.has("history")) }
        Sss.summary("${Sample.entries.size} screenshot")

        // A tap searches for it again, and then it is the latest one.
        assertOffered("futsal", "kembalian")
        Sss.all("history_entry")[1].click()
        Sss.summary("1 screenshot cocok")
        assertEquals("kembalian", Sss.find("search").text)
        Sss.tap("clear")
        assertOffered("kembalian", "futsal")
    }

    @Test fun forgetsWhatItIsToldTo() {
        for (sample in listOf(Sample.NOTES, Sample.STORE, Sample.SEMINAR)) {
            Sss.open(sample)
            Phone.device.pressBack()
        }
        Sss.loseProcess()
        Sss.start()
        Sss.tap("clear")
        assertOffered("sertifikat", "kembalian", "futsal")

        Sss.all("history_remove")[1].click()
        eventually { assertEquals(listOf("sertifikat", "futsal"), Sss.all("history_entry").map { it.words() }) }
        Sss.tap("history_clear")
        eventually { assertFalse(Sss.has("history")) }
        Sss.summary("${Sample.entries.size} screenshot")
        // Not only out of sight.
        eventually { assertFalse(Sss.settings("history"), "searches" in Sss.settings("history")) }
    }
}
