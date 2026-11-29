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
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

class ReminderWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val commitmentId = inputData.getString(KEY_COMMITMENT_ID)
        // Re-verify persisted global and per-subscription reminder toggles before notifying or re-enqueuing.
        val persisted = runCatching { LocalStore(applicationContext).data.first() }.getOrNull()
        if (persisted != null) {
            if (!persisted.remindersEnabled) return Result.success()
            if (!commitmentId.isNullOrBlank()) {
                val sub = persisted.commitments.firstOrNull { it.id == commitmentId }
                if (sub == null || !sub.remindersOn) return Result.success()
            }
        }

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
        val deadlineIso = inputData.getString(KEY_DEADLINE_ISO)
        val deadlinePassed = deadlineIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?.isBefore(LocalDate.now()) == true

        if (canNotify && !deadlinePassed) {
            runCatching {
                NotificationManagerCompat.from(applicationContext).notify(notificationId, notification)
            }
        }

        // Self-replenish confirmed recurring renewal reminders while reminders remain enabled for this commitment.
        val intervalMonths = inputData.getInt(KEY_RENEWAL_INTERVAL_MONTHS, 0)
        val startIso = inputData.getString(KEY_START_DATE_ISO)
        val initialTermMonths = inputData.getLong(KEY_INITIAL_TERM_MONTHS, 0L)
        val cycle = inputData.getLong(KEY_CYCLE, 0L)
        val noticeDays = inputData.getInt(KEY_NOTICE_DAYS, -1)
        val noticeFromRenewal = inputData.getBoolean(KEY_NOTICE_FROM_RENEWAL, false)
        val subName = inputData.getString(KEY_SUB_NAME)
        if (!commitmentId.isNullOrBlank() && intervalMonths > 0 && !startIso.isNullOrBlank() && initialTermMonths > 0L && cycle > 0L && !subName.isNullOrBlank()) {
            val start = runCatching { LocalDate.parse(startIso) }.getOrNull()
            if (start != null) {
                val today = LocalDate.now()
                // Advance past any delayed/missed cycles to find the next actionable renewal deadline on or after today.
                var nextCycle = cycle + 1L
                val maxCycle = cycle + 120L
                while (nextCycle <= maxCycle) {
                    val nextBoundary = start.plusMonths(initialTermMonths + (nextCycle - 1L) * intervalMonths.toLong())
                    val refDate = if (noticeFromRenewal) nextBoundary else nextBoundary.minusDays(1)
                    val nextDeadline = if (noticeDays >= 0) refDate.minusDays(noticeDays.toLong()) else nextBoundary
                    if (!nextDeadline.isBefore(today)) {
                        val alertDate = nextDeadline.minusDays(3).let { if (it.isBefore(today)) today else it }
                        ReminderScheduler.scheduleRecurringRenewalAlert(
                            context = applicationContext,
                            commitmentId = commitmentId,
                            subName = subName,
                            title = title,
                            alertDate = alertDate,
                            deadline = nextDeadline,
                            startDate = start,
                            initialTermMonths = initialTermMonths,
                            intervalMonths = intervalMonths,
                            noticeDays = noticeDays.takeIf { it >= 0 },
                            noticeFromRenewalDate = noticeFromRenewal,
                            cycle = nextCycle
                        )
                        break
                    }
                    nextCycle++
                }
            }
        }
        return Result.success()
    }

    companion object {
        const val KEY_TITLE = "title"
        const val KEY_BODY = "body"
        const val KEY_ID = "id"
        const val KEY_COMMITMENT_ID = "commitment_id"
        const val KEY_SUB_NAME = "sub_name"
        const val KEY_START_DATE_ISO = "start_date_iso"
        const val KEY_INITIAL_TERM_MONTHS = "initial_term_months"
        const val KEY_RENEWAL_INTERVAL_MONTHS = "renewal_interval_months"
        const val KEY_NOTICE_DAYS = "notice_days"
        const val KEY_NOTICE_FROM_RENEWAL = "notice_from_renewal"
        const val KEY_DEADLINE_ISO = "deadline_iso"
        const val KEY_CYCLE = "cycle"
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
                        .putString(ReminderWorker.KEY_COMMITMENT_ID, commitmentId)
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

    fun scheduleRecurringRenewalAlert(
        context: Context,
        commitmentId: String,
        subName: String,
        title: String,
        alertDate: LocalDate,
        deadline: LocalDate,
        startDate: LocalDate,
        initialTermMonths: Long,
        intervalMonths: Int,
        noticeDays: Int?,
        noticeFromRenewalDate: Boolean = false,
        cycle: Long
    ) {
        ensureChannel(context)
        val wm = WorkManager.getInstance(context)
        val tag = "meya_reminder_$commitmentId"
        val nowMs = System.currentTimeMillis()
        val targetMs = alertDate.atTime(9, 0)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
        val delayMs = (targetMs - nowMs).coerceAtLeast(5_000L)
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .addTag(tag)
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setInputData(
                Data.Builder()
                    .putString(ReminderWorker.KEY_TITLE, title)
                    .putString(ReminderWorker.KEY_BODY, "Cancel by $deadline to avoid renewal of $subName.")
                    .putInt(ReminderWorker.KEY_ID, (commitmentId.hashCode() * 31) + 900)
                    .putString(ReminderWorker.KEY_COMMITMENT_ID, commitmentId)
                    .putString(ReminderWorker.KEY_SUB_NAME, subName)
                    .putString(ReminderWorker.KEY_START_DATE_ISO, startDate.toString())
                    .putLong(ReminderWorker.KEY_INITIAL_TERM_MONTHS, initialTermMonths)
                    .putInt(ReminderWorker.KEY_RENEWAL_INTERVAL_MONTHS, intervalMonths)
                    .putInt(ReminderWorker.KEY_NOTICE_DAYS, noticeDays ?: -1)
                    .putBoolean(ReminderWorker.KEY_NOTICE_FROM_RENEWAL, noticeFromRenewalDate)
                    .putString(ReminderWorker.KEY_DEADLINE_ISO, deadline.toString())
                    .putLong(ReminderWorker.KEY_CYCLE, cycle)
                    .build()
            )
            .build()
        wm.enqueueUniqueWork(
            "${tag}_recurring_renewal",
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun cancelReminder(context: Context, commitmentId: String) {
        WorkManager.getInstance(context).cancelAllWorkByTag("meya_reminder_$commitmentId")
    }
}
