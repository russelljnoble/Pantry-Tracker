package app.pantrytracker

import app.pantrytracker.data.Item
import app.pantrytracker.data.Remembered
import app.pantrytracker.data.ShoppingEntry

private val amountLast = Regex("""(.*\S)\s*[x×]\s*(\d{1,2})""", RegexOption.IGNORE_CASE)
private val amountFirst = Regex("""(\d{1,2})\s*[x×]\s*(\S.*)""", RegexOption.IGNORE_CASE)

/** Reads "Eggs x 2" and "2 x eggs". Other numbers stay in the name, as in "7 Up". */
fun parseShopping(text: String): Pair<String, Int> {
    val typed = text.trim()
    val (name, amount) = amountFirst.matchEntire(typed)?.let { it.groupValues[2] to it.groupValues[1] }
        ?: amountLast.matchEntire(typed)?.takeIf { it.groupValues[1].length > 1 }?.let { it.groupValues[1] to it.groupValues[2] }
        ?: (typed to "1")
    return name.trim() to amount.toInt().coerceAtLeast(1)
}

/** The pantry item for something bought, using its details from last time. Only the date is left to fill in. */
fun ShoppingEntry.toItem(known: List<Remembered>, today: Long): Item {
    val before = known.firstOrNull { it.nameKey == name.trim().lowercase() }
    val fresh = findProduce(name)
    val location = before?.location ?: fresh?.home ?: when (category) {
        "Dairy & eggs", "Meat & seafood" -> "Fridge"
        "Frozen" -> "Freezer"
        else -> "Pantry"
    }
    return Item(
        // The same id on every phone, so putting away on two at once adds it once.
        remoteId = id, name = name, quantity = quantity, location = location,
        category = before?.category ?: category, brand = before?.brand ?: "", tags = before?.tags ?: "",
        expiryDay = fresh?.let { today + it.days(location) }, estimated = fresh != null,
    )
}
