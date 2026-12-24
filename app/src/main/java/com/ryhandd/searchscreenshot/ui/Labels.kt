package com.ryhandd.searchscreenshot.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.ryhandd.searchscreenshot.R
import com.ryhandd.searchscreenshot.core.DateRange
import com.ryhandd.searchscreenshot.core.Kind
import com.ryhandd.searchscreenshot.core.Numbers
import com.ryhandd.searchscreenshot.core.Period
import com.ryhandd.searchscreenshot.core.QrContent
import com.ryhandd.searchscreenshot.data.Folder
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

/** "340 KB", "8,4 MB" or "1,2 GB", counted the way the settings of the phone do it. */
fun fileSize(bytes: Long): String {
    fun short(amount: Double) = NumberFormat.getNumberInstance(Indonesian).apply { maximumFractionDigits = 1 }.format(amount)
    return when {
        bytes <= 999_000 -> "${(bytes + 999) / 1000} KB"
        bytes < 999_950_000 -> short(bytes / 1e6) + " MB"
        else -> short(bytes / 1e9) + " GB"
    }
}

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

val Tab.label: Int
    @StringRes get() = when (this) {
        Tab.ALL -> R.string.kind_all
        Tab.STAR -> R.string.kind_star
        else -> kind!!.label
    }

val Numbers.What.label: Int
    @StringRes get() = when (this) {
        Numbers.What.PARCEL -> R.string.number_parcel
        Numbers.What.ACCOUNT -> R.string.number_account
        Numbers.What.VIRTUAL_ACCOUNT -> R.string.number_virtual_account
        Numbers.What.AMOUNT -> R.string.number_amount
    }

/** Some of these name the network, so [QrContent.name] has to go with them. */
val QrContent.label: Int
    @StringRes get() = when (what) {
        QrContent.What.LINK -> R.string.code_link
        QrContent.What.WIFI -> R.string.code_wifi
        QrContent.What.PAYMENT -> R.string.code_payment
        QrContent.What.TEXT -> R.string.code_text
    }

val Folder.label: Int
    @StringRes get() = when (this) {
        Folder.WHATSAPP -> R.string.folder_whatsapp
        Folder.DOWNLOAD -> R.string.folder_download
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
