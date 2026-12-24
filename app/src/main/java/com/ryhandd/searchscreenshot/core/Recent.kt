package com.ryhandd.searchscreenshot.core

/** The latest searches, newest first. */
object Recent {

    const val MANY = 20

    /** Shorter ones are typed again faster than they are found in a list. */
    private const val SHORTEST = 2

    fun add(searches: List<String>, text: String): List<String> {
        val clean = text.trim().replace(Regex("\\s+"), " ")
        if (clean.length < SHORTEST) return searches
        return (listOf(clean) + searches.filterNot { it.equals(clean, ignoreCase = true) }).take(MANY)
    }
}
