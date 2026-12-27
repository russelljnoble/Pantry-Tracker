package app.pantrytracker

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.work.Configuration
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.pantrytracker.data.PantryDatabase
import com.google.firebase.FirebaseApp
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

private const val CHANNEL = "reminders"

data class Settings(
    val soonDays: Int = 3,
    val reminderMinute: Int = 9 * 60,
    val nextCleanup: Long? = null,
    val cleanupEveryDays: Int = 7,
)

class SettingsStore private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private fun load() = Settings(
        soonDays = prefs.getInt("soonDays", 3),
        reminderMinute = prefs.getInt("reminderMinute", 9 * 60),
        nextCleanup = prefs.getLong("nextCleanup", -1).takeIf { it >= 0 },
        cleanupEveryDays = prefs.getInt("cleanupEveryDays", 7),
    )

    private val state = MutableStateFlow(load())
    val settings: StateFlow<Settings> = state

    fun save(settings: Settings) {
        prefs.edit {
            putInt("soonDays", settings.soonDays)
            putInt("reminderMinute", settings.reminderMinute)
            putLong("nextCleanup", settings.nextCleanup ?: -1)
            putInt("cleanupEveryDays", settings.cleanupEveryDays)
        }
        state.value = settings
    }

    var lastChecked: Long
        get() = prefs.getLong("lastChecked", LocalDate.now().toEpochDay() - 1)
        set(value) = prefs.edit { putLong("lastChecked", value) }

    companion object {
        @Volatile private var instance: SettingsStore? = null

        fun get(context: Context): SettingsStore = instance ?: synchronized(this) {
            instance ?: SettingsStore(context.applicationContext).also { instance = it }
        }
    }
}

class PantryApp : Application(), Configuration.Provider {
    // WorkManager starts on first use; its automatic start-up is removed in the manifest.
    override val workManagerConfiguration get() = Configuration.Builder().build()

    override fun onCreate() {
        super.onCreate()
        // Does nothing if Firebase has already started, or if this build has no Firebase project.
        FirebaseApp.initializeApp(this)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                CHANNEL, "Expiry and clean-up reminders", NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        scheduleReminders(this, SettingsStore.get(this).settings.value.reminderMinute, replace = false)
    }
}

/** Checks once a day, at about the chosen time. Android may delay it to save battery. */
fun scheduleReminders(context: Context, minuteOfDay: Int, replace: Boolean) {
    val now = LocalDateTime.now()
    var first = now.toLocalDate().atTime(LocalTime.of(minuteOfDay / 60, minuteOfDay % 60))
    if (!first.isAfter(now)) first = first.plusDays(1)
    val request = PeriodicWorkRequestBuilder<ReminderWorker>(24, TimeUnit.HOURS)
        .setInitialDelay(Duration.between(now, first).toMillis(), TimeUnit.MILLISECONDS)
        .build()
    WorkManager.getInstance(context).enqueueUniquePeriodicWork(
        "daily-reminder",
        if (replace) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.KEEP,
        request,
    )
}

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        // Pick up what the rest of the household changed since the app was last open.
        Household.get(applicationContext).refresh()
        val store = SettingsStore.get(applicationContext)
        val settings = store.settings.value
        val today = LocalDate.now().toEpochDay()
        val items = PantryDatabase.get(applicationContext).dao().itemsNow()
        val text = reminderText(items, today, store.lastChecked, settings.soonDays, settings.nextCleanup)
        if (text != null) notify(text)
        store.lastChecked = today
        return Result.success()
    }

    private fun notify(text: String) {
        val context = applicationContext
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) return
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        NotificationManagerCompat.from(context).notify(
            1,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_jar)
                .setContentTitle("Pantry Tracker")
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }
}
