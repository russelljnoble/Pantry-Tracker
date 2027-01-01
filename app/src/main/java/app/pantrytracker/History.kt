package app.pantrytracker

import app.pantrytracker.data.Outcome
import java.time.LocalDate
import java.time.YearMonth

/** History is shown, and kept in sync, from here: this month and the five before it. */
fun historyStart(today: LocalDate): Long = today.withDayOfMonth(1).minusMonths(5).toEpochDay()

data class MonthTotal(val month: YearMonth, val used: Int, val discarded: Int) {
    val percentUsed get() = if (used + discarded == 0) 0 else used * 100 / (used + discarded)
}

/** One total for each month that has anything in it, newest first. */
fun monthTotals(outcomes: List<Outcome>): List<MonthTotal> =
    outcomes.groupBy { YearMonth.from(LocalDate.ofEpochDay(it.day)) }
        .map { (month, all) ->
            val (used, discarded) = all.partition { it.used }
            MonthTotal(month, used.sumOf { it.quantity }, discarded.sumOf { it.quantity })
        }
        .sortedByDescending { it.month }

data class Discarded(val name: String, val category: String, val quantity: Int)

/** What was thrown out most, ignoring differences in capitals. */
fun mostDiscarded(outcomes: List<Outcome>): List<Discarded> =
    outcomes.filter { !it.used }.groupBy { it.name.trim().lowercase() }.values
        .map { same ->
            val latest = same.maxBy { it.day }
            Discarded(latest.name, latest.category, same.sumOf { it.quantity })
        }
        .sortedWith(compareBy({ -it.quantity }, { it.name.lowercase() }))
        .take(5)
