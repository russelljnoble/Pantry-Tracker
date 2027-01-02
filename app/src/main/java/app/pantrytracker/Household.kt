package app.pantrytracker

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import app.pantrytracker.data.Item
import app.pantrytracker.data.Outcome
import app.pantrytracker.data.PantryDatabase
import app.pantrytracker.data.ShoppingEntry
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import java.security.SecureRandom
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

/** Carries a message that can be shown to the user. */
class HouseholdException(message: String) : Exception(message)

// No 0/O, 1/I/L, so a code can be read aloud or copied from another screen.
private const val CODE_LETTERS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
private const val CODE_LENGTH = 8

fun newCode(): String = SecureRandom().let { random ->
    String(CharArray(CODE_LENGTH) { CODE_LETTERS[random.nextInt(CODE_LETTERS.length)] })
}

fun displayCode(code: String): String = code.chunked(4).joinToString("-")

/** Accepts a code typed with spaces, dashes or lower case; null if it can't be a code. */
fun parseCode(text: String): String? =
    text.uppercase().filter { it.isLetterOrDigit() }
        .takeIf { code -> code.length == CODE_LENGTH && code.all { it in CODE_LETTERS } }

/** The fields added in 1.8. Rules published before then refuse an item that has them. */
private fun Item.newFields() = mapOf("openedDay" to openedDay, "sealedExpiryDay" to sealedExpiryDay, "estimated" to estimated)

fun Item.toRemote(newFields: Boolean = true): Map<String, Any?> = mapOf(
    "barcode" to barcode, "name" to name, "brand" to brand, "location" to location,
    "category" to category, "tags" to tags, "quantity" to quantity, "expiryDay" to expiryDay,
    "notes" to notes,
) + if (newFields) newFields() else emptyMap()

fun itemFromRemote(id: String, data: Map<String, Any?>): Item {
    val blank = Item(remoteId = id)
    return blank.copy(
        barcode = data["barcode"] as? String,
        name = data["name"] as? String ?: "",
        brand = data["brand"] as? String ?: "",
        location = data["location"] as? String ?: blank.location,
        category = data["category"] as? String ?: blank.category,
        tags = data["tags"] as? String ?: "",
        quantity = (data["quantity"] as? Number)?.toInt() ?: 1,
        expiryDay = (data["expiryDay"] as? Number)?.toLong(),
        notes = data["notes"] as? String ?: "",
        openedDay = (data["openedDay"] as? Number)?.toLong(),
        sealedExpiryDay = (data["sealedExpiryDay"] as? Number)?.toLong(),
        estimated = data["estimated"] as? Boolean ?: false,
    )
}

/** An item sent without the newer fields keeps what this phone knows, unless its date has been changed. */
fun Item.withKnown(local: Item?): Item =
    if (local == null || local.expiryDay != expiryDay) this
    else copy(openedDay = local.openedDay, sealedExpiryDay = local.sealedExpiryDay, estimated = local.estimated)

fun ShoppingEntry.toRemote(): Map<String, Any?> =
    mapOf("name" to name, "category" to category, "quantity" to quantity, "ticked" to ticked)

fun shoppingFromRemote(id: String, data: Map<String, Any?>, shared: Boolean) = ShoppingEntry(
    name = data["name"] as? String ?: "",
    category = data["category"] as? String ?: "Other",
    quantity = (data["quantity"] as? Number)?.toInt() ?: 1,
    ticked = data["ticked"] as? Boolean ?: false,
    id = id,
    shared = shared,
)

fun Outcome.toRemote(): Map<String, Any?> =
    mapOf("name" to name, "category" to category, "used" to used, "quantity" to quantity, "day" to day)

fun outcomeFromRemote(id: String, data: Map<String, Any?>, shared: Boolean) = Outcome(
    name = data["name"] as? String ?: "",
    category = data["category"] as? String ?: "Other",
    used = data["used"] as? Boolean ?: false,
    quantity = (data["quantity"] as? Number)?.toInt() ?: 1,
    day = (data["day"] as? Number)?.toLong() ?: 0,
    id = id,
    shared = shared,
)

/**
 * Shares the pantry through Firestore. The local database stays what the app reads, so everything
 * works offline; Firestore queues changes and sends them when there is a connection.
 *
 * The household's document id is its join code. Access is enforced by firestore.rules.
 */
