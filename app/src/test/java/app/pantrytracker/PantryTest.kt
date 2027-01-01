package app.pantrytracker

import app.pantrytracker.data.Item
import app.pantrytracker.data.Outcome
import app.pantrytracker.data.ProductLookup
import app.pantrytracker.data.parseTags
import app.pantrytracker.data.remembered
import app.pantrytracker.data.suggestions
import app.pantrytracker.ui.wheelDate
import java.io.IOException
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class PantryTest {
    private val today = 20_000L
    private fun item(name: String, inDays: Long?) = Item(name = name, expiryDay = inDays?.let { today + it })
    private fun remind(vararg items: Item, last: Long = today - 1, cleanup: Long? = null) =
        reminderText(items.toList(), today, last, soonDays = 3, nextCleanup = cleanup)

    @Test fun `item is usable on its expiry day and expired the day after`() {
        assertEquals(Freshness.SOON, freshness(today, today, 3))
        assertEquals(Freshness.EXPIRED, freshness(today - 1, today, 3))
        assertEquals(Freshness.SOON, freshness(today + 3, today, 3))
        assertEquals(Freshness.FRESH, freshness(today + 4, today, 3))
        assertEquals(Freshness.UNDATED, freshness(null, today, 3))
    }

    @Test fun `items are announced when soon and on the last day only`() {
        assertEquals("Milk (expires in 3 days)", remind(item("Milk", 3)))
        assertNull(remind(item("Milk", 2)))
        assertEquals("Milk (expires today)", remind(item("Milk", 0)))
        assertNull(remind(item("Milk", -1), item("Salt", null)))
    }

    @Test fun `a missed day is caught up`() {
        assertEquals("Milk (expires in 2 days)", remind(item("Milk", 2), last = today - 2))
        assertNull(remind(item("Milk", 3), last = today))
    }

    @Test fun `long lists are shortened`() {
        val text = remind(*Array(5) { item("I$it", 0) })
        assertEquals("I0 (expires today), I1 (expires today), I2 (expires today) and 2 more", text)
    }

    @Test fun `clean-up is announced until finished`() {
        assertEquals("Time for a clean-up: 1 to check.", remind(item("Milk", -5), cleanup = today - 2))
        assertEquals("Time for a clean-up.", remind(cleanup = today))
        assertNull(remind(cleanup = today + 1))
    }

    @Test fun `tags are tidied`() = assertEquals(listOf("lunch", "gluten free"), parseTags(" Lunch, ,gluten free,lunch"))

    @Test fun `product is read from Open Food Facts`() {
        val product = ProductLookup.parse(
            "123",
            """{"status":1,"product":{"product_name":"Full Cream Milk","brands":"Acme, Other",
               "categories_tags":["en:dairies","en:milks"]}}""",
        )!!
        assertEquals("Full Cream Milk", product.name)
        assertEquals("Acme", product.brand)
        assertEquals("Dairy & eggs", product.category)
    }

    @Test fun `unknown or nameless products are not found`() {
        assertNull(ProductLookup.parse("1", """{"status":0}"""))
        assertNull(ProductLookup.parse("1", """{"status":1,"product":{"brands":"Acme"}}"""))
        assertThrows(IOException::class.java) { ProductLookup.parse("1", "<html>") }
    }

    @Test fun `category guesses`() {
        fun guess(vararg tags: String) = ProductLookup.guessCategory(tags.toList())
        assertEquals("Pasta, rice & grains", guess("en:plant-based-foods-and-beverages", "en:pastas"))
        assertEquals("Frozen", guess("en:vegetables", "en:frozen-vegetables"))
        assertEquals("Other", guess("en:steaks-of-unknown"))
        assertEquals("Other", guess())
    }

    @Test fun `household codes survive being typed by hand`() {
        val code = newCode()
        assertEquals(code, parseCode(" ${displayCode(code).lowercase()} "))
        assertNull(parseCode("ABCD-234"))
        assertNull(parseCode("ABCD-2340")) // 0 is never used.
    }

    @Test fun `items keep every field when shared`() {
        val item = Item(
            barcode = "1", name = "Milk", brand = "Acme", location = "Fridge", category = "Dairy & eggs",
            tags = "a, b", quantity = 3, expiryDay = today, notes = "Open", remoteId = "x",
        )
        assertEquals(item, itemFromRemote("x", item.toRemote()))
        assertEquals(1, itemFromRemote("x", emptyMap()).quantity)
    }

    @Test fun `history adds up by month and by item`() {
        fun day(month: Int, day: Int) = LocalDate.of(2027, month, day).toEpochDay()
        val outcomes = listOf(
            Outcome("Eggs", "Dairy & eggs", true, 5, day(1, 31)), Outcome("eggs ", "Dairy & eggs", false, 1, day(1, 2)),
            Outcome("Eggs", "Dairy & eggs", false, 2, day(2, 1)), Outcome("Lettuce", "Fruit & veg", false, 1, day(2, 3)),
        )
        val (february, january) = monthTotals(outcomes)
        assertEquals(listOf(0, 3, 0), listOf(february.used, february.discarded, february.percentUsed))
        assertEquals(listOf(5, 1, 83), listOf(january.used, january.discarded, january.percentUsed))
        assertEquals(listOf("Eggs" to 3, "Lettuce" to 1), mostDiscarded(outcomes).map { it.name to it.quantity })
        assertEquals(LocalDate.of(2026, 8, 1).toEpochDay(), historyStart(LocalDate.of(2027, 1, 31)))
        val entry = outcomes[0].copy(shared = true)
        assertEquals(entry, outcomeFromRemote(entry.id, entry.toRemote(), shared = true))
    }

    @Test fun `suggestions start at three letters and match word starts`() {
        val known = listOf("Oat milk", "Milk", "Milo", "Vermicelli").map { Item(name = it).remembered() }
        fun names(typed: String) = suggestions(typed, known).map { it.name }
        assertEquals(emptyList<String>(), names("mi"))
        assertEquals(emptyList<String>(), names("mi "))
        assertEquals(listOf("Milk", "Milo", "Oat milk"), names("MIL"))
        assertEquals(listOf("Milk", "Oat milk"), names("milk"))
    }

    @Test fun `wheel positions past the end of a month mean its last day`() {
        assertEquals(LocalDate.of(2027, 2, 28), wheelDate(2027, 2, 31))
        assertEquals(LocalDate.of(2028, 2, 29), wheelDate(2028, 2, 30))
        assertEquals(LocalDate.of(2027, 1, 31), wheelDate(2027, 1, 31))
    }
}
