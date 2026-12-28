package app.pantrytracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

private const val DAY_MILLIS = 86_400_000L

/** Scroll wheels for the date, with a button that switches to a calendar and back. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayPickerDialog(
    initial: Long, onDismiss: () -> Unit, onClear: (() -> Unit)? = null, startWithCalendar: Boolean = false, onPick: (Long) -> Unit,
) {
    var day by rememberSaveable { mutableLongStateOf(initial) }
    var calendar by rememberSaveable { mutableStateOf(startWithCalendar) }
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onPick(day) }) { Text("OK") } },
        dismissButton = {
            Row {
                if (onClear != null) TextButton(onClick = onClear) { Text("No date") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 16.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val format = remember { DateTimeFormatter.ofPattern("EEE d MMM yyyy") }
                Text(
                    LocalDate.ofEpochDay(day).format(format), Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineSmall,
                )
                IconButton(onClick = { calendar = !calendar }) {
                    if (calendar) Icon(Icons.AutoMirrored.Filled.List, contentDescription = "Use scroll wheels")
                    else Icon(Icons.Filled.DateRange, contentDescription = "Use calendar")
                }
            }
            if (calendar) {
                // Material's calendar works in UTC midnights, which map directly to epoch days.
                val state = rememberDatePickerState(initialSelectedDateMillis = day * DAY_MILLIS)
                LaunchedEffect(state.selectedDateMillis) {
                    state.selectedDateMillis?.let { day = Math.floorDiv(it, DAY_MILLIS) }
                }
                DatePicker(state, title = null, headline = null, showModeToggle = false)
            } else {
                DateWheels(day) { day = it }
            }
        }
    }
}

/** The date for three wheel positions. Days past the end of a month mean its last day. */
fun wheelDate(year: Int, month: Int, day: Int): LocalDate =
    LocalDate.of(year, month, minOf(day, YearMonth.of(year, month).lengthOfMonth()))

private val rowHeight = 44.dp

@Composable
fun DateWheels(initial: Long, onChange: (Long) -> Unit) {
    val start = remember { LocalDate.ofEpochDay(initial) }
    val years = remember {
        val now = LocalDate.now().year
        (minOf(now - 10, start.year)..maxOf(now + 20, start.year)).toList()
    }
    val dayState = rememberLazyListState(start.dayOfMonth - 1)
    val monthState = rememberLazyListState(start.monthValue - 1)
    val yearState = rememberLazyListState(start.year - years.first())
    val halfRow = with(LocalDensity.current) { rowHeight.toPx() } / 2
    fun LazyListState.centred() = firstVisibleItemIndex + if (firstVisibleItemScrollOffset > halfRow) 1 else 0
    fun date() = wheelDate(
        years[yearState.centred().coerceIn(years.indices)],
        monthState.centred().coerceIn(0, 11) + 1, dayState.centred().coerceIn(0, 30) + 1,
    )

    val currentOnChange by rememberUpdatedState(onChange)
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(Unit) {
        snapshotFlow { date() }.drop(1).collect {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
            currentOnChange(it.toEpochDay())
        }
    }
    // Once the wheels stop on, say, 31 February, roll the day back to the date it stands for.
    LaunchedEffect(Unit) {
        snapshotFlow {
            val moving = dayState.isScrollInProgress || monthState.isScrollInProgress || yearState.isScrollInProgress
            (date().dayOfMonth - 1).takeIf { !moving && it != dayState.centred() }
        }.collect { index -> if (index != null) launch { dayState.animateScrollToItem(index) } }
    }

    Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.fillMaxWidth().height(rowHeight)
                .background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.small),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val months = remember { Month.entries.map { it.getDisplayName(TextStyle.SHORT, Locale.getDefault()) } }
            Wheel("Day", (1..31).map { "$it" }, dayState, dayState.centred(), Modifier.weight(1f))
            Wheel("Month", months, monthState, monthState.centred(), Modifier.weight(1f))
            Wheel("Year", years.map { "$it" }, yearState, yearState.centred(), Modifier.weight(1f))
        }
    }
}

@Composable
private fun Wheel(name: String, labels: List<String>, state: LazyListState, centred: Int, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    LazyColumn(
        state = state,
        flingBehavior = rememberSnapFlingBehavior(state),
        // Two rows of space above and below, so the first and last entries can reach the middle.
        contentPadding = PaddingValues(vertical = rowHeight * 2),
        modifier = modifier.height(rowHeight * 5).semantics {
            contentDescription = name
            stateDescription = labels.getOrElse(centred) { "" }
        },
    ) {
        itemsIndexed(labels) { index, label ->
            val distance = kotlin.math.abs(index - centred)
            Box(
                Modifier.fillMaxWidth().height(rowHeight).clickable { scope.launch { state.animateScrollToItem(index) } }
                    .alpha(when (distance) { 0 -> 1f; 1 -> 0.7f; else -> 0.4f }),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label, style = MaterialTheme.typography.titleLarge, maxLines = 1,
                    color = if (distance == 0) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}
