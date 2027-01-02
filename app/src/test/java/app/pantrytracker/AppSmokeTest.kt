package app.pantrytracker

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import app.pantrytracker.ui.DateFound
import app.pantrytracker.ui.PantryTheme
import android.view.inspector.WindowInspector
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import app.pantrytracker.data.Item
import app.pantrytracker.data.Outcome
import app.pantrytracker.data.PantryDatabase
import app.pantrytracker.ui.formatDay
import app.pantrytracker.ui.wheelDate
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Drives the real app: add an item, remove it, undo, and schedule a clean-up. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
open class AppSmokeTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()

    protected open val suffix = ""

    private fun waitFor(text: String) = app.waitUntil(10_000) {
        app.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun screenshot(name: String) {
        app.waitForIdle()
        app.runOnUiThread {
            val view = WindowInspector.getGlobalWindowViews().last() // The dialog, if one is open.
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            val file = File("build/screenshots/$name$suffix.png").apply { parentFile!!.mkdirs() }
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun addRemoveUndoAndSchedule() {
        waitFor("Nothing here yet")
        app.onNodeWithContentDescription("Add food").performClick()
        app.onNode(hasSetTextAction() and hasText("Name")).performTextInput("Full cream milk")
        app.onNodeWithText("Where it lives").performScrollTo().performClick()
        app.onNodeWithText("Fridge").performClick()
        app.onNodeWithText("Category").performScrollTo().performClick()
        app.onNodeWithText("Dairy & eggs").performClick()
        // Wheels in the form, then the calendar and its own wheels, then the form's wheels again.
        val now = LocalDate.now()
        val nextYear = formatDay(wheelDate(now.year + 1, now.monthValue, now.dayOfMonth).toEpochDay())
        app.onNodeWithText("Choose a date").performScrollTo().performClick()
        app.onNodeWithText("${now.year + 1}").performScrollTo().performClick()
        waitFor(nextYear)
        app.onNodeWithContentDescription("Use calendar").performScrollTo().performClick()
        screenshot("calendar")
        app.onNodeWithContentDescription("Use scroll wheels").performClick()
        app.onNode(hasText("${now.year}") and hasAnyAncestor(isDialog())).performClick()
        app.waitForIdle()
        screenshot("wheels")
        app.onNodeWithText("OK").performClick()
        waitFor(formatDay(now.toEpochDay()))
        app.onNodeWithText("${now.year + 1}").performScrollTo().performClick()
        waitFor(nextYear)
        app.onNodeWithText("${now.year}").performScrollTo().performClick()
        waitFor(formatDay(now.toEpochDay()))
        screenshot("edit")
        // Without permission, the date camera explains itself, and closing it returns to the form.
        app.onNodeWithContentDescription("Read date with camera").performScrollTo().performClick()
        waitFor("Allow camera")
        screenshot("date-permission")
        app.onNodeWithContentDescription("Back").performClick()
        waitFor("Full cream milk")
        app.onNode(hasSetTextAction() and hasText("Tags")).performScrollTo().performTextInput("Breakfast")
        app.onNodeWithText("Save").performClick()

        waitFor("Expires today")
        waitFor("#breakfast")
        screenshot("items")
        app.onNodeWithContentDescription("Remove Full cream milk").performClick()
        waitFor("What happened to Full cream milk?")
        screenshot("delete")
        app.onNodeWithText("Cancel").performClick()
        app.onNodeWithText("Full cream milk").assertExists()
        app.onNodeWithContentDescription("Remove Full cream milk").performClick()
        app.onNodeWithText("Delete").performClick()
        waitFor("Nothing here yet")
        app.onNodeWithText("Undo").performClick()
        waitFor("Expires today")

        // Using it up removes it and counts it; undoing takes back both.
        val dao = PantryDatabase.get(app.activity).dao()
        fun counted() = runBlocking { dao.outcomes(0).first().sumOf { it.quantity } }
        app.onNodeWithContentDescription("Remove Full cream milk").performClick()
        app.onNodeWithText("Used").performClick()
        waitFor("Nothing here yet")
        assertEquals(1, counted())
        app.onNodeWithText("Undo").performClick()
        waitFor("Expires today")
        assertEquals(0, counted())

        // Opening it shortens nothing here, as it expires today, but marks it. Undo takes that back.
        app.onNodeWithContentDescription("Remove Full cream milk").performClick()
        app.onNodeWithText("Just opened").performClick()
        waitFor("New expiry date")
        screenshot("open")
        app.onNodeWithText("Mark as opened").performClick()
        waitFor("fridge, opened")
        app.onNodeWithText("Full cream milk").performClick()
        waitFor("Edit item")
        app.onNodeWithText("Opened ${formatDay(now.toEpochDay())}").performScrollTo()
        screenshot("edit-opened")
        app.onNodeWithText("Undo").performClick()
        app.onNodeWithText("Not opened").assertExists()
        app.onNodeWithText("Save").performClick()
        app.waitUntil(10_000) { runBlocking { dao.itemsNow().single().openedDay == null } }

        // Produce gets an estimate, which follows the name and the location until a date is chosen.
        app.onNodeWithContentDescription("Add food").performClick()
        app.onNode(hasSetTextAction() and hasText("Name")).performTextInput("Banana")
        waitFor("Expiry date (estimate)")
        waitFor("Fruit & veg")
        waitFor(formatDay(now.plusDays(5).toEpochDay()))
        screenshot("estimate")
        app.onNode(hasSetTextAction() and hasText("Banana")).performTextInput(" bread")
        app.onAllNodesWithText("Banana bread").assertCountEquals(1)
        app.onNodeWithText("Choose a date").assertExists()
        app.onAllNodesWithText("Fruit & veg").assertCountEquals(0)
        app.onNodeWithText("Cancel").performClick()
        waitFor("Expires today")

        // Typing a repeat item suggests it from the third letter, and fills in its details.
        app.onNodeWithContentDescription("Add food").performClick()
        val name = app.onNode(hasSetTextAction() and hasText("Name"))
        name.performTextInput("mi")
        app.waitForIdle()
        app.onAllNodesWithText("Added before").assertCountEquals(0)
        app.onNode(hasSetTextAction() and hasText("mi")).performTextInput("l")
        waitFor("Added before")
        screenshot("suggestions")
        app.onNodeWithText("Full cream milk").performClick()
        app.onAllNodesWithText("Added before").assertCountEquals(0)
        app.onNode(hasSetTextAction() and hasText("breakfast")).assertExists()
        app.onNodeWithText("Choose a date").assertExists() // The old date is not reused.
        app.onNodeWithText("Cancel").performClick()
        waitFor("Expires today")

        // More items, for the screenshots.
        val today = LocalDate.now().toEpochDay()
        runBlocking {
            val household = Household.get(app.activity)
            household.save(Item(name = "Free range eggs", location = "Fridge", category = "Dairy & eggs", quantity = 6, expiryDay = today - 2))
            household.save(Item(name = "Diced tomatoes", category = "Canned & jarred", quantity = 3, expiryDay = today + 400, tags = "dinner"))
            household.save(Item(name = "Sea salt", category = "Sauces & spices"))
        }
        waitFor("Sea salt")
        screenshot("list")
        // Some of several: the rest stay.
        app.onNodeWithContentDescription("Remove Free range eggs").performClick()
        app.onNodeWithContentDescription("One more").performClick()
        screenshot("remove-some")
        app.onNodeWithText("Discarded").performClick()
        waitFor("Free range eggs × 4")
        waitFor("2 × Free range eggs marked as discarded")
        app.onNodeWithContentDescription("Remove Diced tomatoes").performClick()
        app.onNodeWithText("All 3").performClick()
        app.onNodeWithText("Used").performClick()
        app.waitUntil(10_000) { runBlocking { dao.itemsNow().none { it.name == "Diced tomatoes" } } }
        waitFor("3 × Diced tomatoes marked as used")
        app.onNodeWithText("Undo").performClick()
        waitFor("Diced tomatoes × 3")
        assertEquals(2, counted())
        runBlocking { dao.upsert(Outcome("Sourdough", "Bakery", true, 7, today)) }
        app.onNodeWithText("Good for now").performClick()
        app.onAllNodesWithText("Diced tomatoes", substring = true).assertCountEquals(0)
        screenshot("collapsed")
        app.onNodeWithContentDescription("Search").performClick()
        app.onNode(hasSetTextAction()).performTextInput("tomato") // Searching looks inside.
        waitFor("Diced tomatoes")
        screenshot("search")
        app.onNodeWithContentDescription("Close search").performClick()
        app.onAllNodesWithText("Diced tomatoes", substring = true).assertCountEquals(0)

        app.onNodeWithContentDescription("Appearance").performClick()
        waitFor("Light mode colours")
        app.onAllNodesWithText("Berry")[0].performClick()
        app.onAllNodesWithText("Ocean")[1].performScrollTo().performClick()
        app.onNodeWithText("Classic").performScrollTo().performClick()
        val look = AppearanceStore.get(app.activity).appearance
        assertEquals(listOf(Palette.BERRY, Palette.OCEAN), listOf(look.value.lightPalette, look.value.darkPalette))
        screenshot("appearance")
        app.onNodeWithText("Match the app's colours").performScrollTo().performClick()
        app.onNodeWithText("Orange").performScrollTo().performClick()
        app.onNodeWithText("Scan a barcode").performScrollTo().performClick()
        screenshot("appearance-widget")
        app.onNodeWithContentDescription("Back").performClick()
        waitFor("Sea salt")
        screenshot("list-restyled")
        runBlocking {
            dao.itemsNow().filter { it.name != "Full cream milk" }.forEach { dao.delete(it.remoteId) }
        }

        // Using up the last of something can put it on the list.
        app.onNodeWithContentDescription("Remove Full cream milk").performClick()
        app.onNodeWithText("Add to shopping list").performClick()
        screenshot("remove-and-buy")
        app.onNodeWithText("Used").performClick()
        waitFor("Nothing here yet")
        app.onNodeWithText("Shopping").performClick()
        waitFor("Full cream milk")
        for (typed in listOf("Bananas", "Rice x 2")) {
            app.onNodeWithContentDescription("Add to the list").performClick()
            app.waitForIdle()
            app.onNode(hasSetTextAction()).performTextInput(typed)
            app.onNodeWithContentDescription("Add to list").performClick()
        }
        waitFor("Rice × 2")
        waitFor("3 to buy")
        app.onNodeWithText("Full cream milk").performClick()
        app.onNodeWithText("Bananas").performClick()
        waitFor("In the trolley")
        waitFor("1 to buy")
        screenshot("shopping")
        app.onNodeWithText("Put away 2").performScrollTo().performClick()
        waitFor("Add the dates you know")
        waitFor("Expiry date (estimate)")
        screenshot("put-away")
        app.onNodeWithText("Choose a date").performScrollTo().performClick() // Milk, for today.
        app.onNode(hasText("Put away") and hasClickAction()).performClick()
        app.waitUntil(10_000) {
            app.onAllNodesWithText("1 to buy").fetchSemanticsNodes().isNotEmpty() &&
                app.onAllNodesWithText("In the trolley").fetchSemanticsNodes().isEmpty()
        }
        assertEquals(listOf("Rice"), runBlocking { dao.shoppingNow().map { it.name } })
        app.onNodeWithText("Items").performClick()
        waitFor("Expires today, fridge")
        app.onNodeWithText("Good for now").performClick() // Collapsed earlier.
        waitFor("Expires in 5 days (estimate), pantry")
        runBlocking { dao.itemsNow().filter { it.name == "Bananas" }.forEach { dao.delete(it.remoteId) } }

        // The widget opens an empty form.
        app.runOnUiThread { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(app.activity, Intent(ACTION_ADD)) }
        waitFor("Add item")
        app.onNodeWithText("Cancel").performClick()

        app.onNodeWithText("Clean-up").performClick()
        waitFor("To check")
        app.onNodeWithText("Schedule a clean-up").performClick()
        app.onNodeWithText("OK").performClick()
        waitFor("Clean-up is due today")
        screenshot("cleanup")
        waitFor("This month: 8 used, 2 discarded")
        app.onNodeWithText("Used and discarded").performScrollTo().performClick()
        waitFor("Thrown out most")
        waitFor("80%")
        screenshot("history")
        app.onNodeWithContentDescription("Back").performClick()
        app.onNodeWithText("Finish clean-up").performClick()
        waitFor("Next clean-up:")

        // Sharing is offered only in builds that have a Firebase project.
        app.onNodeWithText("Household").performClick()
        waitFor(if (File("google-services.json").exists()) "Create a household" else "isn't set up in this build")
        screenshot("household")

        var used = 0
        app.runOnUiThread {
            app.activity.setContent {
                PantryTheme {
                    Column { DateFound(DateReading(today + 14, "JAN 2027", "Only a month was printed, so this is its last day."), today, { used++ }, {}) }
                }
            }
        }
        waitFor("Expires in 14 days")
        assertEquals(0, used) // Reading a date is not enough: it has to be accepted.
        screenshot("date-found")
        app.onNodeWithText("Use this date").performClick()
        assertEquals(1, used)
    }
}

@Config(qualifiers = "+night")
class AppSmokeDarkTest : AppSmokeTest() {
    override val suffix = "-dark"
}
