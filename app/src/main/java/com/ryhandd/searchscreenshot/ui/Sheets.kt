@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)

package com.ryhandd.searchscreenshot.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ryhandd.searchscreenshot.R
import com.ryhandd.searchscreenshot.core.DateRange
import com.ryhandd.searchscreenshot.core.Period
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

private val Presets = listOf(
    "period_all" to Period.All,
    "period_today" to Period.Today,
    "period_week" to Period.Week,
    "period_month" to Period.Month,
    "period_year" to Period.Year,
)

/** Choices of the date filter. */
@Composable
fun PeriodSheet(selected: Period, onSelect: (Period) -> Unit, onCustom: () -> Unit, onDismiss: () -> Unit) =
    Sheet(stringResource(R.string.period_title), onDismiss) {
        for ((tag, period) in Presets) Choice(periodText(period), period == selected, tag) { onSelect(period) }
        Choice(
            if (selected is Period.Custom) periodText(selected) else stringResource(R.string.period_custom),
            selected is Period.Custom,
            "period_custom",
            onCustom,
        )
    }

@Composable
private fun Choice(text: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .testTag(tag)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 52.dp)
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = palette.ink)
        if (selected) Icon(Icons.Check, null, tint = palette.ink)
    }
}

/** Every address found on a screenshot. */
@Composable
fun LinksSheet(links: List<String>, onOpen: (String) -> Unit, onDismiss: () -> Unit) =
    Sheet(stringResource(R.string.links_title), onDismiss) {
        for (link in links) {
            Text(
                link.removePrefix("https://"),
                Modifier
                    .fillMaxWidth()
                    .testTag("link_choice")
                    .clickable(role = Role.Button) { onOpen(link) }
                    .heightIn(min = 52.dp)
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = palette.ink,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

@Composable
private fun Sheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = palette.surface,
        contentColor = palette.ink,
    ) {
        // A sheet is a window of its own, so the test names have to be switched on here as well.
        Column(Modifier.semantics { testTagsAsResourceId = true }.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Text(
                title,
                Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
                style = MaterialTheme.typography.titleMedium,
                color = palette.ink,
            )
            content()
        }
    }
}

/** Calendar for a free date range. A single tap is enough for one day. */
@Composable
fun RangeDialog(initial: DateRange?, onSelect: (DateRange) -> Unit, onDismiss: () -> Unit) {
    val today = remember { LocalDate.now() }
    val state = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initial?.from?.utcMillis(),
        initialSelectedEndDateMillis = initial?.to?.utcMillis(),
        initialDisplayedMonthMillis = (initial?.from ?: today).utcMillis(),
        yearRange = 2008..today.year,
        selectableDates = remember(today) {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= today.utcMillis()
                override fun isSelectableYear(year: Int) = year <= today.year
            }
        },
    )
    val colors = DatePickerDefaults.colors(
        containerColor = palette.surface,
        selectedDayContainerColor = palette.marker,
        selectedDayContentColor = palette.onMarker,
        dayInSelectionRangeContainerColor = palette.marker.copy(alpha = 0.35f),
        dayInSelectionRangeContentColor = palette.ink,
        todayDateBorderColor = palette.ink,
        todayContentColor = palette.ink,
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val from = state.selectedStartDateMillis?.toDate()
                    if (from != null) onSelect(DateRange(from, state.selectedEndDateMillis?.toDate() ?: from))
                },
                enabled = state.selectedStartDateMillis != null,
            ) { Text(stringResource(R.string.show), style = MaterialTheme.typography.labelLarge) }
        },
        dismissButton = {
            TextButton(onDismiss) { Text(stringResource(R.string.cancel), style = MaterialTheme.typography.labelLarge) }
        },
        colors = colors,
    ) {
        DateRangePicker(
            state = state,
            modifier = Modifier.weight(1f),
            title = {
                Text(
                    stringResource(R.string.period_custom),
                    Modifier.padding(start = 24.dp, end = 12.dp, top = 20.dp),
                    style = MaterialTheme.typography.titleMedium,
                )
            },
            headline = {
                val from = state.selectedStartDateMillis?.toDate()
                val to = state.selectedEndDateMillis?.toDate()
                Text(
                    if (from == null) stringResource(R.string.range_hint) else rangeText(DateRange(from, to ?: from)),
                    Modifier.padding(start = 24.dp, end = 12.dp, top = 2.dp, bottom = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            showModeToggle = false,
            colors = colors,
        )
    }
}

/** The calendar works with midnight in UTC, whatever the time zone of the phone is. */
private fun LocalDate.utcMillis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

private fun Long.toDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()
