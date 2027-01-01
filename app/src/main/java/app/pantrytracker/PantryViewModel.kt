package app.pantrytracker

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.pantrytracker.data.Item
import app.pantrytracker.data.Outcome
import app.pantrytracker.data.PantryDatabase
import app.pantrytracker.data.Product
import app.pantrytracker.data.ProductLookup
import app.pantrytracker.data.Remembered
import app.pantrytracker.data.parseTags
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PantryViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = PantryDatabase.get(app).dao()
    private val store = SettingsStore.get(app)
    private val household = Household.get(app)
    private var lookup: Job? = null

    /** Null until the database has been read. */
    val items = dao.items().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Everything added before, for suggestions while typing a name. */
    val remembered = dao.remembered().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** What was used and discarded in the last six months. */
    val outcomes = dao.outcomes(historyStart(LocalDate.now()))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val historyProblem = household.historyProblem

    /** Fills the form from an earlier item. Expiry, quantity and notes belong to the new one. */
    fun fillFrom(known: Remembered) {
        draft = draft.copy(
            name = known.name, brand = known.brand, location = known.location,
            category = known.category, tags = known.tags,
        )
    }

    var settings by mutableStateOf(store.settings.value)
        private set

    init { viewModelScope.launch { store.settings.collect { settings = it } } }

    val householdAvailable get() = household.available
    val householdCode = household.code
    val householdProblem = household.problem
    var householdBusy by mutableStateOf(false)
        private set
    var householdError by mutableStateOf<String?>(null)
        private set

    fun createHousehold() = householdAction { household.create() }
    fun joinHousehold(code: String) = householdAction { household.join(code) }
    fun leaveHousehold() = householdAction { household.leave() }

    private fun householdAction(action: suspend () -> Unit) {
        if (householdBusy) return
        householdBusy = true
        householdError = null
        viewModelScope.launch {
            try {
                action()
            } catch (e: HouseholdException) {
                householdError = e.message
            }
            householdBusy = false
        }
    }

    /** Set when the widget opened the app, until a screen has acted on it. */
    var widgetTap by mutableStateOf<WidgetTap?>(null)

    /** The item in the add/edit form. */
    var draft by mutableStateOf(Item())
    var lookingUp by mutableStateOf(false)
        private set
    var lookupMessage by mutableStateOf<String?>(null)
        private set

    fun edit(item: Item) {
        lookup?.cancel()
        lookingUp = false
        lookupMessage = null
        draft = item
    }

    /** Looks up [barcode] and fills the gaps in [form]. */
    fun addFromBarcode(barcode: String, form: Item = Item()) {
        edit(form.copy(barcode = barcode))
        lookingUp = true
        lookup = viewModelScope.launch {
            try {
                val product = dao.product(barcode) ?: ProductLookup.find(barcode)
                if (product == null) {
                    lookupMessage = "Barcode $barcode isn't in the database. Enter the name once " +
                        "and it will be remembered."
                } else {
                    // Keep anything typed while the lookup was running.
                    draft = draft.copy(
                        name = draft.name.ifBlank { product.name },
                        brand = draft.brand.ifBlank { product.brand },
                        category = if (draft.category == "Other") product.category else draft.category,
                    )
                }
            } catch (e: IOException) {
                lookupMessage = "Couldn't reach the product database. You can enter the details yourself."
            }
            lookingUp = false
        }
    }

    fun saveDraft() {
        lookup?.cancel()
        lookingUp = false
        val item = draft.copy(
            name = draft.name.trim(),
            brand = draft.brand.trim(),
            tags = parseTags(draft.tags).joinToString(", "),
        )
        viewModelScope.launch {
            household.save(item)
            item.barcode?.let { dao.save(Product(it, item.name, item.brand, item.category)) }
        }
    }

    fun delete(item: Item) { viewModelScope.launch { household.delete(item) } }
    fun finish(item: Item, outcome: Outcome) { viewModelScope.launch { household.finish(item, outcome) } }
    fun undoFinish(item: Item, outcome: Outcome) { viewModelScope.launch { household.undoFinish(item, outcome) } }
    fun restore(item: Item) { viewModelScope.launch { household.save(item) } }

    fun update(new: Settings) {
        val timeChanged = new.reminderMinute != settings.reminderMinute
        val scheduleChanged = new.nextCleanup != settings.nextCleanup ||
            new.cleanupEveryDays != settings.cleanupEveryDays
        settings = new
        store.save(new)
        if (scheduleChanged) household.saveSchedule(new)
        if (timeChanged) scheduleReminders(getApplication(), new.reminderMinute, replace = true)
    }

    fun finishCleanup() =
        update(settings.copy(nextCleanup = LocalDate.now().toEpochDay() + settings.cleanupEveryDays))
}
