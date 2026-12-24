package app.pantrytracker

import app.pantrytracker.data.Item

enum class Freshness { EXPIRED, SOON, FRESH, UNDATED }

fun freshness(expiryDay: Long?, today: Long, soonDays: Int): Freshness = when {
    expiryDay == null -> Freshness.UNDATED
    expiryDay < today -> Freshness.EXPIRED
    expiryDay <= today + soonDays -> Freshness.SOON
    else -> Freshness.FRESH
}

fun expiryText(expiryDay: Long?, today: Long): String {
    if (expiryDay == null) return "No expiry date"
    val days = expiryDay - today
    return when {
        days == 0L -> "Expires today"
        days == 1L -> "Expires tomorrow"
        days > 1 -> "Expires in $days days"
        days == -1L -> "Expired yesterday"
        else -> "Expired ${-days} days ago"
    }
}

/**
 * The notification to show today, or null for none. A due clean-up repeats daily until it is
 * finished. An item is announced twice only: when it becomes "soon", and on its last day.
 */
fun reminderText(
    items: List<Item>, today: Long, lastChecked: Long, soonDays: Int, nextCleanup: Long?,
): String? {
    if (nextCleanup != null && nextCleanup <= today) {
        val count = items.count {
            freshness(it.expiryDay, today, soonDays) in setOf(Freshness.EXPIRED, Freshness.SOON)
        }
        return if (count == 0) "Time for a clean-up." else "Time for a clean-up: $count to check."
    }
    val newlySoon = (lastChecked + soonDays + 1)..(today + soonDays)
    val lastDay = (lastChecked + 1)..today
    val due = items.filter { it.expiryDay != null && (it.expiryDay in newlySoon || it.expiryDay in lastDay) }
        .sortedBy { it.expiryDay }
    if (due.isEmpty()) return null
    val shown = due.take(3).joinToString { "${it.name} (${expiryText(it.expiryDay, today).lowercase()})" }
    return if (due.size > 3) "$shown and ${due.size - 3} more" else shown
}
