package app.pantrytracker

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import app.pantrytracker.data.Item
import app.pantrytracker.data.PantryDatabase
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.net.HttpURLConnection
import java.net.URI
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Needs the Firebase emulators; skipped without them. See README. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class HouseholdSyncTest {
    private val emulator: String? = System.getenv("FIRESTORE_EMULATOR_HOST")
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val dao get() = PantryDatabase.get(context).dao()

    /** Runs off the main thread while keeping the main thread's queue moving, as on a phone. */
    private fun <T> run(action: suspend () -> T): T {
        val result = CoroutineScope(Dispatchers.Default).async { runCatching { action() } }
        val end = System.currentTimeMillis() + 40_000
        while (!result.isCompleted && System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertTrue("timed out", result.isCompleted)
        return runBlocking { result.await() }.getOrThrow()
    }

    private fun waitFor(what: String, check: suspend () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!run(check)) {
            assertTrue("timed out waiting for: $what", System.currentTimeMillis() < end)
            Thread.sleep(50)
        }
    }

    // These stand in for another phone, talking straight to the emulator.
    private val root = "projects/demo-pantry/databases/(default)/documents"

    private fun request(method: String, path: String, body: String? = null): Pair<Int, String> {
        val http = URI("http://$emulator/v1/$root$path").toURL().openConnection() as HttpURLConnection
        http.requestMethod = method
        http.setRequestProperty("Authorization", "Bearer owner")
        http.setRequestProperty("Content-Type", "application/json")
        if (body != null) {
            http.doOutput = true
            http.outputStream.use { it.write(body.toByteArray()) }
        }
        val stream = if (http.responseCode < 400) http.inputStream else http.errorStream
        return http.responseCode to stream?.bufferedReader()?.readText().orEmpty()
    }

    private fun otherReads(path: String): String? {
        val (status, body) = request("GET", "/households/$path")
        assertTrue(body, status == 200 || status == 404)
        return body.takeIf { status == 200 }
    }

    private fun otherWrites(path: String, field: String, value: String) = commit(
        """{"update":{"name":"$root/households/$path","fields":{"$field":$value}},"updateMask":{"fieldPaths":["$field"]}}""",
    )

    private fun otherDeletes(path: String) = commit("""{"delete":"$root/households/$path"}""")

    private fun commit(write: String) {
        val (status, body) = request("POST", ":commit", """{"writes":[$write]}""")
        assertEquals(body, 200, status)
    }

    @Test fun `a pantry is shared, kept in sync and left`() {
        assumeTrue("Firebase emulators are not running", emulator != null)
        FirebaseApp.initializeApp(
            context,
            FirebaseOptions.Builder().setProjectId("demo-pantry").setApplicationId("1:1:android:1").setApiKey("x").build(),
        )
        FirebaseAuth.getInstance().useEmulator("127.0.0.1", 9099)
        FirebaseFirestore.getInstance().useEmulator("127.0.0.1", 8080)
        val household = Household.get(context)

        run { household.save(Item(name = "Rice", remoteId = "rice")) }
        val wrong = runCatching { run { household.join("ZZZZ-9999") } }.exceptionOrNull()
        assertEquals("No household has that code. Check it and try again.", wrong?.message)
        assertNull(household.code.value)

        // Creating shares what is already on the phone.
        run { household.create() }
        val code = household.code.value!!
        assertTrue(otherReads("$code/items/rice")!!.contains("Rice"))

        // Another phone's item, change and schedule arrive here.
        otherWrites("$code/items/eggs", "name", """{"stringValue":"Eggs"}""")
        otherWrites("$code/items/eggs", "quantity", """{"integerValue":"12"}""")
        waitFor("Eggs to arrive") { dao.itemsNow().any { it.name == "Eggs" && it.quantity == 12 } }
        otherWrites(code, "nextCleanup", """{"integerValue":"20001"}""")
        waitFor("the schedule to arrive") { SettingsStore.get(context).settings.value.nextCleanup == 20_001L }

        // Changes here reach the other phone, and deletions travel both ways.
        run { household.save(dao.itemsNow().first { it.name == "Eggs" }.copy(name = "Duck eggs")) }
        waitFor("the edit to be sent") { otherReads("$code/items/eggs")!!.contains("Duck eggs") }
        otherDeletes("$code/items/rice")
        waitFor("Rice to go") { dao.itemsNow().none { it.name == "Rice" } }
        run { household.delete(dao.itemsNow().first { it.name == "Duck eggs" }) }
        waitFor("the deletion to be sent") { otherReads("$code/items/eggs") == null }

        // Leaving keeps a copy but stops sharing. Rejoining does not overwrite newer data.
        run { household.save(Item(name = "Tea", remoteId = "tea")) }
        waitFor("Tea to be sent") { otherReads("$code/items/tea") != null }
        run { household.leave() }
        assertNull(household.code.value)
        assertNull(household.problem.value)
        run { household.save(dao.itemsNow().single().copy(name = "Old tea")) }
        run { household.save(Item(name = "Jam", remoteId = "jam")) }
        assertNull(otherReads("$code/items/jam"))
        run { household.join(displayCode(code).lowercase()) }
        waitFor("both pantries to merge") { dao.itemsNow().map { it.name }.sorted() == listOf("Jam", "Tea") }
        assertTrue(otherReads("$code/items/jam") != null)
        run { household.refresh() }
        assertEquals(2, run { dao.itemsNow() }.size)
    }
}
