package app.pantrytracker.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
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
    val openedDay: Long? = null,
    /** What [expiryDay] was before the item was opened. */
    val sealedExpiryDay: Long? = null,
    /** True when [expiryDay] is a typical storage time and not a printed date. */
    val estimated: Boolean = false,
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

/** The details last used for a name, to suggest when it is typed again. Outlives the item. */
@Entity(tableName = "remembered")
data class Remembered(
    @PrimaryKey val nameKey: String,
    val name: String,
    val brand: String,
    val location: String,
    val category: String,
    val tags: String,
)

fun Item.remembered() = Remembered(name.trim().lowercase(), name.trim(), brand, location, category, tags)

/** Matches the start of any word in the name, once three characters are typed. */
fun suggestions(typed: String, known: List<Remembered>): List<Remembered> {
    val query = typed.trim().lowercase()
    if (query.length < 3) return emptyList()
    return known
        .filter { it.nameKey.startsWith(query) || " $query" in it.nameKey }
        .sortedWith(compareBy({ !it.nameKey.startsWith(query) }, { it.nameKey }))
        .take(4)
}

/** Something that was used up or thrown out. */
@Entity(tableName = "outcomes", indices = [Index("day")])
data class Outcome(
    val name: String,
    val category: String,
    /** False when it was discarded. */
    val used: Boolean,
    val quantity: Int,
    /** Days since 1970-01-01. */
    val day: Long,
    /** The same on every phone in a household. */
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    /** True once the household is known to have it. Only then can its absence there mean it was undone. */
    val shared: Boolean = false,
)

@Entity(tableName = "shopping")
data class ShoppingEntry(
    val name: String,
    val category: String,
    val quantity: Int = 1,
    /** In the trolley, but not put away yet. */
    val ticked: Boolean = false,
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    /** As in [Outcome.shared]. */
    val shared: Boolean = false,
)

/** How many days something keeps once opened, as last chosen for that name. */
@Entity(tableName = "open_days")
data class OpenDays(@PrimaryKey val nameKey: String, val days: Int)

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
    suspend fun store(item: Item) = upsert(item.copy(id = localId(item.remoteId) ?: 0))

    @Transaction
    suspend fun save(item: Item) {
        store(item)
        if (item.name.isNotBlank()) remember(item.remembered())
    }

    @Upsert suspend fun remember(item: Remembered)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun rememberIfNew(items: List<Remembered>)

    @Query("SELECT * FROM remembered")
    fun remembered(): Flow<List<Remembered>>

    @Query("DELETE FROM items WHERE remoteId = :remoteId")
    suspend fun delete(remoteId: String)

    /** Applies household items. Removes others only when [complete], i.e. the server's full list. */
    @Transaction
    suspend fun applyHousehold(items: List<Item>, removed: List<String>, complete: Boolean) {
        items.forEach { store(it) }
        rememberIfNew(items.filter { it.name.isNotBlank() }.map { it.remembered() })
        removed.forEach { delete(it) }
        if (complete) {
            val known = items.map { it.remoteId }.toSet()
            itemsNow().filter { it.remoteId !in known }.forEach { delete(it.remoteId) }
        }
    }

    @Query("SELECT * FROM outcomes WHERE day >= :since")
    fun outcomes(since: Long): Flow<List<Outcome>>

    @Query("SELECT * FROM outcomes WHERE shared = 0")
    suspend fun unsharedOutcomes(): List<Outcome>

    @Query("SELECT id FROM outcomes WHERE shared = 1 AND day >= :since")
    suspend fun sharedOutcomeIds(since: Long): List<String>

    @Query("UPDATE outcomes SET shared = 0")
    suspend fun markOutcomesUnshared()

    @Upsert suspend fun upsert(outcome: Outcome)

    @Query("DELETE FROM outcomes WHERE id = :id")
    suspend fun deleteOutcome(id: String)

    /** Records what happened to some or all of [item], and returns what is left of it. */
    @Transaction
    suspend fun finish(item: Item, outcome: Outcome): Item? {
        upsert(outcome)
        val left = item.copy(quantity = item.quantity - outcome.quantity).takeIf { it.quantity > 0 }
        if (left == null) delete(item.remoteId) else store(left)
        return left
    }

    @Transaction
    suspend fun undoFinish(item: Item, outcome: Outcome) {
        deleteOutcome(outcome.id)
        store(item)
    }

    /** Applies household history. [complete] means this is the server's full list from [since]. */
    @Transaction
    suspend fun applyHistory(outcomes: List<Outcome>, since: Long, complete: Boolean) {
        outcomes.forEach { upsert(it) }
        if (complete) (sharedOutcomeIds(since) - outcomes.map { it.id }.toSet()).forEach { deleteOutcome(it) }
    }

    /** Opens one of [item], and returns the unopened rest. */
    @Transaction
    suspend fun open(item: Item, opened: Item): Item? {
        store(opened)
        return item.copy(quantity = item.quantity - 1).takeIf { it.quantity > 0 }?.also { store(it) }
    }

    @Transaction
    suspend fun undoOpen(item: Item, opened: Item) {
        delete(opened.remoteId)
        store(item)
    }

    @Upsert suspend fun upsert(days: OpenDays)

    @Query("SELECT days FROM open_days WHERE nameKey = :nameKey")
    suspend fun openDays(nameKey: String): Int?

    @Query("SELECT * FROM shopping ORDER BY name COLLATE NOCASE")
    fun shopping(): Flow<List<ShoppingEntry>>

    @Query("SELECT * FROM shopping")
    suspend fun shoppingNow(): List<ShoppingEntry>

    @Query("UPDATE shopping SET shared = 0")
    suspend fun markShoppingUnshared()

    @Upsert suspend fun upsert(entry: ShoppingEntry)

    @Query("DELETE FROM shopping WHERE id = :id")
    suspend fun deleteShopping(id: String)

    @Transaction
    suspend fun applyShopping(entries: List<ShoppingEntry>, complete: Boolean) {
        entries.forEach { upsert(it) }
        if (complete) {
            val known = entries.map { it.id }.toSet()
            shoppingNow().filter { it.shared && it.id !in known }.forEach { deleteShopping(it.id) }
        }
    }

    @Transaction
    suspend fun putAway(item: Item) {
        save(item)
        deleteShopping(item.remoteId)
    }

    @Query("SELECT * FROM products WHERE barcode = :barcode")
    suspend fun product(barcode: String): Product?

    @Upsert suspend fun save(product: Product)
}

