package app.pantrytracker

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import java.io.File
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
class AppSmokeTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()

    private fun waitFor(text: String) = app.waitUntil(10_000) {
        app.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun screenshot(name: String) {
        app.waitForIdle()
        app.runOnUiThread {
            val view = app.activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            val file = File("build/screenshots/$name.png").apply { parentFile!!.mkdirs() }
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun addRemoveUndoAndSchedule() {
        waitFor("Nothing here yet")
        app.onNodeWithText("Add by hand").performClick()
        app.onNode(hasSetTextAction() and hasText("Name")).performTextInput("Full cream milk")
        app.onNodeWithText("Fridge").performScrollTo().performClick()
        app.onNodeWithText("Dairy & eggs").performScrollTo().performClick()
        app.onNodeWithText("Choose a date").performScrollTo().performClick()
        app.onNodeWithText("OK").performClick() // Defaults to today.
        screenshot("edit")
        app.onNode(hasSetTextAction() and hasText("Tags")).performScrollTo().performTextInput("Breakfast")
        app.onNodeWithText("Save").performScrollTo().performClick()

        waitFor("Expires today")
        waitFor("#breakfast")
        screenshot("items")
        app.onNodeWithContentDescription("Remove Full cream milk").performClick()
        waitFor("Nothing here yet")
        app.onNodeWithText("Undo").performClick()
        waitFor("Expires today")

        app.onNodeWithText("Clean-up").performClick()
        waitFor("To check (1)")
        app.onNodeWithText("Schedule a clean-up").performClick()
        app.onNodeWithText("OK").performClick()
        waitFor("Clean-up is due today")
        screenshot("cleanup")
        app.onNodeWithText("Finish clean-up").performClick()
        waitFor("Next clean-up:")

        // Sharing is offered only in builds that have a Firebase project.
        app.onNodeWithText("Household").performClick()
        waitFor(if (Household.get(app.activity).available) "Create a household" else "isn't set up in this build")
        screenshot("household")
    }
}
