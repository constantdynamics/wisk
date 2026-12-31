package nl.constantdynamics.wisk

import android.Manifest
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
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZonedDateTime

/** "Zin in een feitje?", once a day at a time somebody chose, and only when nothing was read that day. */
object Reminder {
    private const val WORK = "herinnering"
    private const val CHANNEL = "herinnering"

    fun set(context: Context, minutes: Int?) {
        val work = WorkManager.getInstance(context)
        if (minutes == null) work.cancelUniqueWork(WORK) else work.enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, request(minutes))
    }

    private fun request(minutes: Int) = OneTimeWorkRequestBuilder<ReminderWork>().setInitialDelay(wait(ZonedDateTime.now(), minutes)).build()

    /** Until the next time it is that late; a day of 23 or 25 hours is taken into account. */
    internal fun wait(now: ZonedDateTime, minutes: Int): Duration {
        val time = LocalTime.of(minutes / 60, minutes % 60)
        val today = now.with(time)
        return Duration.between(now, if (today.isAfter(now.plusMinutes(1))) today else now.plusDays(1).with(time))
    }

    class ReminderWork(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            val app = applicationContext as WiskApp
            val minutes = app.settings.flow.first().reminder ?: return Result.success()
            val midnight = ZonedDateTime.now().toLocalDate().atStartOfDay(ZonedDateTime.now().zone).toInstant()
            if (!app.store.usedSince(midnight)) show(applicationContext)
            WorkManager.getInstance(applicationContext).enqueueUniqueWork(WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, request(minutes))
            return Result.success()
        }
    }

    fun allowed(context: Context) =
        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun show(context: Context) {
        if (!allowed(context)) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Dagelijkse herinnering", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_wisk).setContentTitle("Zin in een feitje?").setContentText("Er staat er een voor je klaar.")
            .setContentIntent(open).setAutoCancel(true).build()
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(context).notify(1, n)
    }
}
