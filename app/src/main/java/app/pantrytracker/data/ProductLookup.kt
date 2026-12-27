package app.pantrytracker.data

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Looks barcodes up in Open Food Facts, a free database that needs no API key. */
object ProductLookup {
    /** Returns null when the product is unknown; throws IOException when the lookup itself fails. */
    suspend fun find(barcode: String): Product? = withContext(Dispatchers.IO) {
        if (barcode.isEmpty() || !barcode.all { it in '0'..'9' }) return@withContext null
        val url = "https://world.openfoodfacts.org/api/v2/product/$barcode.json" +
            "?fields=product_name,brands,categories_tags"
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.setRequestProperty("User-Agent", "PantryTracker-Android/1.0")
            when (val code = connection.responseCode) {
                200 -> parse(barcode, connection.inputStream.bufferedReader().use { it.readText() })
                404 -> null
                else -> throw IOException("Product lookup returned HTTP $code")
            }
        } finally {
            connection.disconnect()
        }
    }

    fun parse(barcode: String, body: String): Product? {
        val json = try {
            JSONObject(body)
        } catch (e: org.json.JSONException) {
            throw IOException("Unreadable product data", e)
        }
        val product = json.optJSONObject("product") ?: return null
        val name = product.optString("product_name").trim()
        if (name.isEmpty()) return null
        val tags = product.optJSONArray("categories_tags")
        val categories = (0 until (tags?.length() ?: 0)).map { tags!!.optString(it) }
        return Product(
            barcode = barcode,
            name = name,
            brand = product.optString("brands").substringBefore(',').trim(),
            category = guessCategory(categories),
        )
    }

    // Checked in order: "frozen peas" is Frozen, and "tomato sauces" is a sauce.
    private val keywords = listOf(
        "Frozen" to listOf("frozen", "ice-cream"),
        "Drinks" to listOf("beverages", "drinks", "waters", "juices", "coffees", "teas"),
        "Sauces & spices" to listOf("sauces", "condiments", "spices", "spreads", "oils"),
        "Canned & jarred" to listOf("canned", "tinned", "pickles"),
        "Dairy & eggs" to listOf("dairies", "milks", "cheeses", "yogurts", "eggs", "butters"),
        "Meat & seafood" to listOf("meats", "seafood", "fishes", "poultries", "sausages"),
        "Baking" to listOf("flours", "sugars", "baking"),
        "Bakery" to listOf("breads", "pastries"),
        "Snacks" to listOf("snacks", "biscuits", "chocolates", "confectioneries", "crisps", "nuts"),
        "Pasta, rice & grains" to listOf("pastas", "rices", "cereals", "noodles", "legumes"),
        "Fruit & veg" to listOf("fruits", "vegetables"),
    )

    fun guessCategory(tags: List<String>): String {
        // "en:plant-based-foods-and-beverages" is on nearly every plant product, so it says nothing.
        val useful = tags.map { it.substringAfter(':') }
            .filterNot { it == "plant-based-foods-and-beverages" }
        val words = useful.map { "-$it-" }
        return keywords.firstOrNull { (_, keys) ->
            keys.any { key -> words.any { "-$key-" in it } }
        }?.first ?: "Other"
    }
}
