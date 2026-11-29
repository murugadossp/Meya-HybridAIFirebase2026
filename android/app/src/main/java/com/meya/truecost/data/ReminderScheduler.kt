package com.meya.truecost.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.meya.truecost.R
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

class ReminderWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val title = inputData.getString(KEY_TITLE) ?: "Meya reminder"
        val body = inputData.getString(KEY_BODY) ?: "You have an upcoming subscription date."
        val notificationId = inputData.getInt(KEY_ID, 1001)

        ReminderScheduler.ensureChannel(applicationContext)
        val notification = NotificationCompat.Builder(applicationContext, ReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()

        val canNotify = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        if (canNotify) {
            runCatching {
                NotificationManagerCompat.from(applicationContext).notify(notificationId, notification)
            }
        }
        return Result.success()
    }

    companion object {
        const val KEY_TITLE = "title"
        const val KEY_BODY = "body"
        const val KEY_ID = "id"
    }
}

object ReminderScheduler {
    const val CHANNEL_ID = "meya_reminders"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Subscription & payment reminders",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Alerts before upcoming payments and renewal cancel-by dates."
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    /**
     * Schedules notifications for upcoming dates (payments and/or cancel-by deadline), tagged by commitmentId
     * so all future reminders for a subscription can be cleanly replaced or cancelled together.
     */
    fun scheduleReminders(
        context: Context,
        commitmentId: String,
        title: String,
        items: List<Pair<LocalDate, String>>
    ) {
        ensureChannel(context)
        val wm = WorkManager.getInstance(context)
        val tag = "meya_reminder_$commitmentId"
        wm.cancelAllWorkByTag(tag)

        val today = LocalDate.now()
        val nowMs = System.currentTimeMillis()
        // Always retain cancel-by alerts first so long installment schedules never evict the renewal deadline alert.
        val distinctItems = items.distinct().filter { !it.first.isBefore(today) }
        val (cancelAlerts, paymentAlerts) = distinctItems.partition { it.second.startsWith("Cancel by ") }
        val scheduled = (cancelAlerts.sortedBy { it.first } + paymentAlerts.sortedBy { it.first }.take((60 - cancelAlerts.size).coerceAtLeast(0)))
            .sortedBy { it.first }
        scheduled.forEachIndexed { idx, (targetDate, body) ->
            val targetMs = targetDate.atTime(9, 0)
                .atZone(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
            // If a catch-up alert is for today and it's already past 9 a.m., deliver promptly (5s delay) rather than dropping it.
            val delayMs = (targetMs - nowMs).coerceAtLeast(5_000L)

            val request = OneTimeWorkRequestBuilder<ReminderWorker>()
                .addTag(tag)
                .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
                .setInputData(
                    Data.Builder()
                        .putString(ReminderWorker.KEY_TITLE, title)
                        .putString(ReminderWorker.KEY_BODY, body)
                        .putInt(ReminderWorker.KEY_ID, (commitmentId.hashCode() * 31) + idx)
                        .build()
                )
                .build()

            wm.enqueueUniqueWork(
                "${tag}_$idx",
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }

    fun cancelReminder(context: Context, commitmentId: String) {
        WorkManager.getInstance(context).cancelAllWorkByTag("meya_reminder_$commitmentId")
    }
}
