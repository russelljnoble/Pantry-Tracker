package app.pantrytracker

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.pantrytracker.data.Item
import app.pantrytracker.data.LOCATIONS
import app.pantrytracker.data.OpenDays
import app.pantrytracker.data.Outcome
import app.pantrytracker.data.PantryDatabase
import app.pantrytracker.data.Product
import app.pantrytracker.data.ProductLookup
import app.pantrytracker.data.Remembered
import app.pantrytracker.data.ShoppingEntry
import app.pantrytracker.data.parseTags
import java.io.IOException
import java.time.LocalDate
import java.util.UUID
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
        chosen += setOf(Field.CATEGORY, Field.LOCATION)
        fillProduce()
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
        start = item
        chosen.clear()
        if (item.location != LOCATIONS.first()) chosen += Field.LOCATION
        if (item.expiryDay != null && !item.estimated) chosen += Field.DATE
    }

    private enum class Field { CATEGORY, LOCATION, DATE }

    /** The form as it was opened, and what has been chosen since. The rest may be filled in from the name. */
    private var start = Item()
    private val chosen = mutableSetOf<Field>()

    fun typeName(name: String) { draft = draft.copy(name = name); fillProduce() }
    fun chooseCategory(category: String) { chosen += Field.CATEGORY; draft = draft.copy(category = category) }
    fun chooseLocation(location: String) { chosen += Field.LOCATION; draft = draft.copy(location = location); fillProduce() }

    /** Fills in details for fresh produce, and takes them back if the name turns into something else. */
    private fun fillProduce() {
        if (draft.id != 0L) return
        val found = findProduce(draft.name)
        var form = draft
        if (Field.CATEGORY !in chosen) form = form.copy(category = if (found != null) "Fruit & veg" else start.category)
        if (Field.LOCATION !in chosen) form = form.copy(location = found?.home ?: start.location)
        if (Field.DATE !in chosen) {
            form = form.copy(expiryDay = found?.let { today() + it.days(form.location) }, estimated = found != null)
        }
        draft = form
    }

    private fun today() = LocalDate.now().toEpochDay()

    /** Whose date the camera is reading: an item being put away, or null for the form. */
    var dateFor: String? = null

    fun setDate(id: String?, day: Long?) {
        fun Item.dated() = if (day == expiryDay) this else copy(expiryDay = day, estimated = false)
        if (id == null) {
            if (day == null || day != draft.expiryDay) chosen += Field.DATE
            draft = draft.dated()
        } else puttingAway = puttingAway.map { if (it.remoteId == id) it.dated() else it }
    }

    val shopping = dao.shopping().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val shoppingProblem = household.shoppingProblem

    fun addToShopping(typed: String) {
        val (name, quantity) = parseShopping(typed)
        val category = remembered.value.firstOrNull { it.nameKey == name.lowercase() }?.category
            ?: if (findProduce(name) != null) "Fruit & veg" else "Other"
        addToShopping(ShoppingEntry(name, category, quantity))
    }

    fun addToShopping(entry: ShoppingEntry) { viewModelScope.launch { household.addShopping(entry) } }
    fun saveShopping(entry: ShoppingEntry) { viewModelScope.launch { household.saveShopping(entry) } }
    fun tick(entry: ShoppingEntry, ticked: Boolean) = saveShopping(entry.copy(ticked = ticked))
    fun removeFromShopping(entry: ShoppingEntry) { viewModelScope.launch { household.deleteShopping(entry.id) } }

    /** Bought items on their way to the pantry. */
    var puttingAway by mutableStateOf(emptyList<Item>())
        private set

    fun startPuttingAway(bought: List<ShoppingEntry>) {
        puttingAway = bought.map { it.toItem(remembered.value, today()) }
    }

    fun relocate(item: Item, location: String) {
        val moved = item.copy(
            location = location,
            expiryDay = if (item.estimated) findProduce(item.name)?.let { today() + it.days(location) } else item.expiryDay,
        )
        puttingAway = puttingAway.map { if (it.remoteId == item.remoteId) moved else it }
    }

    fun finishPuttingAway() {
        val items = puttingAway
        viewModelScope.launch { items.forEach { household.putAway(it) } }
    }

    /** How long this keeps once opened: as chosen last time, or what is typical. */
    suspend fun openDays(item: Item): Int =
        dao.openDays(item.name.trim().lowercase()) ?: typicalOpenDays(item.name, item.category)

    /** Opens one of [item], and returns it for [undoOpen]. */
    fun open(item: Item, days: Int, location: String): Item {
        val id = if (item.quantity > 1) UUID.randomUUID().toString() else item.remoteId
        val opened = item.opened(today(), days, location, id)
        viewModelScope.launch {
            dao.upsert(OpenDays(item.name.trim().lowercase(), days))
            household.open(item, opened)
        }
        return opened
    }

    fun undoOpen(item: Item, opened: Item) { viewModelScope.launch { household.undoOpen(item, opened) } }

    /** Looks up [barcode] and fills the gaps in [form]. */
    fun addFromBarcode(barcode: String, form: Item = Item()) {
        val before = if (form === draft) chosen.toSet() else emptySet()
        edit(form.copy(barcode = barcode))
        chosen += before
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
                    if (product.category != "Other") chosen += Field.CATEGORY
                    fillProduce()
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
        val item = tidyDraft()
        viewModelScope.launch {
            household.save(item)
            item.barcode?.let { dao.save(Product(it, item.name, item.brand, item.category)) }
        }
    }

    /** The form as it would be saved. */
    fun tidyDraft() = draft.copy(
        name = draft.name.trim(),
        brand = draft.brand.trim(),
        tags = parseTags(draft.tags).joinToString(", "),
    )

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
