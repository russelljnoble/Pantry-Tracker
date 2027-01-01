package app.pantrytracker.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pantrytracker.MonthTotal
import app.pantrytracker.PantryViewModel
import app.pantrytracker.data.Outcome
import app.pantrytracker.monthTotals
import app.pantrytracker.mostDiscarded
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private val monthName = DateTimeFormatter.ofPattern("MMMM yyyy")

/** Opens the history, with this month's totals. */
@Composable
fun HistoryCard(outcomes: List<Outcome>, today: Long, onOpen: () -> Unit) {
    val now = YearMonth.from(LocalDate.ofEpochDay(today))
    val month = monthTotals(outcomes).firstOrNull { it.month == now }
    Panel(spacing = 0) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen).heightIn(min = 64.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Used and discarded", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (month == null) "Nothing recorded this month" else "This month: ${month.used} used, ${month.discarded} discarded",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun HistoryScreen(model: PantryViewModel, onClose: () -> Unit) {
    val outcomes by model.outcomes.collectAsStateWithLifecycle()
    val problem by model.historyProblem.collectAsStateWithLifecycle()
    val household by model.householdCode.collectAsStateWithLifecycle()
    val discarded = mostDiscarded(outcomes)

    BigTitleScreen("Used and discarded", if (household != null) "Your household, last 6 months" else "Last 6 months", onBack = onClose) {
        problem?.let { item { Panel { Text(it, color = MaterialTheme.colorScheme.error) } } }
        if (outcomes.isEmpty()) item {
            Panel {
                Text("Nothing recorded yet", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Tap the bin beside an item and choose Used or Discarded. The totals appear here.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (discarded.isNotEmpty()) item {
            Panel(spacing = 0) {
                CardRow("Thrown out most") { }
                discarded.forEach {
                    Line()
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 10.dp).semantics(mergeDescendants = true) { },
                        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CategoryTile(it.category, 40.dp)
                        Text(it.name, Modifier.weight(1f))
                        Text("${it.quantity}", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
        monthTotals(outcomes).forEach { item(key = it.month.toString()) { Month(it) } }
    }
}

@Composable
private fun Month(total: MonthTotal) = Panel {
    Text(total.month.format(monthName), style = MaterialTheme.typography.titleMedium)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf("Used" to "${total.used}", "Discarded" to "${total.discarded}", "Share used" to "${total.percentUsed}%")
            .forEach { (label, value) ->
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) { }) {
                    Text(value, style = MaterialTheme.typography.headlineSmall)
                    Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
    }
}
