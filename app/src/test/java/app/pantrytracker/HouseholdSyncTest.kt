package app.pantrytracker

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import app.pantrytracker.data.Item
import app.pantrytracker.data.Outcome
import app.pantrytracker.data.PantryDatabase
import app.pantrytracker.data.ShoppingEntry
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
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

    private fun publishRules(rules: String) {
        val http = URI("http://$emulator/emulator/v1/projects/demo-pantry:securityRules").toURL().openConnection() as HttpURLConnection
        http.requestMethod = "PUT"
        http.setRequestProperty("Content-Type", "application/json")
        http.doOutput = true
        val file = JSONObject().put("name", "firestore.rules").put("content", rules)
        val body = JSONObject().put("rules", JSONObject().put("files", JSONArray().put(file)))
        http.outputStream.use { it.write(body.toString().toByteArray()) }
        assertEquals(200, http.responseCode)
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
        // Start with the rules from before there was a history.
        val rules = File("../firestore.rules").readText()
        val historyRules = rules.substring(rules.indexOf("      // What was used"), rules.lastIndexOf("    }\n  }\n}"))
        publishRules(rules.replace(historyRules, "").replace(", 'openedDay', 'sealedExpiryDay', 'estimated'", ""))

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

        // Without the history rules, items still sync, and the history waits on this phone.
        waitFor("the history to be refused") { household.historyProblem.value != null }
        val day = LocalDate.now().toEpochDay()
        fun used(id: String, quantity: Int = 1) = Outcome("Oats", "Other", true, quantity, day, id)
        run { household.save(Item(name = "Oats", quantity = 3, remoteId = "oats")) }
        run { household.finish(dao.itemsNow().single(), used("first")) }
        waitFor("the quantity to be sent") { otherReads("$code/items/oats")?.contains("\"integerValue\": \"2\"") == true }
        assertNull(household.problem.value)
        assertNull(otherReads("$code/history/first"))

        // Nor are opened items lost: the household gets what it accepts, and this phone keeps the rest.
        waitFor("the shopping list to be refused") { household.shoppingProblem.value != null }
        run { household.addShopping(ShoppingEntry("Bread", "Bakery", id = "bread")) }
        val milk = Item(name = "Milk", expiryDay = day + 30, remoteId = "milk")
        run { household.save(milk) }
        run { household.open(milk, milk.opened(day, 7, "Fridge", "milk")) }
        waitFor("the opened date to be sent") { otherReads("$code/items/milk")?.contains("${day + 7}") == true }
        waitFor("the opened milk to settle") { dao.itemsNow().single { it.name == "Milk" }.openedDay == day }
        assertTrue("openedDay" !in otherReads("$code/items/milk")!!)

        // Once the rules are published, it is sent on reopening, and travels both ways.
        publishRules(rules)
        household.startSync()
        waitFor("the history to be sent") { otherReads("$code/history/first") != null }
        waitFor("the opened day to be sent") { otherReads("$code/items/milk")!!.contains("openedDay") }
        waitFor("the list to be sent") { otherReads("$code/shopping/bread") != null }
        otherWrites("$code/shopping/bread", "ticked", """{"booleanValue":true}""")
        waitFor("the tick to arrive") { dao.shoppingNow().single().ticked }
        run { household.addShopping(ShoppingEntry("bread ", "Other")) } // Back on the list, not on it twice.
        waitFor("the tick to be taken off") { otherReads("$code/shopping/bread")!!.contains("\"booleanValue\": false") }
        assertEquals(1, run { dao.shoppingNow() }.size)
        run { household.putAway(Item(name = "Bread", remoteId = "bread")) }
        waitFor("Bread to be put away") { otherReads("$code/shopping/bread") == null && otherReads("$code/items/bread") != null }
        run { dao.itemsNow().filter { it.name != "Oats" }.forEach { household.delete(it) } }
        waitFor("the problem to clear") { household.historyProblem.value == null }
        waitFor("the history to be confirmed") { dao.unsharedOutcomes().isEmpty() }
        val fields = """{"name":{"stringValue":"Ham"},"category":{"stringValue":"Other"},"used":{"booleanValue":false},""" +
            """"quantity":{"integerValue":"2"},"day":{"integerValue":"$day"}}"""
        commit("""{"update":{"name":"$root/households/$code/history/ham","fields":$fields}}""")
        waitFor("Ham to arrive") { dao.outcomes(0).first().any { it.name == "Ham" && !it.used && it.quantity == 2 } }
        otherDeletes("$code/history/ham")
        waitFor("Ham to be undone") { dao.outcomes(0).first().none { it.name == "Ham" } }
        val oats = run { dao.itemsNow().single() }
        run { household.finish(oats, used("last", 2)) }
        waitFor("Oats to go") { otherReads("$code/items/oats") == null && otherReads("$code/history/last") != null }
        run { household.undoFinish(oats, used("last", 2)) }
        waitFor("Oats to return") { otherReads("$code/items/oats") != null && otherReads("$code/history/last") == null }
        run { household.delete(oats) }

        // Losing access is reported, and sync picks up again once it is back.
        publishRules(rules.replace("return request.auth != null && request.auth.uid in", "return false && request.auth.uid in"))
        otherWrites("$code/items/peas", "name", """{"stringValue":"Peas"}""") // Makes the emulator check again.
        waitFor("lost access to be reported") { household.problem.value != null }
        publishRules(rules)
        waitFor("sync to restart") { household.startSync(); household.problem.value == null }
        otherWrites("$code/items/corn", "name", """{"stringValue":"Corn"}""")
        waitFor("Corn to arrive") { dao.itemsNow().any { it.name == "Corn" } }
        run { dao.itemsNow().forEach { household.delete(it) } }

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
        assertEquals(listOf("first"), run { dao.outcomes(0).first().map { it.id } })
        run { household.refresh() }
        assertEquals(2, run { dao.itemsNow() }.size)
    }
}
