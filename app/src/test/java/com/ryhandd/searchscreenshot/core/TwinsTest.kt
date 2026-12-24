package com.ryhandd.searchscreenshot.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TwinsTest {

    private fun screen(clock: String, vararg lines: String) = PageBuilder().at(60, 20, clock).at(900, 20, "82%").apply {
        lines.forEachIndexed { i, text -> at(60, 300 + i * 100, text) }
    }.build()

    private fun picture(brightness: Int = 200) = ByteArray(Twins.WIDTH * Twins.HEIGHT) { brightness.toByte() }

    @Test fun onlyTheClockIsDifferent() {
        val key = Twins.key(screen("14.02", "Transfer berhasil", "Rp350.000"), 1000)
        assertEquals(key, Twins.key(screen("14.03", "Transfer berhasil", "Rp350.000"), 1200))
        assertNotEquals(key, Twins.key(screen("14.02", "Transfer berhasil", "Rp351.000"), 1000))
        assertNotEquals("another phone", key, Twins.key(screen("14.02", "Transfer berhasil", "Rp350.000").copy(width = 720), 1000))
    }

    @Test fun theOrderOfTheLinesDoesNotMatter() {
        val page = screen("14.02", "Transfer berhasil", "Rp350.000", "Selesai")
        for (lines in listOf(page.lines.reversed(), page.lines.sortedBy { it.text })) {
            assertEquals(Twins.key(page, 1000), Twins.key(page.copy(lines = lines), 1000))
        }
    }

    @Test fun onlyLettersMayBeMisread() {
        fun key(text: String) = Twins.key(screen("14.02", "Transfer berhasil", text), 1000)
        assertEquals(key("Ibu Irma, Obat"), key("lbu lrma, 0bat"))
        for (a in 0..9) for (b in 0..9) if (a != b) assertNotEquals("$a and $b", key("No. 26122014029$a"), key("No. 26122014029$b"))
    }

    @Test fun withoutTextTheFileHasToBeTheSame() {
        assertEquals(Twins.key(screen("14.02", "Oke"), 1000), Twins.key(screen("14.02", "Sip"), 1000))
        assertNotEquals(Twins.key(screen("14.02", "Oke"), 1000), Twins.key(screen("14.02", "Oke"), 1001))
    }

    @Test fun picturesAreComparedSpotBySpot() {
        assertTrue(Twins.same(picture(), picture(210)))
        assertFalse(Twins.same(picture(), picture(230)))
        assertTrue("the clock", Twins.same(picture(), picture().also { it[Twins.WIDTH * 2] = 0 }))
        assertFalse("another sticker", Twins.same(picture(), picture().also { it[Twins.WIDTH * 30 + 7] = 0 }))
        assertFalse(Twins.same(picture(), ByteArray(3)))
    }

    @Test fun groupsOnlyHoldRealTwins() {
        val looks = mapOf("a" to picture(), "b" to picture(90), "c" to picture(205), "d" to null, "e" to picture(95), "f" to picture(20))
        assertEquals(listOf(listOf("a", "c"), listOf("b", "e")), Twins.groups(looks.keys.toList(), looks::get))
        assertEquals(emptyList<List<String>>(), Twins.groups(listOf("a", "b", "f"), looks::get))
    }
}
