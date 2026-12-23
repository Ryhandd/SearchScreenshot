package com.ryhandd.searchscreenshot.e2e

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.regex.Pattern
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The kind and date filters, alone and together. */
@RunWith(AndroidJUnit4::class)
class FilterTest {

    @get:Rule val watch = Watch()

    private val today = LocalDate.now()

    @Before fun start() = Sss.ready()

    @Test fun kinds() {
        for ((kind, label) in listOf("TRANSACTION" to "Transaksi", "RECEIPT" to "Resi", "CHAT" to "Chat", "LINK" to "Link")) {
            val expected = Sample.entries.count { it.kind == kind }
            Sss.tap("kind_$kind")
            Sss.summary("$expected screenshot")
            eventually {
                val shown = Sss.all("thumbnail").map { it.contentDescription.orEmpty() }
                assertEquals(expected, shown.size)
                shown.forEach { assertTrue(it, it.startsWith("Screenshot $label")) }
            }
        }
        Sss.tap("kind_ALL")
        Sss.summary("${Sample.entries.size} screenshot")
    }

    @Test fun datePresets() {
        val presets = listOf(
            Triple("today", "Hari ini", today),
            Triple("week", "7 hari terakhir", today.minusDays(6)),
            Triple("month", "30 hari terakhir", today.minusDays(29)),
            Triple("year", "Tahun ini", today.withDayOfYear(1)),
        )
        for ((tag, label, first) in presets) {
            Sss.tap("period")
            Sss.tap("period_$tag")
            Sss.summary("${Sample.entries.count { it.day >= first }} screenshot")
            assertEquals(label, Sss.words("period"))
        }
        Sss.tap("period")
        Sss.tap("period_all")
        Sss.summary("${Sample.entries.size} screenshot")
    }

    @Test fun freeDateRange() {
        // Stay inside this month, so the days are on the first page of the calendar.
        val from = maxOf(today.minusDays(3), today.withDayOfMonth(1))
        val to = maxOf(today.minusDays(1), today.withDayOfMonth(1))
        Sss.tap("period")
        Sss.tap("period_custom")
        tapDay(from)
        if (to != from) tapDay(to)
        Phone.keep("tanggal-bebas")
        Sss.tapText("Tampilkan")
        Sss.summary("${Sample.entries.count { it.day in from..to }} screenshot")
        val short = DateTimeFormatter.ofPattern("d MMM", Indonesian)
        assertEquals(if (from == to) from.format(short) else "${from.format(short)} - ${to.format(short)}", Sss.words("period"))
    }

    /** The calendar speaks Indonesian even though this phone is set to English. */
    private fun tapDay(day: LocalDate) {
        val spoken = day.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Indonesian))
        eventually {
            (Phone.device.findObject(By.text(Pattern.compile(".*\\b$spoken")))
                ?: throw AssertionError("the calendar does not show $spoken")).click()
        }
        Phone.device.waitForIdle()
    }

    @Test fun textKindAndDateTogether() {
        val shoes = Sample.entries.count { it.shoes }
        Sss.type("sepatu")
        Sss.summary("$shoes screenshot cocok")
        Sss.tap("kind_CHAT")
        Sss.summary("2 screenshot cocok")
        Sss.tap("period")
        Sss.tap("period_today")
        eventually { assertTrue(Sss.words("empty"), "tidak ada di jenis atau tanggal yang dipilih" in Sss.words("empty")) }
        Phone.keep("filter-kosong")
        Sss.tap("clear_filters")
        Sss.summary("$shoes screenshot cocok")
    }
}
