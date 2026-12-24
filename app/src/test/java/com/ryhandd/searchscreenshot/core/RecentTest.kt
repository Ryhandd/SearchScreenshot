package com.ryhandd.searchscreenshot.core

import org.junit.Assert.assertEquals
import org.junit.Test

class RecentTest {

    private fun after(vararg typed: String) = typed.fold(emptyList(), Recent::add)

    @Test fun newestComesFirst() = assertEquals(listOf("resi", "sepatu"), after("sepatu", "resi"))

    @Test fun sameSearchIsNotListedTwice() {
        assertEquals(listOf("sepatu", "resi"), after("sepatu", "resi", "sepatu"))
        assertEquals("the last spelling counts", listOf("Sepatu", "resi"), after("sepatu", "resi", "Sepatu"))
        assertEquals("spaces make no difference", listOf("kode otp"), after("kode otp", "  kode   otp "))
    }

    @Test fun lettersAloneAreNotWorthIt() = assertEquals(listOf("ok"), after("", " ", "a", "ok", "b "))

    @Test fun onlyTheLatestAreKept() {
        val all = after(*Array(Recent.MANY + 5) { "kata $it" })
        assertEquals(Recent.MANY, all.size)
        assertEquals("kata ${Recent.MANY + 4}", all.first())
        assertEquals("kata 5", all.last())
    }
}
