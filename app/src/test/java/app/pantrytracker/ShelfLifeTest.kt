package app.pantrytracker

import app.pantrytracker.data.Item
import app.pantrytracker.data.ShoppingEntry
import app.pantrytracker.data.remembered
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShelfLifeTest {
    @Test fun `fresh produce is recognised by what the name ends with`() {
        val expected = mapOf(
            "Banana" to "banana", "cavendish bananas" to "banana", "Pink Lady Apples 1kg" to "apple", "Baby spinach" to "spinach",
            "Sweet potatoes" to "sweet potato", "Washed potatoes" to "potato", "Cherry tomatoes punnet" to "tomato",
            "Strawberries" to "strawberry", "Brussels sprouts" to "brussels sprout", "Peaches" to "peach", "Asparagus" to "asparagus",
            "Red onion" to "onion", "Spring onions" to "spring onion", "Bok choy" to "bok choy", "Avocados" to "avocado",
        )
        for ((typed, name) in expected) assertEquals(typed, name, findProduce(typed)?.name)
        for (typed in listOf(
            "", "Banana bread", "Lemonade", "Diced tomatoes", "Frozen berries", "Orange juice", "Apple pie", "Pineapple juice",
            "Milk", "Garlic bread", "Dried apricots", "Popcorn", "Tomato sauce", "500",
        )) assertNull(typed, findProduce(typed))
        assertEquals(listOf(1, 4), listOf("Pantry", "Fridge").map { findProduce("Spinach")!!.days(it) })
    }

    @Test fun `opened food has a typical time`() {
        val expected = mapOf(
            ("Full cream milk" to "Dairy & eggs") to 7, ("Pasta sauce" to "Sauces & spices") to 5, ("Vanilla ice cream" to "Frozen") to 60,
            ("Cream cheese" to "Dairy & eggs") to 7, ("Tasty cheese" to "Dairy & eggs") to 21, ("Shaved ham" to "Meat & seafood") to 3,
            ("Chickpeas" to "Canned & jarred") to 3, ("Hamburger buns" to "Bakery") to 5, ("Something" to "Other") to 7,
        )
        for ((item, days) in expected) assertEquals(item.first, days, typicalOpenDays(item.first, item.second))
    }

    @Test fun `opening shortens the date and can be undone`() {
        val sealed = Item(name = "Milk", quantity = 2, expiryDay = 130, location = "Pantry", category = "Dairy & eggs")
        val opened = sealed.opened(today = 100, days = 7, location = openedLocation(sealed), id = "new")
        assertEquals(listOf(107L, 130L, 100L), listOf(opened.expiryDay, opened.sealedExpiryDay, opened.openedDay))
        assertEquals(listOf("new", 1, "Fridge"), listOf(opened.remoteId, opened.quantity, opened.location))
        assertEquals(103L, sealed.copy(expiryDay = 103).opened(100, 7, "Fridge", "x").expiryDay) // Never later.
        assertEquals(107L, sealed.copy(expiryDay = null).opened(100, 7, "Fridge", "x").expiryDay)
        assertEquals(130L, opened.unopened().expiryDay)
        assertNull(opened.unopened().openedDay)
    }

    @Test fun `shopping amounts are only read when written with an x`() {
        val expected = mapOf(
            "Eggs" to ("Eggs" to 1), "eggs x 2" to ("eggs" to 2), "Eggs x12" to ("Eggs" to 12), "3 x tinned tomatoes" to ("tinned tomatoes" to 3),
            " 7 Up " to ("7 Up" to 1), "Weet-Bix" to ("Weet-Bix" to 1), "Milk 2L" to ("Milk 2L" to 1), "Tissues x 0" to ("Tissues" to 1),
        )
        for ((typed, entry) in expected) assertEquals(typed, entry, parseShopping(typed))
    }

    @Test fun `bought items use the details from last time`() {
        val known = listOf(Item(name = "Milk", brand = "Acme", location = "Freezer", category = "Dairy & eggs", tags = "tea").remembered())
        val milk = ShoppingEntry("milk", "Other", 2, id = "m").toItem(known, 100)
        assertEquals(listOf("m", "Acme", "Freezer", "Dairy & eggs", "tea", 2, null), listOf(milk.remoteId, milk.brand, milk.location, milk.category, milk.tags, milk.quantity, milk.expiryDay))
        val pears = ShoppingEntry("Pears", "Fruit & veg").toItem(known, 100)
        assertEquals(listOf("Pantry", 103L, true), listOf(pears.location, pears.expiryDay, pears.estimated))
    }

    @Test fun `details an older app leaves out are kept until the date changes`() {
        val local = Item(name = "Milk", expiryDay = 107, openedDay = 100, sealedExpiryDay = 130)
        val sent = itemFromRemote(local.remoteId, local.toRemote(newFields = false))
        assertNull(sent.openedDay)
        assertEquals(local, sent.withKnown(local))
        assertNull(sent.copy(expiryDay = 140).withKnown(local).openedDay)
        assertEquals(local, itemFromRemote(local.remoteId, local.toRemote()))
    }
}
