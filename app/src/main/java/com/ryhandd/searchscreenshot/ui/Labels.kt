package com.ryhandd.searchscreenshot.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.ryhandd.searchscreenshot.R
import com.ryhandd.searchscreenshot.core.DateRange
import com.ryhandd.searchscreenshot.core.Kind
import com.ryhandd.searchscreenshot.core.Period
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The app speaks Indonesian, whatever language the phone is set to. */
val Indonesian: Locale = Locale.forLanguageTag("id-ID")

private val DayTime = DateTimeFormatter.ofPattern("d MMM, HH.mm", Indonesian)
private val YearDayTime = DateTimeFormatter.ofPattern("d MMM yyyy, HH.mm", Indonesian)
private val Day = DateTimeFormatter.ofPattern("d MMM", Indonesian)
private val YearDay = DateTimeFormatter.ofPattern("d MMM yyyy", Indonesian)
private val MonthName = DateTimeFormatter.ofPattern("MMMM yyyy", Indonesian)

fun number(n: Int): String = NumberFormat.getIntegerInstance(Indonesian).format(n)

private fun local(millis: Long) = LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault())

/** "20 Des, 14.02", with the year only when it is not this one. */
fun shortTime(millis: Long): String =
    local(millis).let { it.format(if (it.year == LocalDate.now().year) DayTime else YearDayTime) }

fun fullTime(millis: Long): String = local(millis).format(YearDayTime)

fun monthOf(millis: Long): String = local(millis).format(MonthName).replaceFirstChar { it.titlecase(Indonesian) }

fun rangeText(range: DateRange): String {
    val thisYear = LocalDate.now().year
    val pattern = if (range.from.year == thisYear && range.to.year == thisYear) Day else YearDay
    return if (range.from == range.to) range.from.format(pattern) else "${range.from.format(pattern)} - ${range.to.format(pattern)}"
}

val Kind.label: Int
    @StringRes get() = when (this) {
        Kind.TRANSACTION -> R.string.kind_transaction
        Kind.RECEIPT -> R.string.kind_receipt
        Kind.CHAT -> R.string.kind_chat
        Kind.LINK -> R.string.kind_link
    }

val Theme.label: Int
    @StringRes get() = when (this) {
        Theme.PHONE -> R.string.theme_phone
        Theme.LIGHT -> R.string.theme_light
        Theme.DARK -> R.string.theme_dark
    }

@Composable
fun kindsText(kinds: Set<Kind>): String =
    if (kinds.isEmpty()) stringResource(R.string.kind_other) else kinds.map { stringResource(it.label) }.joinToString(", ")

@Composable
fun periodText(period: Period): String = when (period) {
    Period.All -> stringResource(R.string.period_all)
    Period.Today -> stringResource(R.string.period_today)
    Period.Week -> stringResource(R.string.period_week)
    Period.Month -> stringResource(R.string.period_month)
    Period.Year -> stringResource(R.string.period_year)
    is Period.Custom -> rangeText(period.range)
}
