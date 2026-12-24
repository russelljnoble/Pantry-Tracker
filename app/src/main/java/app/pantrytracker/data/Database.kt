package app.pantrytracker.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.util.UUID
import kotlinx.coroutines.flow.Flow

val LOCATIONS = listOf("Pantry", "Fridge", "Freezer")
val CATEGORIES = listOf(
    "Dairy & eggs", "Meat & seafood", "Fruit & veg", "Bakery", "Canned & jarred",
    "Pasta, rice & grains", "Snacks", "Sauces & spices", "Baking", "Frozen", "Drinks", "Other",
)

@Entity(tableName = "items", indices = [Index("remoteId", unique = true)])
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
    /** Identifies the item on every phone in a household; [id] is only meaningful on this one. */
    val remoteId: String = UUID.randomUUID().toString(),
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

    @Upsert suspend fun upsert(item: Item)

    @Query("SELECT id FROM items WHERE remoteId = :remoteId")
    suspend fun localId(remoteId: String): Long?

    /** Saves by [Item.remoteId], so an item arriving from two places at once is stored once. */
    @Transaction
    suspend fun save(item: Item) = upsert(item.copy(id = localId(item.remoteId) ?: 0))

    @Query("DELETE FROM items WHERE remoteId = :remoteId")
    suspend fun delete(remoteId: String)

    /** Applies household items. Removes others only when [complete], i.e. the server's full list. */
    @Transaction
    suspend fun applyHousehold(items: List<Item>, removed: List<String>, complete: Boolean) {
        items.forEach { save(it) }
        removed.forEach { delete(it) }
        if (complete) {
            val known = items.map { it.remoteId }.toSet()
            itemsNow().filter { it.remoteId !in known }.forEach { delete(it.remoteId) }
        }
    }

    @Query("SELECT * FROM products WHERE barcode = :barcode")
    suspend fun product(barcode: String): Product?

    @Upsert suspend fun save(product: Product)
}

@Database(entities = [Item::class, Product::class], version = 2)
abstract class PantryDatabase : RoomDatabase() {
    abstract fun dao(): PantryDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE items ADD COLUMN remoteId TEXT NOT NULL DEFAULT ''")
                db.execSQL("UPDATE items SET remoteId = lower(hex(randomblob(16)))")
                db.execSQL("CREATE UNIQUE INDEX index_items_remoteId ON items(remoteId)")
            }
        }

        @Volatile private var instance: PantryDatabase? = null

        fun get(context: Context): PantryDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext, PantryDatabase::class.java, "pantry.db",
            ).addMigrations(MIGRATION_1_2).build().also { instance = it }
        }
    }
}