class Household private constructor(private val context: Context) {
    private val dao = PantryDatabase.get(context).dao()
    private val store = SettingsStore.get(context)
    private val prefs = context.getSharedPreferences("household", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var syncing: Job? = null
    private var syncingHistory: Job? = null
    private var syncingShopping: Job? = null

    private val codeState = MutableStateFlow(prefs.getString("code", null))
    val code: StateFlow<String?> = codeState

    private val problemState = MutableStateFlow<String?>(null)
    /** Why sync is not running, or null. */
    val problem: StateFlow<String?> = problemState

    private val historyProblemState = MutableStateFlow<String?>(null)
    /** Why used and discarded items are not being shared, or null. */
    val historyProblem: StateFlow<String?> = historyProblemState

    private val shoppingProblemState = MutableStateFlow<String?>(null)
    /** Why the shopping list is not being shared, or null. */
    val shoppingProblem: StateFlow<String?> = shoppingProblemState

    /** Whether the household's rules are known to be recent enough for [newFields] and the shopping list. */
    private val newRules get() = prefs.getBoolean("newRules", false)

    /** False when the app was built without a Firebase project. */
    val available: Boolean get() = FirebaseApp.getApps(context).isNotEmpty()

    private fun household(code: String) =
        FirebaseFirestore.getInstance().collection("households").document(code)
    private fun items(code: String) = household(code).collection("items")
    private fun history(code: String) = household(code).collection("history")
    private fun shopping(code: String) = household(code).collection("shopping")
    private fun send(item: Item) = shared { items(it).document(item.remoteId).set(item.toRemote(newRules)) }

    suspend fun save(item: Item) {
        dao.save(item)
        send(item)
    }

    suspend fun delete(item: Item) {
        dao.delete(item.remoteId)
        shared { items(it).document(item.remoteId).delete() }
    }

    /** Records [outcome] and takes its quantity off [item], removing the item when none is left. */
    suspend fun finish(item: Item, outcome: Outcome) {
        val left = dao.finish(item, outcome)
        // Sent separately, so that the item is still updated if the history is refused.
        if (left == null) shared { items(it).document(item.remoteId).delete() } else send(left)
        shared { history(it).document(outcome.id).set(outcome.toRemote()) }
    }

    suspend fun undoFinish(item: Item, outcome: Outcome) {
        dao.undoFinish(item, outcome)
        send(item)
        shared { history(it).document(outcome.id).delete() }
    }

    /** Opens one of [item]. When there are several, [opened] is a new item with its own id. */
    suspend fun open(item: Item, opened: Item) {
        val rest = dao.open(item, opened)
        send(opened)
        if (rest != null) send(rest)
    }

    suspend fun undoOpen(item: Item, opened: Item) {
        dao.undoOpen(item, opened)
        if (opened.remoteId != item.remoteId) shared { items(it).document(opened.remoteId).delete() }
        send(item)
    }

    suspend fun saveShopping(entry: ShoppingEntry) {
        dao.upsert(entry)
        shared { shopping(it).document(entry.id).set(entry.toRemote()) }
    }

    /** Adds [entry], unless its name is on the list already. */
    suspend fun addShopping(entry: ShoppingEntry) {
        val same = dao.shoppingNow().firstOrNull { it.name.trim().equals(entry.name.trim(), ignoreCase = true) }
        when {
            same == null -> saveShopping(entry)
            same.ticked || same.quantity < entry.quantity ->
                saveShopping(same.copy(ticked = false, quantity = maxOf(same.quantity, entry.quantity)))
        }
    }

    suspend fun deleteShopping(id: String) {
        dao.deleteShopping(id)
        shared { shopping(it).document(id).delete() }
    }

    /** [item] has the id of the shopping entry it came from. */
    suspend fun putAway(item: Item) {
        dao.putAway(item)
        send(item)
        shared { shopping(it).document(item.remoteId).delete() }
    }

    fun saveSchedule(settings: Settings) = shared { household(it).update(settings.schedule()) }

    /** Not awaited: Firestore keeps the change and retries until it is online. */
    private fun shared(write: (String) -> com.google.android.gms.tasks.Task<Void>) {
        val code = codeState.value ?: return
        if (available) write(code).addOnFailureListener { Log.w(TAG, "Change was not shared", it) }
    }

    suspend fun create() = online {
        val uid = signIn()
        val code = newCode()
        if (household(code).get(Source.SERVER).await().exists()) {
            throw HouseholdException("Something went wrong. Please try again.")
        }
        household(code).set(mapOf("members" to listOf(uid)) + store.settings.value.schedule()).await()
        enter(code, uid)
    }

    suspend fun join(text: String) = online {
        val code = parseCode(text)
            ?: throw HouseholdException("A code has 8 letters and numbers, like ABCD-2345.")
        val uid = signIn()
        if (!household(code).get(Source.SERVER).await().exists()) {
            throw HouseholdException("No household has that code. Check it and try again.")
        }
        household(code).update("members", FieldValue.arrayUnion(uid)).await()
        enter(code, uid)
    }

    /** Leaves a copy of the items on this phone. */
    suspend fun leave() = online {
        val code = codeState.value ?: return@online
        // Stop listening first: the listeners would report losing access as a problem.
        syncing?.cancelAndJoin()
        syncingHistory?.cancelAndJoin()
        syncingShopping?.cancelAndJoin()
        try {
            household(code).update("members", FieldValue.arrayRemove(signIn())).await()
        } catch (e: Exception) {
            startSync()
            throw e
        }
        prefs.edit { clear() }
        problemState.value = null
        historyProblemState.value = null
        shoppingProblemState.value = null
        codeState.value = null
        // The copy kept here belongs to this phone now, and goes along to the next household.
        dao.markOutcomesUnshared()
        dao.markShoppingUnshared()
    }

    /** Adds this phone's items to the household, without overwriting ones it already has. */
    private suspend fun enter(code: String, uid: String) {
        val existing = items(code).get(Source.SERVER).await().documents.map { it.id }.toSet()
        dao.itemsNow().filter { it.remoteId !in existing }.chunked(400).forEach { chunk ->
            val batch = FirebaseFirestore.getInstance().batch()
            chunk.forEach { batch.set(items(code).document(it.remoteId), it.toRemote(newRules)) }
            batch.commit().await()
        }
        prefs.edit { putString("code", code); putString("uid", uid) }
        codeState.value = code
        startSync()
    }

    private suspend fun signIn(): String {
        val auth = FirebaseAuth.getInstance()
        return (auth.currentUser ?: auth.signInAnonymously().await().user!!).uid
    }

    /** A phone restored from a backup has the code but a new identity, so it joins again. */
    private suspend fun ensureMember(code: String) {
        val uid = signIn()
        if (prefs.getString("uid", null) == uid) return
        household(code).update("members", FieldValue.arrayUnion(uid)).await()
        prefs.edit { putString("uid", uid) }
    }

    /** Keeps the local database up to date while the app runs. Safe to call repeatedly. */
    @Synchronized
    fun startSync() {
        val code = codeState.value ?: return
        if (!available) return
        if (syncing?.isActive != true) syncing = syncItems(code)
        if (syncingHistory?.isActive != true) syncingHistory = syncHistory(code)
        if (syncingShopping?.isActive != true) syncingShopping = syncShopping(code)
    }

    private fun syncItems(code: String) = scope.launch {
        try {
            ensureMember(code)
            problemState.value = null
            coroutineScope {
                launch { items(code).snapshots(MetadataChanges.INCLUDE).failing().collect { apply(it) } }
                launch { household(code).snapshots().failing().collect { apply(it) } }
            }
        } catch (e: FirebaseException) {
            Log.w(TAG, "Sync stopped", e)
            problemState.value = "Not syncing with the household. Check your connection, then " +
                "reopen the app. If it continues, leave and join again with the code."
        }
    }

    private fun syncHistory(code: String): Job {
        val since = historyStart(LocalDate.now())
        return syncExtra(code, "history", historyProblemState, history(code), history(code).whereGreaterThanOrEqualTo("day", since), send = {
            dao.unsharedOutcomes().associate { it.id to it.toRemote() }
        }) { snapshot, complete ->
            dao.applyHistory(
                snapshot.documents.map { outcomeFromRemote(it.id, it.data.orEmpty(), shared = !it.metadata.hasPendingWrites()) },
                since, complete,
            )
        }
    }

    private fun syncShopping(code: String) = syncExtra(code, "shopping list", shoppingProblemState, shopping(code), shopping(code), send = {
        dao.shoppingNow().filter { !it.shared }.associate { it.id to it.toRemote() }
    }) { snapshot, complete ->
        // Only the 1.8 rules allow this list, so the new item fields can be sent from now on.
        if (complete && !newRules) {
            prefs.edit { putBoolean("newRules", true) }
            dao.itemsNow().filter { it.openedDay != null || it.estimated }.forEach { send(it) }
        }
        dao.applyShopping(
            snapshot.documents.map { shoppingFromRemote(it.id, it.data.orEmpty(), shared = !it.metadata.hasPendingWrites()) },
            complete,
        )
    }

    /**
     * Syncs a list that older Firebase rules refuse, apart from [syncItems] so that items carry on.
     * [send] gives what was added before joining, or refused earlier.
     */
    private fun syncExtra(
        code: String, name: String, problem: MutableStateFlow<String?>,
        collection: CollectionReference, query: Query,
        send: suspend () -> Map<String, Map<String, Any?>>, apply: suspend (QuerySnapshot, complete: Boolean) -> Unit,
    ) = scope.launch {
        try {
            ensureMember(code)
            // Not awaited, as in [shared].
            send().forEach { (id, data) ->
                collection.document(id).set(data).addOnFailureListener { Log.w(TAG, "The $name was not shared", it) }
            }
            query.snapshots(MetadataChanges.INCLUDE).failing().collect { snapshot ->
                val complete = !snapshot.metadata.isFromCache
                if (complete) problem.value = null
                apply(snapshot, complete)
            }
        } catch (e: FirebaseException) {
            Log.w(TAG, "Syncing the $name stopped", e)
            problem.value =
                if ((e as? FirebaseFirestoreException)?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED)
                    "Only this phone's $name is shown. To share it with your household, publish the new rules in Firebase, then reopen the app."
                else "The $name isn't syncing with the household. Check your connection, then reopen the app."
        }
    }

    /** Fetches once, for the daily reminder. Falls back to what is on the phone. */
    suspend fun refresh() {
        val code = codeState.value ?: return
        if (!available) return
        try {
            withTimeout(20_000) {
                ensureMember(code)
                apply(items(code).get(Source.SERVER).await())
                apply(household(code).get(Source.SERVER).await())
            }
        } catch (e: TimeoutCancellationException) {
            Log.w(TAG, "Refresh timed out", e)
        } catch (e: FirebaseException) {
            Log.w(TAG, "Refresh failed", e)
        }
    }

    private suspend fun apply(snapshot: QuerySnapshot) {
        val local = dao.itemsNow().associateBy { it.remoteId }
        dao.applyHousehold(
            items = snapshot.documents.map { document ->
                val data = document.data.orEmpty()
                val item = itemFromRemote(document.id, data)
                if ("openedDay" in data) item else item.withKnown(local[document.id])
            },
            removed = snapshot.documentChanges
                .filter { it.type == DocumentChange.Type.REMOVED }.map { it.document.id },
            // Firestore's own cache may be missing items, so only trust the server for removals.
            complete = !snapshot.metadata.isFromCache,
        )
    }

    private fun apply(snapshot: DocumentSnapshot) {
        if (!snapshot.exists()) return
        val settings = store.settings.value
        store.save(
            settings.copy(
                nextCleanup = snapshot.getLong("nextCleanup"),
                cleanupEveryDays = snapshot.getLong("cleanupEveryDays")?.toInt() ?: settings.cleanupEveryDays,
            ),
        )
    }

    private suspend fun online(action: suspend () -> Unit) {
        if (!available) throw HouseholdException("This build doesn't have household sharing set up.")
        try {
            withTimeout(30_000) { action() }
        } catch (e: TimeoutCancellationException) {
            throw HouseholdException("That took too long. Check your connection and try again.")
        } catch (e: FirebaseException) {
            Log.w(TAG, "Household action failed", e)
            throw HouseholdException("Couldn't reach the household. Check your connection and try again.")
        }
    }

    companion object {
        private const val TAG = "Household"
        @Volatile private var instance: Household? = null

        fun get(context: Context): Household = instance ?: synchronized(this) {
            instance ?: Household(context.applicationContext).also { instance = it }
        }
    }
}

/** Firestore ends a refused listener with a cancellation, which would pass unnoticed; this throws its cause. */
private fun <T> Flow<T>.failing(): Flow<T> = catch { error ->
    throw generateSequence(error) { it.cause }.firstOrNull { it is FirebaseException } ?: error
}

/** The clean-up schedule is shared; the reminder time and warning period are per phone. */
private fun Settings.schedule(): Map<String, Any?> =
    mapOf("nextCleanup" to nextCleanup, "cleanupEveryDays" to cleanupEveryDays)
