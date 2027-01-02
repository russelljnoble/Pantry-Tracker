package app.pantrytracker

import app.pantrytracker.data.Item

/**
 * Typical storage times, for a first guess that can be changed. They lean towards the short end of
 * USDA FoodKeeper and CSIRO guidance, and say nothing about whether a particular item is safe.
 */
class Produce(val name: String, private val pantry: Int, private val fridge: Int, val home: String) {
    fun days(location: String) = when (location) {
        "Fridge" -> fridge
        "Freezer" -> 240
        else -> pantry
    }
}

private val produce = buildList {
    fun fridge(pantry: Int, fridge: Int, vararg names: String) = names.forEach { add(Produce(it, pantry, fridge, "Fridge")) }
    fun pantry(pantry: Int, fridge: Int, vararg names: String) = names.forEach { add(Produce(it, pantry, fridge, "Pantry")) }
    fridge(14, 21, "apple")
    fridge(10, 14, "orange", "mandarin", "lemon", "lime", "grapefruit")
    fridge(1, 3, "strawberry", "raspberry", "blackberry", "berry", "fig")
    fridge(1, 7, "blueberry", "grape")
    fridge(1, 5, "cherry")
    fridge(5, 7, "kiwifruit", "kiwi")
    fridge(7, 14, "passionfruit")
    fridge(3, 5, "pineapple")
    pantry(5, 5, "banana", "tomato")
    pantry(4, 4, "avocado")
    pantry(4, 6, "mango", "papaya", "pawpaw")
    pantry(3, 5, "pear", "peach", "nectarine", "plum", "apricot")
    pantry(7, 10, "watermelon", "rockmelon", "melon")
    fridge(1, 3, "asparagus", "kale", "rocket", "silverbeet", "bok choy")
    fridge(1, 4, "broccoli", "broccolini", "cauliflower", "brussels sprout", "spinach", "green bean", "snow pea", "sugar snap pea", "zucchini")
    fridge(1, 5, "lettuce", "mushroom", "coriander", "parsley")
    fridge(1, 2, "corn")
    fridge(2, 4, "eggplant")
    fridge(2, 5, "cucumber")
    fridge(2, 7, "cabbage", "capsicum", "leek")
    fridge(3, 7, "chilli")
    fridge(1, 7, "spring onion")
    fridge(1, 10, "celery", "radish")
    fridge(2, 14, "beetroot")
    fridge(4, 21, "carrot")
    fridge(7, 21, "ginger")
    pantry(3, 3, "basil")
    pantry(30, 14, "garlic", "potato")
    pantry(45, 30, "onion")
    pantry(14, 14, "sweet potato")
    pantry(30, 7, "pumpkin")
}.associateBy { it.name }

/** Words that mean it isn't fresh, whatever else the name says. */
private val preserved = setOf(
    "canned", "tinned", "diced", "dried", "sundried", "frozen", "crushed", "chopped", "peeled", "pickled", "juice", "creamed",
    "popping", "ground", "powdered", "minced", "sparkling", "marinated", "roasted", "chocolate", "flavoured", "smoked",
)
private val packWords = setOf("bag", "bunch", "each", "g", "kg", "loose", "pack", "punnet")

private fun singular(word: String) = when {
    word.endsWith("ies") && word.length > 4 -> word.dropLast(3) + "y"
    word.endsWith("oes") || word.endsWith("ches") || word.endsWith("shes") -> word.dropLast(2)
    word.endsWith("s") && !word.endsWith("ss") && !word.endsWith("us") -> word.dropLast(1)
    else -> word
}

/** The fresh fruit or vegetable that [name] ends with, so "Pink lady apples" but not "Banana bread". */
fun findProduce(name: String): Produce? {
    val words = name.lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
    if (words.any { it in preserved }) return null
    val kind = words.dropLastWhile { it in packWords || it.any(Char::isDigit) }
    val spoken = kind.takeLast(3).mapIndexed { i, word -> if (i == minOf(kind.size, 3) - 1) singular(word) else word }
    // The longest name first: a sweet potato keeps differently from a potato.
    return spoken.indices.firstNotNullOfOrNull { produce[spoken.drop(it).joinToString(" ")] }
}

private val openedDays = listOf(
    "ice cream" to 60, "cream cheese|ricotta|feta|brie|camembert|cottage cheese" to 7, "cheese" to 21,
    "peanut butter|jam|honey|vegemite|marmalade" to 90, "butter" to 30, "yoghurt|yogurt" to 7, "milk" to 7, "cream|custard" to 5,
    "hummus|hommus|dip|tzatziki" to 5, "pasta sauce|passata|pesto" to 5, "juice" to 7, "stock|broth|soup" to 3,
    "ham|salami|turkey|prosciutto|tofu" to 3, "bacon" to 7, "mayonnaise|mayo|ketchup|tomato sauce|mustard|soy sauce" to 60,
).map { (words, days) -> Regex("\\b($words)\\b") to days }

private val openedDaysByCategory = mapOf(
    "Dairy & eggs" to 7, "Meat & seafood" to 3, "Fruit & veg" to 3, "Bakery" to 5, "Canned & jarred" to 3,
    "Pasta, rice & grains" to 180, "Snacks" to 14, "Sauces & spices" to 30, "Baking" to 180, "Frozen" to 60, "Drinks" to 5,
)

/** How long something usually keeps once opened. */
fun typicalOpenDays(name: String, category: String): Int =
    openedDays.firstOrNull { (words, _) -> words.containsMatchIn(name.lowercase()) }?.second ?: openedDaysByCategory[category] ?: 7

/** Where an opened pack is usually kept. */
fun openedLocation(item: Item): String =
    if (item.location == "Pantry" && item.category in setOf("Canned & jarred", "Drinks", "Dairy & eggs", "Meat & seafood")) "Fridge"
    else item.location

/** One of [this], opened. Opening never makes the date later. */
fun Item.opened(today: Long, days: Int, location: String, id: String): Item = copy(
    remoteId = id, quantity = 1, location = location, openedDay = today, sealedExpiryDay = expiryDay,
    expiryDay = minOf(expiryDay ?: Long.MAX_VALUE, today + days), estimated = false,
)

fun Item.unopened(): Item = copy(openedDay = null, expiryDay = sealedExpiryDay, sealedExpiryDay = null)
