package app.pantrytracker

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.pantrytracker.data.PantryDatabase
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class MigrationTest {
    @Test fun `items saved by version 1 survive the update`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val schema = JSONObject(File("schemas/${PantryDatabase::class.java.name}/1.json").readText())
            .getJSONObject("database")
        context.openOrCreateDatabase("old.db", 0, null).use { db ->
            val tables = schema.getJSONArray("entities")
            for (i in 0 until tables.length()) {
                val table = tables.getJSONObject(i)
                db.execSQL(table.getString("createSql").replace("\${TABLE_NAME}", table.getString("tableName")))
            }
            for (name in listOf("Milk", "Eggs")) db.execSQL(
                "INSERT INTO items (name, brand, location, category, tags, quantity, expiryDay, notes) " +
                    "VALUES ('$name', '', 'Fridge', 'Dairy & eggs', 'a', 2, 20000, '')",
            )
            db.version = 1
        }
        val room = Room.databaseBuilder(context, PantryDatabase::class.java, "old.db")
            .addMigrations(PantryDatabase.MIGRATION_1_2, PantryDatabase.MIGRATION_2_3, PantryDatabase.MIGRATION_3_4, PantryDatabase.MIGRATION_4_5).build()
        val items = room.dao().itemsNow()
        val remembered = room.dao().remembered().first()
        room.close()
        assertEquals(setOf("Milk", "Eggs"), remembered.map { it.name }.toSet())
        assertEquals(listOf("Milk", "Eggs"), items.map { it.name })
        assertEquals(20_000L, items[0].expiryDay)
        assertEquals(2, items.map { it.remoteId }.filter { it.length == 32 }.distinct().size)
    }
}