@Database(
    entities = [Item::class, Product::class, Remembered::class, Outcome::class, ShoppingEntry::class, OpenDays::class],
    version = 5,
)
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

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE remembered (nameKey TEXT NOT NULL, name TEXT NOT NULL, brand TEXT NOT NULL, " +
                        "location TEXT NOT NULL, category TEXT NOT NULL, tags TEXT NOT NULL, PRIMARY KEY(nameKey))",
                )
                db.execSQL(
                    "INSERT OR IGNORE INTO remembered SELECT lower(trim(name)), trim(name), brand, location, " +
                        "category, tags FROM items WHERE trim(name) != ''",
                )
                db.execSQL(
                    "INSERT OR IGNORE INTO remembered SELECT lower(trim(name)), trim(name), brand, 'Pantry', " +
                        "category, '' FROM products WHERE trim(name) != ''",
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE outcomes (name TEXT NOT NULL, category TEXT NOT NULL, used INTEGER NOT NULL, " +
                        "quantity INTEGER NOT NULL, day INTEGER NOT NULL, id TEXT NOT NULL, shared INTEGER NOT NULL, PRIMARY KEY(id))",
                )
                db.execSQL("CREATE INDEX index_outcomes_day ON outcomes(day)")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE items ADD COLUMN openedDay INTEGER")
                db.execSQL("ALTER TABLE items ADD COLUMN sealedExpiryDay INTEGER")
                db.execSQL("ALTER TABLE items ADD COLUMN estimated INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "CREATE TABLE shopping (name TEXT NOT NULL, category TEXT NOT NULL, quantity INTEGER NOT NULL, " +
                        "ticked INTEGER NOT NULL, id TEXT NOT NULL, shared INTEGER NOT NULL, PRIMARY KEY(id))",
                )
                db.execSQL("CREATE TABLE open_days (nameKey TEXT NOT NULL, days INTEGER NOT NULL, PRIMARY KEY(nameKey))")
            }
        }

        @Volatile private var instance: PantryDatabase? = null

        fun get(context: Context): PantryDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext, PantryDatabase::class.java, "pantry.db",
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5).build().also { instance = it }
        }
    }
}
