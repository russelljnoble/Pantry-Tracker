package app.pantrytracker.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

val LOCATIONS = listOf("Pantry", "Fridge", "Freezer")
val CATEGORIES = listOf(
    "Dairy & eggs", "Meat & seafood", "Fruit & veg", "Bakery", "Canned & jarred",
    "Pasta, rice & grains", "Snacks", "Sauces & spices", "Baking", "Frozen", "Drinks", "Other",
)

@Entity(tableName = "items")
data class Item(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val barcode: String? = null,
    val name: String = "",
    val brand: String = "",
    val location: String = LOCATIONS.first(),
    val category: String = "Other",
    /** Comma separated; see [tagList]. */
    val tags: String = "",
    val quantity: Int = 1,
    /** Days since 1970-01-01, or null when the item has no expiry date. */
    val expiryDay: Long? = null,
    val notes: String = "",
)

val Item.tagList: List<String> get() = parseTags(tags)

fun parseTags(text: String): List<String> =
    text.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()

/** What a barcode was last saved as, so repeat scans work offline and keep corrections. */
@Entity(tableName = "products")
data class Product(
    @PrimaryKey val barcode: String,
    val name: String,
    val brand: String,
    val category: String,
)

@Dao
interface PantryDao {
    // SQLite sorts nulls first, so undated items are pushed to the end explicitly.
    @Query("SELECT * FROM items ORDER BY expiryDay IS NULL, expiryDay, name COLLATE NOCASE")
    fun items(): Flow<List<Item>>

    @Query("SELECT * FROM items")
    suspend fun itemsNow(): List<Item>

    @Upsert suspend fun save(item: Item)
    @Delete suspend fun delete(item: Item)

    @Query("SELECT * FROM products WHERE barcode = :barcode")
    suspend fun product(barcode: String): Product?

    @Upsert suspend fun save(product: Product)
}

@Database(entities = [Item::class, Product::class], version = 1)
abstract class PantryDatabase : RoomDatabase() {
    abstract fun dao(): PantryDao

    companion object {
        @Volatile private var instance: PantryDatabase? = null

        fun get(context: Context): PantryDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext, PantryDatabase::class.java, "pantry.db",
            ).build().also { instance = it }
        }
    }
}
