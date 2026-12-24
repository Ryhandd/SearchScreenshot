package com.ryhandd.searchscreenshot.e2e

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

/** Several screenshots at once, and the favourites. */
@RunWith(AndroidJUnit4::class)
class PickTest {

    @get:Rule val watch = Watch()

    private val device = Phone.device
    private val shoes = Sample.entries.count { it.shoes }

    @Before fun start() = Sss.ready()

    private fun hold(sample: Sample) = eventually { Sss.thumbnail(sample) }.longClick()

    private fun tap(sample: Sample) = eventually { Sss.thumbnail(sample) }.click()

    private fun assertPicked(count: Int) = eventually { assertEquals("$count dipilih", Sss.words("selected")) }

    private fun assertNothingPicked() = eventually { assertFalse("something is still picked", Sss.has("selected")) }

    @Test fun sharesSeveralAtOnce() {
        val some = listOf(Sample.BANK, Sample.CHAT, Sample.PARCEL)
        hold(some.first())
        assertPicked(1)
        some.drop(1).forEach(::tap)
        assertPicked(3)
        assertEquals(some, Sss.shown { it.isChecked })
        assertFalse("the search field is still there", Sss.has("search"))
        Phone.keep("pilih-1-galeri")

        val shared = Phone.receive { Sss.tap("share") }
        assertTrue("the receiver may not read all of them", shared.allowed)
        assertEquals(some.size, shared.pictures.size)
        some.forEachIndexed { i, sample -> assertArrayEquals(sample.name, sample.bytes(), shared.pictures[i]) }
        // There may be something else to do with them.
        assertPicked(3)
        Sss.tap("select_close")
        assertNothingPicked()
    }

    @Test fun movesAllResultsToTheTrashAndBack() {
        Sss.type("sepatu")
        Sss.summary("$shoes screenshot cocok")
        eventually { Sss.find("strip") }.longClick()
        assertPicked(1)
        Sss.tap("select_all")
        assertPicked(shoes)
        Phone.keep("pilih-2-hasil")
        Sss.tap("delete")
        Phone.waitForConfirmation()
        Phone.keep("pilih-3-konfirmasi-android")
        Phone.confirm(true)
        Sss.summary("0 screenshot cocok")
        eventually { assertTrue(device.hasObject(By.text("$shoes gambar dipindah ke sampah"))) }
        Phone.keep("pilih-4-urungkan")
        assertEquals(shoes, Phone.inTrash())
        assertNothingPicked()

        Sss.tapText("Urungkan")
        Phone.confirm(true)
        Sss.summary("$shoes screenshot cocok", 60)
        assertEquals(0, Phone.inTrash())
    }

    @Test fun backOnlyEndsThePicking() {
        Sss.type("sepatu")
        Sss.tap("kind_CHAT")
        Sss.summary("2 screenshot cocok")
        eventually { Sss.find("strip") }.longClick()
        assertPicked(1)
        assertFalse("another tab would hide what is picked", Sss.find("kind_ALL").isEnabled)
        assertFalse(Sss.find("period").isEnabled)
        device.pressBack()
        assertNothingPicked()
        Sss.summary("2 screenshot cocok")
        assertEquals("sepatu", Sss.find("search").text)

        // The last one that is given back ends it too.
        Sss.find("strip").longClick()
        assertPicked(1)
        Sss.find("strip").click()
        assertNothingPicked()
        assertTrue(Sss.has("strips"))
    }

    @Test fun starsSeveralAtOnce() {
        val some = listOf(Sample.CHAT, Sample.SHOP)
        hold(some[0])
        assertPicked(1)
        tap(some[1])
        assertPicked(2)
        assertEquals("Favorit", Sss.words("star"))
        Sss.tap("star")
        assertNothingPicked()
        eventually { assertEquals(some, Sss.shown { it.spoken().endsWith(", Favorit") }) }
        Phone.keep("favorit-1-galeri")
        Sss.tap("kind_STAR")
        Sss.summary("2 screenshot")
        eventually { assertEquals(some, Sss.shown()) }
        Phone.keep("favorit-2-tab")

        hold(some[0])
        Sss.tap("select_all")
        assertPicked(2)
        assertEquals("Batal favorit", Sss.words("star"))
        Sss.tap("star")
        eventually { assertTrue(Sss.words("empty"), Sss.words("empty").startsWith("Belum ada favorit")) }
        Phone.keep("favorit-3-kosong")
    }

    @Test fun aStarStaysUntilItIsTakenAway() {
        val one = Sample.TIMETABLE
        Sss.open(one)
        assertFalse(Sss.find("star").isChecked)
        Sss.tap("star")
        eventually { assertTrue("it is no favourite", Sss.find("star").isChecked) }
        Phone.keep("favorit-4-detail")

        // Not even the trash takes it away.
        Sss.tap("delete")
        Phone.confirm(true)
        Sss.summary("0 screenshot cocok")
        Sss.tapText("Urungkan")
        Phone.confirm(true)
        Sss.summary("1 screenshot cocok", 40)
        eventually { assertEquals("a search counts them too", "1", Sss.words("kind_STAR")) }

        Sss.loseProcess()
        Sss.start()
        Sss.tap("clear")
        Sss.summary("${Sample.entries.size} screenshot")
        Sss.tap("kind_STAR")
        Sss.summary("1 screenshot")
        tap(one)
        eventually { assertTrue(Sss.find("star").isChecked) }
        Sss.tap("star")
        eventually { assertFalse(Sss.find("star").isChecked) }
        device.pressBack()
        eventually { assertTrue(Sss.has("empty")) }
    }
}
