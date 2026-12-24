package com.ryhandd.searchscreenshot.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverTest {

    private fun line(text: String, box: Box) = Line(listOf(Word(text, box)))

    private val name = Box(100, 200, 400, 240)
    private val number = Box(100, 260, 700, 300)
    private val code = Box(300, 900, 780, 1380)
    private val page = Page(1080, 2400, listOf(line("Rahma", name), line("1234567890", number)), listOf(Code("https://example.com", code)))

    @Test fun linesComeBeforeCodes() {
        assertEquals(listOf(name, number, code), Cover.parts(page))
        assertEquals("nobody looked for codes yet", listOf(name, number), Cover.parts(page.copy(codes = null)))
    }

    @Test fun findsWhatIsUnderTheFinger() {
        assertEquals(0, Cover.at(page, 250f, 220f))
        assertEquals(1, Cover.at(page, 650f, 280f))
        assertEquals("a bit beside it", 1, Cover.at(page, 710f, 310f))
        assertEquals("between two lines the closer one", 0, Cover.at(page, 250f, 246f))
        assertEquals("between two lines the closer one", 1, Cover.at(page, 250f, 254f))
        assertEquals(2, Cover.at(page, 540f, 1100f))
        assertNull(Cover.at(page, 540f, 1500f))
        assertNull(Cover.at(page.copy(codes = null), 540f, 1100f))
    }

    @Test fun coversMoreThanTheLetters() {
        val area = Cover.area(name, 1080, 2400)
        assertTrue("$area", area.left < name.left && area.top < name.top && area.right > name.right && area.bottom > name.bottom)
        // Not so much that the line below disappears as well.
        assertTrue("$area", area.bottom < number.top)
        val around = Cover.area(code, 1080, 2400)
        assertTrue("a code is tall, its frame is not: $around", code.left - around.left in 2..13)
        assertEquals("tiny letters too", Box(8, 8, 32, 17), Cover.area(Box(10, 10, 30, 15), 1080, 2400))
    }

    /** The first reading took squares of the code for a line, and the check found that out. */
    @Test fun staysOnTheSameLineAfterACheck() {
        val first = page.copy(lines = listOf(line("ID:", Box(320, 910, 500, 950))) + page.lines, codes = null)
        assertEquals(setOf(0, 1), Cover.again(setOf(1, 2), first, page))
        assertEquals("the code takes its place", setOf(2), Cover.again(setOf(0), first, page))
        assertEquals(emptySet<Int>(), Cover.again(emptySet(), first, page))
        assertEquals("there is nothing any more", emptySet<Int>(), Cover.again(setOf(1), first, Page(1080, 2400, emptyList())))
    }

    @Test fun aLineMayGrowInACheck() {
        val longer = page.copy(lines = listOf(line("Rahma Dewi", Box(96, 196, 620, 244)), page.lines[1]))
        assertEquals(setOf(0), Cover.again(setOf(0), page, longer))
        assertEquals(setOf(1, 2), Cover.again(setOf(1, 2), page, longer))
        assertEquals(setOf(0, 1, 2), Cover.again(setOf(0, 1, 2), longer, page))
    }

    @Test fun staysOnThePicture() {
        assertEquals(Box(0, 0, 100, 50), Cover.area(Box(0, 0, 100, 50), 100, 50))
        val corner = Cover.area(Box(900, 2380, 1080, 2400), 1080, 2400)
        assertEquals(1080 to 2400, corner.right to corner.bottom)
    }
}
